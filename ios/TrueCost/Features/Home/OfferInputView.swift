import SwiftUI

/// Where the offer text comes from: pasted by the user. (Screenshots follow with OCR.)
struct OfferInputView: View {
    @Environment(AppModel.self) private var model
    @Environment(\.dismiss) private var dismiss
    @FocusState private var focused: Bool

    @State private var text = ""
    let autoPaste: Bool
    let onSubmit: (String) -> Void

    private var words: Int { OfferPrompt.wordCount(text) }
    private var tooLong: Bool { model.mode == .private && words > OfferPrompt.maxOnDeviceWords }

    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            HStack(spacing: 12) {
                RoundIconButton(systemImage: "chevron.left", label: "Back", size: 44) { dismiss() }
                ScreenHeader(title: "Add the offer") { SourceBadge(kind: model.mode.badge) }
            }

            Text("Paste the offer or the terms you were shown. Nothing is guessed: details the text doesn't state stay unknown.")
                .font(.inter(14, relativeTo: .subheadline)).lineSpacing(4).foregroundStyle(.tcGrey)

            ZStack(alignment: .topLeading) {
                TextEditor(text: $text)
                    .font(.inter(15, relativeTo: .body))
                    .scrollContentBackground(.hidden)
                    .focused($focused)
                    .padding(12)
                    .accessibilityLabel("Offer text")
                if text.isEmpty {
                    Text("Paste the offer here…")
                        .font(.inter(15, relativeTo: .body)).foregroundStyle(.tcGrey)
                        .padding(.horizontal, 17).padding(.vertical, 20)
                        .allowsHitTesting(false)
                        .accessibilityHidden(true)
                }
            }
            .frame(maxHeight: .infinity)
            .background(Color.tcChar, in: RoundedRectangle(cornerRadius: TCMetric.cardRadius, style: .continuous))

            HStack(spacing: 8) {
                chip("Paste", systemImage: "doc.on.clipboard") { paste() }
                chip("Use sample", systemImage: "text.badge.plus") { text = ScanRecord.fitZoneSample.text }
                Spacer()
                Text("\(words) words")
                    .font(.inter(11, relativeTo: .caption2)).foregroundStyle(tooLong ? Color.tcAmber : Color.tcGrey)
            }

            if tooLong {
                Text("This is long for on-device AI. Shorter excerpts work best, or use Deep audit for full contracts.")
                    .font(.inter(11, relativeTo: .caption2)).foregroundStyle(.tcAmber)
            }

            Button("Read the fine print") {
                focused = false
                onSubmit(text.trimmingCharacters(in: .whitespacesAndNewlines))
            }
            .buttonStyle(.tcPrimary)
            .disabled(text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty || tooLong)
            .opacity(text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty || tooLong ? 0.5 : 1)

            MetaNote(systemImage: "lock", text: model.mode == .private ? "Nothing leaves this phone" : "Only what you approve is sent")
        }
        .padding(.horizontal, TCMetric.screenPadding)
        .padding(.vertical, 12)
        .tcScreen()
        .toolbar(.hidden, for: .navigationBar)
        .toolbar(.hidden, for: .tabBar)
        .onAppear { if autoPaste { paste() } }
    }

    private func paste() {
        if let string = UIPasteboard.general.string, !string.isEmpty { text = string }
    }

    private func chip(_ title: String, systemImage: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Label(title, systemImage: systemImage)
                .font(.inter(13, weight: .medium, relativeTo: .footnote))
                .padding(.horizontal, 14).padding(.vertical, 9)
                .background(Color.tcChar2, in: Capsule())
        }
        .buttonStyle(.plain)
    }
}
