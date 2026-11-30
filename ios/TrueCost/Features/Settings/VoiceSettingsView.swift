import AVFoundation
import SwiftUI

struct VoiceSettingsView: View {
    @Environment(AppModel.self) private var model
    @AppStorage(SpeechVoiceCatalog.preferenceKey) private var voiceID = ""
    @AppStorage(MeyaVoicePreferences.voiceKey) private var geminiVoice = MeyaVoice.aoede.rawValue
    @AppStorage(MeyaVoicePreferences.languageKey) private var language = MeyaLanguage.english.rawValue
    @AppStorage(MeyaVoicePreferences.allowCloudVoiceKey) private var allowCloudVoice = true
    @State private var voices: [AVSpeechSynthesisVoice] = []
    @State private var playback = ReadAloudPlayback()

    private var selectedID: String { voices.contains { $0.identifier == voiceID } ? voiceID : "" }
    private var selectedLanguage: MeyaLanguage { MeyaLanguage(rawValue: language) ?? .english }

    var body: some View {
        let groups = Dictionary(grouping: voices, by: \.language)
        List {
            Section {
                Toggle("Use Gemini voice", isOn: $allowCloudVoice)
                    .disabled(!model.cloudAllowed)
                Picker("Gemini voice", selection: $geminiVoice) {
                    ForEach(MeyaVoice.allCases) { Text($0.name).tag($0.rawValue) }
                }
                .disabled(!model.cloudAllowed || !allowCloudVoice)
                Picker("Language", selection: $language) {
                    ForEach(MeyaLanguage.allCases) { Text($0.nativeName).tag($0.rawValue) }
                }
            } header: {
                Text("Meya voice")
            } footer: {
                Text(model.cloudAllowed
                     ? "Gemini voice reads summaries in a natural voice. Your one-time agreement covers later summaries. Private scans always stay on this phone."
                     : "Turn on Allow cloud AI in Settings to use Gemini voice. Meya uses the iPhone voice otherwise.")
            }

            Section {
                option("Automatic", detail: "Uses the best Indian English voice on your iPhone", id: "")
            } header: {
                Text("iPhone voice")
            } footer: {
                Text("This voice is used for Read aloud when Gemini voice is unavailable, and for \(selectedLanguage.nativeName) when its voice pack is downloaded.")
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
        .navigationTitle("Meya voice")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar(.visible, for: .navigationBar)
        .safeAreaInset(edge: .bottom) {
            VStack(spacing: 4) {
                Button(playback.state == .idle ? "Preview voice" : "Stop preview",
                       systemImage: playback.state == .idle ? "speaker.wave.2" : "stop.fill") {
                    if playback.state == .idle {
                        playback.playOnDevice(SpeechScriptBuilder.forReveal(totalPaise: 37_550, months: nil, language: selectedLanguage),
                                              language: selectedLanguage, voiceID: selectedID)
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
