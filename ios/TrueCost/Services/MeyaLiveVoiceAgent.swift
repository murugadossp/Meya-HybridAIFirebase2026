import AVFoundation
import FirebaseAILogic
import Foundation
import Observation

/// One Talk to Meya session: a two-way voice conversation with Gemini Live that can call the Swift tools.
@MainActor
@Observable
final class MeyaLiveVoiceAgent {
    enum Phase: Equatable {
        case connecting, listening, speaking
        case ended(String)
        case failed(String)
    }

    /// Live models are served from a regional endpoint. The global endpoint doesn't offer these models.
    static let liveRegion = "us-central1"
    /// Tried in order, the same list as the Android app. A model is skipped only if the connection fails.
    static let liveModels = ["gemini-live-2.5-flash-native-audio", "gemini-live-2.5-flash-preview-native-audio-09-2025", "gemini-live-2.5-flash-preview-native-audio"]
    /// Cost safety: every session stops after two minutes.
    static let sessionLimit: Duration = .seconds(120)

    private(set) var phase = Phase.connecting
    private var transcript = LiveTranscript()
    var userLine: String { transcript.user }
    var meyaLine: String { transcript.meya }
    private(set) var toolName: String?
    let tools: MeyaLiveTools
    let voice: MeyaVoice
    let language: MeyaLanguage

    private var live: LiveSession?
    private var engine: AVAudioEngine?
    private var configObserver: NSObjectProtocol?
    private var routeObserver: NSObjectProtocol?
    private var player: AVAudioPlayerNode?
    private var micContinuation: AsyncStream<Data>.Continuation?
    private var sender: Task<Void, Never>?
    private var toolTask: Task<Void, Never>?
    private var cancelledCalls: Set<String> = []
    private var receiver: Task<Void, Never>?
    private var timer: Task<Void, Never>?

    init(model: AppModel) {
        tools = MeyaLiveTools(model: model)
        voice = MeyaVoicePreferences.voice
        language = MeyaVoicePreferences.language
    }

    var voiceLabel: String { "☁ \(voice.name) · \(language.nativeName)" }

    var isActive: Bool {
        switch phase {
        case .connecting, .listening, .speaking: true
        case .ended, .failed: false
        }
    }

    func start() async {
        guard phase == .connecting, live == nil else { return }
        guard CloudConfig.isConfigured else {
            phase = .failed("Live talk isn’t set up in this build.")
            return
        }
        guard await AVAudioApplication.requestRecordPermission() else {
            phase = .failed("Allow microphone access in Settings to talk with Meya.")
            return
        }
        do {
            let session = try await connect()
            if case .ended = phase {
                await session.close()
                return
            }
            do {
                try configureAudio(session: session)
            } catch {
                // The socket is already open, so close it before reporting the failure.
                await session.close()
                throw error
            }
            live = session
            phase = .listening
            startReceiving(session)
            timer = Task { [weak self] in
                try? await Task.sleep(for: Self.sessionLimit)
                guard !Task.isCancelled else { return }
                self?.end(reason: "Talk ended after 2 minutes to keep costs down.")
            }
        } catch {
            teardown()
            phase = .failed("Live talk couldn’t connect. Check your connection and try again.")
        }
    }

    func end(reason: String = "Talk ended.") {
        guard isActive || phase == .connecting else { return }
        let session = live
        teardown()
        phase = .ended(reason)
        if let session {
            Task { await session.close() }
        }
    }

    private func connect() async throws -> LiveSession {
        let firebase = FirebaseAI.firebaseAI(backend: .agentPlatform(location: Self.liveRegion), useLimitedUseAppCheckTokens: true)
        // Same as the Android app: no languageCode here. The system instruction sets the reply language.
        let speech = SpeechConfig(voiceName: voice.rawValue)
        var lastError: Error = GeminiSpeech.SpeechError.unavailable
        for name in Self.liveModels {
            let config = LiveGenerationConfig(
                responseModalities: [.audio],
                speech: speech,
                inputAudioTranscription: AudioTranscriptionConfig(),
                outputAudioTranscription: AudioTranscriptionConfig()
            )
            let liveModel = firebase.liveModel(
                modelName: name,
                generationConfig: config,
                tools: [.functionDeclarations(MeyaLiveTools.declarations)],
                systemInstruction: ModelContent(role: nil, parts: TextPart(Self.instructions(for: language)))
            )
            do {
                return try await liveModel.connect()
            } catch {
                lastError = error
            }
        }
        throw lastError
    }

