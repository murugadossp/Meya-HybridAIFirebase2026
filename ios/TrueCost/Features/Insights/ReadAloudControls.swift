import SwiftUI

struct ReadAloudControls: View {
    @Environment(AppModel.self) private var model
    @AppStorage(SpeechVoiceCatalog.preferenceKey) private var voiceID = ""
    @State private var consentText: String?

    var text: String
    var isDictating: Bool
    var playback: ReadAloudPlayback

    private var isCloudAvailable: Bool { model.cloudAllowed && CloudConfig.isConfigured }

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
                    Text(playback.state == .playingInCloud ? "Playing Gemini voice" : "Playing iPhone voice")
                        .font(.footnote).foregroundStyle(MeyaDesign.muted)
                    stopButton("Stop")
                }
            }
            if let message = playback.message {
                Text(message).font(.footnote).foregroundStyle(MeyaDesign.muted)
            }
        }
        .onChange(of: text) { _, _ in
            consentText = nil
            playback.stop()
        }
        .onChange(of: model.cloudAllowed) { _, allowed in
            if !allowed {
                consentText = nil
                if playback.state == .generating || playback.state == .playingInCloud { playback.stop() }
            }
        }
        .stopSpeechWhenLeaving(playback)
        .sheet(isPresented: Binding(get: { consentText != nil }, set: { if !$0 { consentText = nil } })) {
            if let approvedText = consentText {
                SpeechConsentView(text: approvedText) {
                    guard isCloudAvailable, approvedText == text else { return }
                    playback.playWithGemini(approvedText, fallbackVoiceID: voiceID)
                }
            }
        }
    }

    @ViewBuilder private var voiceButtons: some View {
        Button("Read aloud", systemImage: "speaker.wave.2") { playback.playOnDevice(text, voiceID: voiceID) }
            .accessibilityHint("Reads the answer using the iPhone voice")
            .frame(minHeight: 44)
        if isCloudAvailable {
            Button("Gemini voice", systemImage: "cloud") { consentText = text }
                .accessibilityHint("Review what is sent before playing a Gemini voice")
                .frame(minHeight: 44)
        }
    }

    private func stopButton(_ title: String) -> some View {
        Button(title, systemImage: "stop.fill", action: playback.stop)
            .frame(minHeight: 44)
    }
}
