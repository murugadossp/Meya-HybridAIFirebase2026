import AVFoundation
import Observation
import Speech

@MainActor
@Observable
final class LocalDictation {
    private(set) var transcript = ""
    private(set) var isListening = false
    private(set) var isStarting = false
    var message: String?

    private let engine = AVAudioEngine()
    private var request: SFSpeechAudioBufferRecognitionRequest?
    private var task: SFSpeechRecognitionTask?
    private var installedTap = false
    private var sessionID = UUID()

    func start() async {
        guard !isListening, !isStarting else { return }
        isStarting = true
        let id = UUID()
        sessionID = id
        defer { if sessionID == id { isStarting = false } }

        guard let recognizer = SFSpeechRecognizer(), recognizer.supportsOnDeviceRecognition else {
            message = "On-device dictation is unavailable here. You can type instead."
            return
        }
        let authorization = await withCheckedContinuation { continuation in
            SFSpeechRecognizer.requestAuthorization { continuation.resume(returning: $0) }
        }
        guard sessionID == id else { return }
        guard authorization == .authorized, await AVAudioApplication.requestRecordPermission() else {
            if sessionID == id { message = "Allow microphone and speech access in Settings, or type instead." }
            return
        }
        guard sessionID == id else { return }
        guard recognizer.isAvailable else {
            message = "On-device dictation is currently unavailable. You can type instead."
            return
        }

        transcript = ""
        let request = SFSpeechAudioBufferRecognitionRequest()
        request.requiresOnDeviceRecognition = true
        request.shouldReportPartialResults = true

        do {
            let audio = AVAudioSession.sharedInstance()
            try audio.setCategory(.record, mode: .measurement)
            try audio.setActive(true)
            let input = engine.inputNode
            let format = input.outputFormat(forBus: 0)
            guard format.sampleRate > 0, format.channelCount > 0 else {
                stop()
                message = "No microphone input is available. You can type instead."
                return
            }
            self.request = request
            // Speech owns the buffer after append; audio never goes through a network request.
            input.installTap(onBus: 0, bufferSize: 1024, format: format) { buffer, _ in request.append(buffer) }
            installedTap = true
            engine.prepare()
            try engine.start()
            isListening = true
            task = recognizer.recognitionTask(with: request) { [weak self] result, error in
                let text = result?.bestTranscription.formattedString
                let finished = result?.isFinal == true
                let failed = error != nil
                Task { @MainActor [weak self] in
                    guard let self, self.sessionID == id else { return }
                    if let text { self.transcript = text }
                    if finished || failed {
                        if failed, self.transcript.isEmpty { self.message = "Meya couldn't hear that. Try again or type instead." }
                        self.stop()
                    }
                }
            }
        } catch {
            stop()
            message = "The microphone couldn't start. You can type instead."
        }
    }

    func stop() {
        let usedAudio = isListening || installedTap || request != nil || isStarting
        sessionID = UUID()
        isStarting = false
        isListening = false
        if engine.isRunning { engine.stop() }
        if installedTap {
            engine.inputNode.removeTap(onBus: 0)
            installedTap = false
        }
        request?.endAudio()
        task?.cancel()
        request = nil
        task = nil
        if usedAudio { try? AVAudioSession.sharedInstance().setActive(false, options: .notifyOthersOnDeactivation) }
    }
}
