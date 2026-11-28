import AVFoundation
import SwiftUI

struct VoiceSettingsView: View {
    @AppStorage(SpeechVoiceCatalog.preferenceKey) private var voiceID = ""
    @State private var voices: [AVSpeechSynthesisVoice] = []
    @State private var playback = ReadAloudPlayback()

    private var selectedID: String { voices.contains { $0.identifier == voiceID } ? voiceID : "" }

    var body: some View {
        let groups = Dictionary(grouping: voices, by: \.language)
        List {
            Section {
                option("Automatic", detail: "Uses an available English voice for your iPhone", id: "")
            } footer: {
                Text("This voice is used for Read aloud and when Gemini voice is unavailable.")
            }

            ForEach(groups.keys.sorted(), id: \.self) { language in
                Section(Locale.current.localizedString(forIdentifier: language) ?? language) {
                    ForEach(groups[language] ?? [], id: \.identifier) { voice in
                        option(voice.name, detail: SpeechVoiceCatalog.qualityName(voice), id: voice.identifier)
                    }
                }
            }

            Section {
                Text(downloadHint)
                    .font(.footnote)
                    .foregroundStyle(MeyaDesign.muted)
                    .listRowBackground(Color.clear)
            }
        }
        .scrollContentBackground(.hidden)
        .background(MeyaDesign.background.ignoresSafeArea())
        .navigationTitle("Spoken voice")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar(.visible, for: .navigationBar)
        .safeAreaInset(edge: .bottom) {
            VStack(spacing: 4) {
                Button(playback.state == .idle ? "Preview voice" : "Stop preview",
                       systemImage: playback.state == .idle ? "speaker.wave.2" : "stop.fill") {
                    if playback.state == .idle {
                        playback.playOnDevice("Hello, I’m Meya. Here’s your spending summary for this week.", voiceID: selectedID)
                    } else {
                        playback.stop()
                    }
                }
                .buttonStyle(.tcPrimary)
                if let message = playback.message {
                    Text(message).font(.footnote).foregroundStyle(MeyaDesign.muted)
                }
            }
            .padding(.horizontal, 20)
            .padding(.vertical, 8)
            .background(MeyaDesign.background)
        }
        .task { voices = SpeechVoiceCatalog.availableVoices() }
        .onReceive(NotificationCenter.default.publisher(for: AVSpeechSynthesizer.availableVoicesDidChangeNotification)
            .receive(on: RunLoop.main)) { _ in
                voices = SpeechVoiceCatalog.availableVoices()
            }
        .stopSpeechWhenLeaving(playback)
    }

    private func option(_ name: String, detail: String, id: String) -> some View {
        Button {
            playback.stop()
            voiceID = id
        } label: {
            HStack {
                VStack(alignment: .leading, spacing: 4) {
                    Text(name).foregroundStyle(.tcWhite)
                    Text(detail).font(.caption).foregroundStyle(MeyaDesign.muted)
                }
                Spacer(minLength: 12)
                if selectedID == id {
                    Image(systemName: "checkmark").foregroundStyle(.tcLime).accessibilityHidden(true)
                }
            }
            .contentShape(.rect)
            .frame(minHeight: 44)
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(selectedID == id ? .isSelected : [])
    }

    private var downloadHint: String {
        if #available(iOS 26.0, *) {
            "Download more voices in iPhone Settings › Accessibility › Read & Speak › Voices."
        } else {
            "Download more voices in iPhone Settings › Accessibility › Spoken Content › Voices."
        }
    }
}
