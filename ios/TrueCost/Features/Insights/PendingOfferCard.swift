import SwiftUI

/// The offer Meya read aloud, with the total and the user's two choices: save it, or review the full Reveal.
struct PendingOfferCard: View {
    var offer: PendingLiveOffer
    var onConfirm: () -> Void
    /// Nil hides the Reveal button.
    var onOpenReveal: (() -> Void)?

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            Label("Pending offer", systemImage: "doc.text.magnifyingglass")
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(.tcLime)
            Text(offer.name).font(.headline)
            if let total = offer.cost.total {
                Text(Money.format(total, trimmed: true))
                    .font(.display(32, relativeTo: .title))
                    .monospacedDigit()
                Text("Total cost").font(.caption).foregroundStyle(MeyaDesign.muted)
            } else if !offer.cost.missing.isEmpty {
                Text("Not enough detail yet: \(offer.cost.missing.joined(separator: ", ")).")
                    .font(.footnote).foregroundStyle(.tcAmber)
            }
            if !offer.breakdown.isEmpty {
                Text(offer.breakdown).font(.footnote).foregroundStyle(MeyaDesign.muted)
            }
            if offer.isSaved {
                Label("Saved to Subscriptions ✓", systemImage: "checkmark.circle.fill")
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(.tcLime)
            } else {
                Button("Confirm & Save to Subscriptions", systemImage: "checkmark", action: onConfirm)
                    .buttonStyle(.tcPrimary)
                    .disabled(offer.cost.total == nil)
            }
            if let onOpenReveal {
                Button("Open full Reveal", systemImage: "arrow.up.right", action: onOpenReveal)
                    .frame(maxWidth: .infinity, minHeight: 44)
                    .buttonStyle(.bordered)
            }
        }
        .meyaPanel()
    }
}
