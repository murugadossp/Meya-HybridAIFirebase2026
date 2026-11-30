import SwiftUI

struct ReadAloudControls: View {
    @Environment(AppModel.self) private var model
    @AppStorage(SpeechVoiceCatalog.preferenceKey) private var voiceID = ""
    @AppStorage(MeyaVoicePreferences.voiceKey) private var geminiVoice = MeyaVoice.aoede.rawValue
    @AppStorage(MeyaVoicePreferences.languageKey) private var language = MeyaLanguage.english.rawValue
    @AppStorage(MeyaVoicePreferences.allowCloudVoiceKey) private var allowCloudVoice = true
    @AppStorage(MeyaVoicePreferences.consentSeenKey) private var consentSeen = false
    @State private var showingConsent = false

    var script: SpeechScript
    var isDictating: Bool
    var playback: ReadAloudPlayback
    /// False for text read on this phone, so it never goes to Gemini (private scans always stay on the phone).
    var allowsCloud = true

    private var selectedLanguage: MeyaLanguage { MeyaLanguage(rawValue: language) ?? .english }
    private var selectedVoice: MeyaVoice { MeyaVoice(rawValue: geminiVoice) ?? .aoede }
    /// Cloud voice needs cloud AI allowed, the voice toggle on, and the app's Gemini config present.
    private var isCloudAvailable: Bool { allowsCloud && model.cloudAllowed && allowCloudVoice && CloudConfig.isConfigured }

    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            switch playback.state {
            case .idle:
                ViewThatFits(in: .horizontal) {
                    HStack(spacing: 14) { voiceButtons }
                    VStack(alignment: .leading, spacing: 0) { voiceButtons }
                }
                .disabled(isDictating)
            case .generating:
                HStack(spacing: 8) {
                    ProgressView().controlSize(.small).accessibilityHidden(true)
                    Text("Preparing Gemini voice…")
                        .font(.footnote).foregroundStyle(MeyaDesign.muted)
                    stopButton("Cancel")
                }
            case .playingOnDevice, .playingInCloud:
                HStack(spacing: 8) {
                    SpeechBadge(text: badgeText)
                    stopButton("Stop")
                }
            }
            if let message = playback.message {
                Text(message).font(.footnote).foregroundStyle(MeyaDesign.muted)
            }
        }
        .onChange(of: script.text) { _, _ in
            showingConsent = false
            playback.stop()
        }
        .onChange(of: model.cloudAllowed) { _, allowed in
            if !allowed, playback.state == .generating || playback.state == .playingInCloud { playback.stop() }
        }
        .stopSpeechWhenLeaving(playback)
        .sheet(isPresented: $showingConsent) {
            SpeechConsentView(text: script.text) {
                consentSeen = true
                playWithGemini()
            }
        }
    }

    private var badgeText: String {
        if playback.state == .playingInCloud || playback.state == .generating {
            return "☁ Gemini TTS" + (playback.cloudLabel.map { " · \($0)" } ?? "")
        }
        return "● On-device voice"
    }

    @ViewBuilder private var voiceButtons: some View {
        Button("Read aloud", systemImage: "speaker.wave.2") {
            playback.playOnDevice(script, language: selectedLanguage, voiceID: voiceID)
        }
        .accessibilityHint("Reads the answer using the iPhone voice")
        .frame(minHeight: 44)
        if isCloudAvailable {
            Button("Gemini voice", systemImage: "cloud") {
                // One standing agreement covers later summaries. The first use shows what is sent.
                if consentSeen { playWithGemini() } else { showingConsent = true }
            }
            .accessibilityHint("Plays the summary with Gemini’s \(selectedVoice.name) voice")
            .frame(minHeight: 44)
        }
    }

    private func playWithGemini() {
        guard isCloudAvailable else { return }
        playback.playWithGemini(script, voice: selectedVoice, language: selectedLanguage, fallbackVoiceID: voiceID)
    }

    private func stopButton(_ title: String) -> some View {
        Button(title, systemImage: "stop.fill", action: playback.stop)
            .frame(minHeight: 44)
    }
}
