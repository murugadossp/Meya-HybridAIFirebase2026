import SwiftUI

/// The offer text on a paper card. Quotes the AI relied on can be highlighted in the text.
struct OfferPaper: View {
    let text: String
    var highlights: [Highlight] = []
    var emphasised: TermKind?
    var lineLimit: Int?

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            if let heading {
                Text(heading).font(.display(22, relativeTo: .title2)).tracking(-0.4)
            }
            Text(attributed)
                .font(.inter(13, relativeTo: .footnote))
                .lineSpacing(6)
                .lineLimit(lineLimit)
        }
        .foregroundStyle(Color.tcPaperInk)
        .padding(16)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(Color.tcPaper, in: RoundedRectangle(cornerRadius: 18, style: .continuous))
        .animation(.smooth, value: highlights)
        .animation(.smooth, value: emphasised)
        .accessibilityElement(children: .combine)
    }

    /// A short first sentence that holds the price ("₹999/month.") becomes the card's heading.
    private var split: (heading: String?, body: String) {
        let trimmed = text.trimmingCharacters(in: .whitespacesAndNewlines)
        if let dot = trimmed.firstIndex(of: "."), trimmed.distance(from: trimmed.startIndex, to: dot) <= 28 {
            let first = String(trimmed[..<dot])
            if first.contains(where: \.isNumber) {
                let rest = trimmed[trimmed.index(after: dot)...].trimmingCharacters(in: .whitespacesAndNewlines)
                if !rest.isEmpty { return (first, rest) }
            }
        }
        return (nil, trimmed)
    }

    private var heading: String? { split.heading }

    private var attributed: AttributedString {
        var result = AttributedString(split.body)
        for highlight in highlights {
            guard let range = result.range(of: highlight.quote, options: .caseInsensitive) else { continue }
            switch highlight.kind {
            case .lockIn:
                result[range].backgroundColor = Color.tcLime.opacity(0.45)
            default:
                result[range].backgroundColor = Color.tcAmber.opacity(highlight.kind == emphasised ? 0.6 : 0.4)
            }
        }
        return result
    }
}
