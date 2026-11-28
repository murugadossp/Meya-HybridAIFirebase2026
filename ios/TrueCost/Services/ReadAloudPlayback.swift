import AVFoundation
import Observation

/// One short foreground narration at a time. The caller supplies exactly the text the user approved.
@MainActor
@Observable
final class ReadAloudPlayback: NSObject, AVSpeechSynthesizerDelegate {
    enum State: Equatable {
        case idle, generating, playingOnDevice, playingInCloud
    }

    private(set) var state = State.idle
    private(set) var message: String?

    private let synthesizer = AVSpeechSynthesizer()
    private var utteranceID: ObjectIdentifier?
    private var request: Task<Void, Never>?
    private var playbackID = UUID()
    private var engine: AVAudioEngine?
    private var player: AVAudioPlayerNode?
    private var sessionActive = false

    override init() {
        super.init()
        synthesizer.delegate = self
    }

    func playOnDevice(_ text: String, voiceID: String) {
        reset()
        speak(text, voiceID: voiceID)
    }

    func playWithGemini(_ approvedText: String, fallbackVoiceID: String) {
        reset()
        state = .generating
        let id = playbackID
        request = Task { [weak self] in
            do {
                let audio = try await GeminiSpeech.generate(approvedText: approvedText)
                guard let self, self.playbackID == id, !Task.isCancelled else { return }
                self.request = nil
                try self.playWAV(audio, id: id)
            } catch {
                guard let self, self.playbackID == id, !Task.isCancelled else { return }
                self.request = nil
                self.releaseAudio()
                self.speak(approvedText, voiceID: fallbackVoiceID)
                if self.state == .playingOnDevice {
                    self.message = "Gemini voice is unavailable. Using the iPhone voice."
                }
            }
        }
    }

    func stop() {
        reset()
    }

    private func reset() {
        playbackID = UUID()
        request?.cancel()
        request = nil
        utteranceID = nil
        if synthesizer.isSpeaking { synthesizer.stopSpeaking(at: .immediate) }
        releaseAudio()
        state = .idle
        message = nil
    }

    private func speak(_ text: String, voiceID: String) {
        do {
            try activateAudio()
            let utterance = AVSpeechUtterance(string: text)
            utterance.voice = SpeechVoiceCatalog.playbackVoice(identifier: voiceID)
            utteranceID = ObjectIdentifier(utterance)
            state = .playingOnDevice
            synthesizer.speak(utterance)
        } catch {
            state = .idle
            message = "The iPhone voice couldn’t start. Try again."
        }
    }

    private func playWAV(_ data: Data, id: UUID) throws {
        let buffer = try Self.speechBuffer(from: data)
        try activateAudio()
        let engine = AVAudioEngine()
        let player = AVAudioPlayerNode()
        engine.attach(player)
        engine.connect(player, to: engine.mainMixerNode, format: buffer.format)
        self.engine = engine
        self.player = player
        try engine.start()
        player.scheduleBuffer(buffer, completionCallbackType: .dataPlayedBack) { [weak self] _ in
            Task { @MainActor [weak self] in self?.finish(id: id) }
        }
        state = .playingInCloud
        player.play()
    }

    static func speechBuffer(from data: Data) throws -> AVAudioPCMBuffer {
        let invalid = GeminiSpeech.SpeechError.unreadableAudio
        let maxFrames = 24_000 * 35
        guard data.count > 44, data.count <= maxFrames * 2 + 4_096,
              data.prefix(4).elementsEqual("RIFF".utf8),
              data.dropFirst(8).prefix(4).elementsEqual("WAVE".utf8) else { throw invalid }

        // AVAudioFile decodes the WAV, then playback holds only the PCM buffer in memory.
        let url = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString).appendingPathExtension("wav")
        defer { try? FileManager.default.removeItem(at: url) }
        try data.write(to: url, options: .completeFileProtection)
        let file = try AVAudioFile(forReading: url)
        guard file.processingFormat.sampleRate == 24_000,
              file.processingFormat.channelCount == 1,
              file.length > 0, file.length <= maxFrames,
              let buffer = AVAudioPCMBuffer(pcmFormat: file.processingFormat, frameCapacity: AVAudioFrameCount(file.length)) else {
            throw invalid
        }
        try file.read(into: buffer)
        guard buffer.frameLength == file.length else { throw invalid }
        return buffer
    }

    private func activateAudio() throws {
        let session = AVAudioSession.sharedInstance()
        try session.setCategory(.playback, mode: .spokenAudio, options: [.duckOthers])
        try session.setActive(true)
        sessionActive = true
    }

    private func releaseAudio() {
        player?.stop()
        engine?.stop()
        player = nil
        engine = nil
        if sessionActive {
            try? AVAudioSession.sharedInstance().setActive(false, options: .notifyOthersOnDeactivation)
            sessionActive = false
        }
    }

    private func finish(id: UUID) {
        guard id == playbackID else { return }
        releaseAudio()
        state = .idle
    }

    private func finish(utterance id: ObjectIdentifier) {
        guard id == utteranceID else { return }
        utteranceID = nil
        finish(id: playbackID)
    }

    nonisolated func speechSynthesizer(_ synthesizer: AVSpeechSynthesizer, didFinish utterance: AVSpeechUtterance) {
        let id = ObjectIdentifier(utterance)
        Task { @MainActor [weak self] in self?.finish(utterance: id) }
    }

    nonisolated func speechSynthesizer(_ synthesizer: AVSpeechSynthesizer, didCancel utterance: AVSpeechUtterance) {
        let id = ObjectIdentifier(utterance)
        Task { @MainActor [weak self] in self?.finish(utterance: id) }
    }
}