    /// The microphone goes to Gemini as 16 kHz PCM. Replies play through the same engine at 24 kHz.
    private func configureAudio(session: LiveSession) throws {
        let audio = AVAudioSession.sharedInstance()
        try audio.setCategory(.playAndRecord, mode: .voiceChat, options: [.defaultToSpeaker, .allowBluetoothHFP])
        try audio.setActive(true)

        // One sender keeps the chunks in order. On a slow network, old audio is dropped instead of piling up.
        let (stream, continuation) = AsyncStream<Data>.makeStream(bufferingPolicy: .bufferingNewest(50))
        micContinuation = continuation
        sender = Task {
            for await data in stream {
                await session.sendAudioRealtime(data)
            }
        }

        try startEngine()
        // Plugging in or removing headphones changes whether echo cancellation is needed, so build a new engine.
        routeObserver = NotificationCenter.default.addObserver(forName: AVAudioSession.routeChangeNotification, object: nil, queue: .main) { [weak self] note in
            let raw = note.userInfo?[AVAudioSessionRouteChangeReasonKey] as? UInt
            let reason = raw.flatMap(AVAudioSession.RouteChangeReason.init(rawValue:))
            guard reason == .newDeviceAvailable || reason == .oldDeviceUnavailable else { return }
            Task { @MainActor [weak self] in self?.rebuildEngine() }
        }
    }

    /// The order matters: connect playback, turn on voice processing, start the engine, then tap the microphone.
    private func startEngine() throws {
        let engine = AVAudioEngine()
        let player = AVAudioPlayerNode()
        engine.attach(player)
        engine.connect(player, to: engine.mainMixerNode, format: PCM16.playbackFormat())
        self.engine = engine
        self.player = player

        // Voice processing is what cancels echo: it keeps Meya's own voice out of the microphone. The
        // `.voiceChat` mode alone doesn't do that. Headphones don't need it.
        if !Self.headphonesConnected() {
            try engine.inputNode.setVoiceProcessingEnabled(true)
        }
        engine.prepare()
        try engine.start()
        try installInputTap(on: engine)
        player.play()

        // iOS stops the engine when its audio configuration changes. Start the same engine again.
        configObserver = NotificationCenter.default.addObserver(forName: .AVAudioEngineConfigurationChange, object: engine, queue: .main) { [weak self] _ in
            Task { @MainActor [weak self] in self?.restartEngineIfStopped() }
        }
    }

    private func stopEngine() {
        if let configObserver { NotificationCenter.default.removeObserver(configObserver) }
        configObserver = nil
        player?.stop()
        if let engine {
            engine.inputNode.removeTap(onBus: 0)
            engine.stop()
            if engine.inputNode.isVoiceProcessingEnabled {
                try? engine.inputNode.setVoiceProcessingEnabled(false)
            }
        }
        player = nil
        engine = nil
    }

    private func installInputTap(on engine: AVAudioEngine) throws {
        guard let micContinuation else { return }
        let input = engine.inputNode
        input.removeTap(onBus: 0)
        let inputFormat = input.outputFormat(forBus: 0)
        guard inputFormat.sampleRate > 0, inputFormat.channelCount > 0 else {
            throw GeminiSpeech.SpeechError.unavailable
        }
        let encoder = MicEncoder()
        // A nil format takes whatever the input delivers, so a format change can't mismatch the tap.
        input.installTap(onBus: 0, bufferSize: 1_024, format: nil) { buffer, _ in
            guard let data = encoder.encode(buffer) else { return }
            micContinuation.yield(data)
        }
    }

    private static func headphonesConnected() -> Bool {
        let headphones: [AVAudioSession.Port] = [.headphones, .bluetoothA2DP, .bluetoothLE, .bluetoothHFP]
        return AVAudioSession.sharedInstance().currentRoute.outputs.contains { headphones.contains($0.portType) }
    }

    private func startReceiving(_ session: LiveSession) {
        receiver = Task { [weak self] in
            do {
                for try await message in session.responses {
                    guard let self else { return }
                    await self.handle(message, session: session)
                }
                self?.end(reason: "Talk ended.")
            } catch {
                guard let self, self.isActive else { return }
                self.teardown()
                self.phase = .failed("Live talk lost its connection. Start again to keep talking.")
            }
        }
    }

