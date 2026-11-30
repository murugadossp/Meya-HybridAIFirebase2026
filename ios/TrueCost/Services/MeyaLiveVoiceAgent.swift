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
    /// Cost safety: every session stops after three minutes.
    static let sessionLimit: Duration = .seconds(180)

    private(set) var phase = Phase.connecting
    private(set) var userLine = ""
    private(set) var meyaLine = ""
    private(set) var toolName: String?
    #if DEBUG
    /// Shown on screen in debug builds, to tell a silent microphone from a silent server or speaker.
    private(set) var micTapCalls = 0
    /// Loudest microphone sample in the latest chunk: near 0 means silence reaches Gemini.
    private(set) var micPeak: Float = 0
    private(set) var micFormatLabel = ""
    private(set) var micConvertFailures = 0
    private(set) var sentMicChunks = 0
    private(set) var receivedMessages = 0
    private(set) var playedChunks = 0
    private(set) var lastEvent = "none"
    #endif
    let tools: MeyaLiveTools
    let voice: MeyaVoice
    let language: MeyaLanguage

    private var live: LiveSession?
    private var engine: AVAudioEngine?
    private var configObserver: NSObjectProtocol?
    #if DEBUG
    private(set) var engineRestarts = 0
    /// Whether the audio engine is running, shown on screen in debug builds.
    var engineRunning: Bool { engine?.isRunning ?? false }
    #endif
    private var player: AVAudioPlayerNode?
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
                self?.end(reason: "Talk ended after 3 minutes to keep costs down.")
            }
        } catch {
            var message = "Live talk couldn’t connect. Check your connection and try again."
            #if DEBUG
            print("Talk to Meya: start failed: \(error)")
            // Debug builds show the real error on screen, so a failure can be read without the console.
            message += "\n\nDebug: \(error)"
            #endif
            teardown()
            phase = .failed(message)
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
        let speech = SpeechConfig(voiceName: voice.rawValue, languageCode: language.bcp47)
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
                #if DEBUG
                print("Talk to Meya: model \(name) failed to connect: \(error)")
                #endif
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

        let engine = AVAudioEngine()
        // Echo cancellation keeps Meya's own voice out of the microphone, so barge-in works on the speaker.
        try? engine.inputNode.setVoiceProcessingEnabled(true)
        let player = AVAudioPlayerNode()
        engine.attach(player)
        engine.connect(player, to: engine.mainMixerNode, format: PCM16.playbackFormat())

        let input = engine.inputNode
        let inputFormat = input.outputFormat(forBus: 0)
        #if DEBUG
        micFormatLabel = "\(Int(inputFormat.sampleRate)) Hz · \(inputFormat.channelCount) ch · voice processing \(input.isVoiceProcessingEnabled ? "on" : "off") · input available \(audio.isInputAvailable ? "yes" : "no")"
        #endif
        guard let target = AVAudioFormat(commonFormat: .pcmFormatInt16, sampleRate: 16_000, channels: 1, interleaved: true),
              let converter = AVAudioConverter(from: inputFormat, to: target) else {
            throw GeminiSpeech.SpeechError.unavailable
        }
        input.installTap(onBus: 0, bufferSize: 1_024, format: inputFormat) { buffer, _ in
            #if DEBUG
            let level = PCM16.peak(buffer)
            Task { @MainActor [weak self] in
                self?.micTapCalls += 1
                self?.micPeak = level
            }
            #endif
            guard let data = PCM16.inputData(from: buffer, converter: converter, target: target) else {
                #if DEBUG
                Task { @MainActor [weak self] in self?.micConvertFailures += 1 }
                #endif
                return
            }
            Task { await session.sendAudioRealtime(data) }
            #if DEBUG
            Task { @MainActor [weak self] in self?.sentMicChunks += 1 }
            #endif
        }
        try engine.start()
        player.play()
        self.engine = engine
        self.player = player
        // iOS stops the engine when the audio route or voice processing changes. Start it again when that happens.
        configObserver = NotificationCenter.default.addObserver(forName: .AVAudioEngineConfigurationChange, object: engine, queue: .main) { [weak self] _ in
            Task { @MainActor [weak self] in self?.restartEngineIfStopped() }
        }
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
        #if DEBUG
        receivedMessages += 1
        #endif
        switch message.payload {
        case .content(let content):
            if content.wasInterrupted {
                // The user spoke over Meya: drop the queued speech at once.
                player?.stop()
                player?.play()
            }
            if let heard = content.inputAudioTranscription?.text, !heard.isEmpty {
                userLine = Self.recent(userLine + " " + heard)
                tools.noteUserSpeech(heard)
            }
            if let said = content.outputAudioTranscription?.text, !said.isEmpty {
                meyaLine = Self.recent(meyaLine + said)
            }
            for part in content.modelTurn?.parts ?? [] {
                guard let audio = part as? InlineDataPart, let player,
                      let buffer = PCM16.buffer(from: audio.data, format: PCM16.playbackFormat()) else { continue }
                player.scheduleBuffer(buffer, completionCallbackType: .dataConsumed) { _ in }
                #if DEBUG
                playedChunks += 1
                #endif
                if phase != .speaking { phase = .speaking }
            }
            if content.isTurnComplete {
                phase = .listening
                toolName = nil
            }
        case .toolCall(let toolCall):
            var responses: [FunctionResponsePart] = []
            for functionCall in toolCall.functionCalls ?? [] {
                toolName = functionCall.name
                let result = await tools.run(name: functionCall.name, args: functionCall.args)
                responses.append(FunctionResponsePart(name: functionCall.name, response: result, functionId: functionCall.functionId))
            }
            if !responses.isEmpty {
                await session.sendFunctionResponses(responses)
            }
        default:
            break
        }
    }

    private func restartEngineIfStopped() {
        guard isActive, let engine, !engine.isRunning else { return }
        do {
            try engine.start()
            player?.play()
            #if DEBUG
            engineRestarts += 1
            #endif
        } catch {
            #if DEBUG
            print("Talk to Meya: engine restart failed: \(error)")
            #endif
        }
    }

    private func teardown() {
        if let configObserver { NotificationCenter.default.removeObserver(configObserver) }
        configObserver = nil
        receiver?.cancel()
        receiver = nil
        timer?.cancel()
        timer = nil
        engine?.inputNode.removeTap(onBus: 0)
        player?.stop()
        engine?.stop()
        player = nil
        engine = nil
        live = nil
        toolName = nil
        try? AVAudioSession.sharedInstance().setActive(false, options: .notifyOthersOnDeactivation)
    }

    /// Keeps the on-screen transcript to the last few hundred characters.
    private static func recent(_ text: String) -> String {
        String(text.suffix(300))
    }

    private static func instructions(for language: MeyaLanguage) -> String {
        """
        You are Meya, a calm money assistant inside the TrueCost app. Reply in the language with BCP-47 code \(language.bcp47), and keep replies short.
        Never calculate amounts yourself. For every total, price, balance or date, call the matching tool and read its exact result.
        Before any save, read the details back and ask the user to confirm. Only after a clear yes, call the save tool with user_confirmed set to true.
        Never ask for bank, card or account numbers, and never repeat personal details.
        When the user describes an offer, call analyze_spoken_offer, read its breakdown, and ask whether to save it as a subscription.
        """
    }
}
