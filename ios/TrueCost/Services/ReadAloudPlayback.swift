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
    /// Shown as "☁ Aoede · தமிழ்" while Gemini is generating or playing.
    private(set) var cloudLabel: String?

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

    /// The iPhone's own voice. Falls back to English when no voice for the language is downloaded.
    func playOnDevice(_ script: SpeechScript, language: MeyaLanguage, voiceID: String) {
        reset()
        speak(script, language: language, voiceID: voiceID)
    }

    /// Gemini streams the audio. If Gemini fails before audio starts, the iPhone voice reads the same text.
    func playWithGemini(_ script: SpeechScript, voice: MeyaVoice, language: MeyaLanguage, fallbackVoiceID: String) {
        reset()
        state = .generating
        cloudLabel = "\(voice.name) · \(language.nativeName)"
        let id = playbackID
        request = Task { [weak self] in
            guard let self else { return }
            do {
                try await self.playStream(GeminiSpeech.stream(script.text, voice: voice, language: language), id: id)
            } catch {
                guard self.playbackID == id, !Task.isCancelled else { return }
                self.request = nil
                if self.state == .playingInCloud {
                    // Audio had already started, so switching voices mid-sentence would repeat words.
                    self.releaseAudio()
                    self.state = .idle
                    self.message = "Gemini voice stopped early."
                    return
                }
                self.releaseAudio()
                self.speak(script, language: language, voiceID: fallbackVoiceID)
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
        cloudLabel = nil
    }

    private func speak(_ script: SpeechScript, language: MeyaLanguage, voiceID: String) {
        do {
            try activateAudio()
            let utterance: AVSpeechUtterance
            var notice: String?
            if let local = SpeechVoiceCatalog.languageVoice(for: language, identifier: voiceID) {
                utterance = AVSpeechUtterance(string: script.text)
                utterance.voice = local
            } else {
                utterance = AVSpeechUtterance(string: script.english)
                utterance.voice = SpeechVoiceCatalog.playbackVoice(identifier: voiceID)
                if language != .english {
                    notice = "The \(language.nativeName) voice isn’t downloaded. Reading in English."
                }
            }
            utteranceID = ObjectIdentifier(utterance)
            state = .playingOnDevice
            synthesizer.speak(utterance)
            message = notice
        } catch {
            state = .idle
            message = "The iPhone voice couldn’t start. Try again."
        }
    }

    private func playStream(_ chunks: AsyncThrowingStream<Data, Error>, id: UUID) async throws {
        let format = PCM16.playbackFormat()
        try activateAudio()
        let engine = AVAudioEngine()
        let player = AVAudioPlayerNode()
        engine.attach(player)
        engine.connect(player, to: engine.mainMixerNode, format: format)
        try engine.start()
        self.engine = engine
        self.player = player
        player.play()

        var carry = Data()
        var frames = 0
        var started = false
        for try await chunk in chunks {
            guard playbackID == id, !Task.isCancelled else { return }
            carry.append(chunk)
            let usable = carry.count - carry.count % 2
            guard usable > 0 else { continue }
            let bytes = Data(carry.prefix(usable))
            carry.removeFirst(usable)
            guard let buffer = PCM16.buffer(from: bytes, format: format) else {
                throw GeminiSpeech.SpeechError.unreadableAudio
            }
            frames += Int(buffer.frameLength)
            guard frames <= PCM16.maxFrames else { throw GeminiSpeech.SpeechError.unreadableAudio }
            player.scheduleBuffer(buffer, completionCallbackType: .dataConsumed) { _ in }
            if !started {
                started = true
                state = .playingInCloud
            }
        }
        // Drain: a short silent buffer marks the end, so the last real sample is never cut off.
        guard started, let tail = PCM16.silence(format: format) else { throw GeminiSpeech.SpeechError.unreadableAudio }
        player.scheduleBuffer(tail, completionCallbackType: .dataPlayedBack) { [weak self] _ in
            Task { @MainActor [weak self] in self?.finish(id: id) }
        }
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
        cloudLabel = nil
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