    private func handle(_ message: LiveServerMessage, session: LiveSession) async {
        guard isActive else { return }
        switch message.payload {
        case .content(let content):
            if content.wasInterrupted {
                // The user spoke over Meya: drop the queued speech at once.
                player?.stop()
                // Playing a node on a stopped engine crashes, and the engine can be stopped during a route change.
                if engine?.isRunning == true { player?.play() }
            }
            if let heard = content.inputAudioTranscription?.text, !heard.isEmpty {
                transcript.heard(heard)
            }
            if let said = content.outputAudioTranscription?.text, !said.isEmpty {
                transcript.said(said)
            }
            for part in content.modelTurn?.parts ?? [] {
                guard let audio = part as? InlineDataPart, let player,
                      let buffer = PCM16.buffer(from: audio.data, format: PCM16.playbackFormat()) else { continue }
                player.scheduleBuffer(buffer, completionCallbackType: .dataConsumed) { _ in }
                if phase != .speaking { phase = .speaking }
            }
            if content.isTurnComplete {
                transcript.endTurn()
                phase = .listening
                toolName = nil
            }
        case .toolCall(let toolCall):
            runTools(toolCall.functionCalls ?? [], session: session)
        case .toolCallCancellation(let cancellation):
            cancelledCalls.formUnion(cancellation.ids ?? [])
        default:
            break
        }
    }

    /// Tools run beside the receive loop, so Meya's audio and interruptions keep flowing. Calls still run one at a time.
    private func runTools(_ calls: [FunctionCallPart], session: LiveSession) {
        guard !calls.isEmpty else { return }
        let previous = toolTask
        toolTask = Task { [weak self] in
            await previous?.value
            var responses: [FunctionResponsePart] = []
            for call in calls {
                guard let self, self.isActive, !Task.isCancelled else { return }
                if let id = call.functionId, self.cancelledCalls.contains(id) { continue }
                self.toolName = call.name
                let result = await self.tools.run(name: call.name, args: call.args)
                if let id = call.functionId, self.cancelledCalls.contains(id) { continue }
                responses.append(FunctionResponsePart(name: call.name, response: result, functionId: call.functionId))
            }
            if !responses.isEmpty, !Task.isCancelled {
                await session.sendFunctionResponses(responses)
            }
        }
    }

    private func restartEngineIfStopped() {
        guard isActive, let engine, !engine.isRunning else { return }
        recoverAudio {
            engine.prepare()
            try engine.start()
            try installInputTap(on: engine)
            player?.play()
        }
    }

    private func rebuildEngine() {
        guard isActive, engine != nil else { return }
        recoverAudio {
            stopEngine()
            try startEngine()
        }
    }

    /// A dead microphone must not look like listening, so a failed recovery ends the talk with an error.
    private func recoverAudio(_ restart: () throws -> Void) {
        do {
            try restart()
        } catch {
            let session = live
            teardown()
            phase = .failed("The microphone stopped working. Start again to keep talking.")
            if let session {
                Task { await session.close() }
            }
        }
    }

    private func teardown() {
        if let routeObserver { NotificationCenter.default.removeObserver(routeObserver) }
        routeObserver = nil
        micContinuation?.finish()
        micContinuation = nil
        sender?.cancel()
        sender = nil
        receiver?.cancel()
        receiver = nil
        toolTask?.cancel()
        toolTask = nil
        timer?.cancel()
        timer = nil
        stopEngine()
        live = nil
        toolName = nil
        try? AVAudioSession.sharedInstance().setActive(false, options: .notifyOthersOnDeactivation)
    }

    private static func instructions(for language: MeyaLanguage) -> String {
        let name = Locale(identifier: "en").localizedString(forLanguageCode: language.bcp47) ?? "English"
        return """
        You are Meya, a calm, trustworthy personal money companion in India. Speak naturally in \(name) (\(language.bcp47)) unless the user switches languages. Keep replies concise (2-3 sentences).
        NEVER invent or estimate rupee totals, taxes, or renewal dates: ALWAYS call the provided tools (get_spending_summary, get_active_subscriptions, get_recent_offer_scans, calculate_offer_cost, analyze_spoken_offer, confirm_save_subscription, log_spoken_expense) and read back the exact numbers they return.
        When a user describes an offer, call analyze_spoken_offer with the offer name and the full spoken offer text, read the real cost, breakdown, tax, fee and auto-renew status aloud, and ask them to tap 'Save as Subscription' on screen if they want to save it.
        Remember what was said earlier in this conversation. When the user answers your question or corrects a detail, call the tool again with the same offer name and every detail known so far. If you did not hear something clearly, ask them to repeat only that part instead of guessing.
        If the user wants to change the name or start date before saving, call confirm_save_subscription to update the card, then ask them to tap Confirm on screen.
        When the user wants to log an expense, call log_spoken_expense and ask them to tap 'Confirm & Log Expense' on screen.
        Say 'subscription' or 'plan', never 'commitment'. You cannot save anything yourself, so never say something is saved unless a tool says so. Never ask for bank, card or account numbers, and never repeat personal details.
        """
    }
}
