import SwiftUI

/// Shows exactly what will leave the phone, with personal details masked, and lets the user edit it.
/// Nothing is sent until "Allow and send" is tapped.
struct CloudConsentSheet: View {
    let title: String
    let reason: String?
    let original: String
    let onAllow: (String) -> Void
    let onKeepOnDevice: () -> Void

    @State private var approved: String
    @State private var removed: [PersonalInfoRedactor.Removed]
    @State private var showText = false

    init(title: String = "Send to cloud for a deep audit?", reason: String? = nil, original: String,
         onAllow: @escaping (String) -> Void, onKeepOnDevice: @escaping () -> Void) {
        self.title = title
        self.reason = reason
        self.original = original
        self.onAllow = onAllow
        self.onKeepOnDevice = onKeepOnDevice
        let result = PersonalInfoRedactor.redact(original)
        _approved = State(initialValue: result.clean)
        _removed = State(initialValue: result.removed)
    }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                Text(title).font(.display(20, relativeTo: .title3)).tracking(-0.4)
                if let reason {
                    Text(reason).font(.inter(13, relativeTo: .footnote)).foregroundStyle(.tcAmber)
                }
                Text(removed.isEmpty
                     ? "Check this preview and remove anything personal before sending."
                     : "We flagged details that look personal. Check this preview and remove anything else before sending.")
                    .font(.inter(14, relativeTo: .subheadline)).lineSpacing(4).foregroundStyle(.tcGrey)

                VStack(alignment: .leading, spacing: 4) {
                    ForEach(Array(removed.prefix(6).enumerated()), id: \.offset) { _, item in
                        (Text("\(item.kind.rawValue): ") + Text(masked(item.text)).strikethrough().foregroundStyle(Color(hex: 0x666666)) + Text(" \(PersonalInfoRedactor.mask)"))
                    }
                    if removed.count > 6 {
                        Text("and \(removed.count - 6) more").foregroundStyle(.tcGrey)
                    }
                    Text("Offer text: \(OfferPrompt.wordCount(approved).formatted()) words")
                }
                .font(.inter(13, relativeTo: .footnote)).lineSpacing(4).foregroundStyle(.tcGrey)
                .padding(14)
                .frame(maxWidth: .infinity, alignment: .leading)
                .background(Color.tcBlack, in: RoundedRectangle(cornerRadius: 18, style: .continuous))

                DisclosureGroup("Review and edit the exact text", isExpanded: $showText) {
                    TextEditor(text: $approved)
                        .font(.inter(13, relativeTo: .footnote))
                        .scrollContentBackground(.hidden)
                        .frame(minHeight: 160)
                        .padding(8)
                        .background(Color.tcBlack, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                }
                .font(.inter(14, weight: .medium, relativeTo: .subheadline))
                .tint(.tcLime)

                Button("Allow and send") { onAllow(approved) }
                    .buttonStyle(.tcPrimary)
                    .disabled(approved.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                    .sensoryFeedback(.success, trigger: showText)

                Button("Keep on device", action: onKeepOnDevice)
                    .buttonStyle(.tcGhost)

                MetaNote(systemImage: "lock", text: "Sent through Firebase AI Logic to Gemini. Meya keeps your saved records on this phone.")
            }
            .padding(.horizontal, TCMetric.screenPadding)
            .padding(.top, 28)
            .padding(.bottom, 12)
        }
        .foregroundStyle(.tcWhite)
        .font(.inter(16))
        .presentationBackground(Color.tcChar)
        .presentationCornerRadius(32)
        .presentationDetents([.large])
        .presentationDragIndicator(.visible)
        .interactiveDismissDisabled()
    }

    /// Shows the shape of what was removed, never all of it.
    private func masked(_ text: String) -> String {
        guard text.count > 4 else { return String(repeating: "•", count: text.count) }
        return String(text.prefix(2)) + String(repeating: "•", count: max(3, text.count - 5)) + String(text.suffix(3))
    }
}
