import SwiftUI

struct SpeechConsentView: View {
    @Environment(\.dismiss) private var dismiss
    var text: String
    var onAllow: () -> Void

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    Text("Gemini receives the summary below to turn it into audio.")
                        .font(.subheadline).foregroundStyle(MeyaDesign.muted)
                    Text(text).textSelection(.enabled).meyaPanel()
                    Button("Allow and play", systemImage: "speaker.wave.2") {
                        onAllow()
                        dismiss()
                    }
                    .buttonStyle(.tcPrimary)
                }
                .meyaPage()
            }
            .background(MeyaDesign.background.ignoresSafeArea())
            .navigationTitle("Use Gemini voice?")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Cancel") { dismiss() }
                }
            }
        }
    }
}
