import SwiftUI

struct RevealView: View {
    @Environment(AppModel.self) private var model
    @Environment(\.dismiss) private var dismiss
    let onShowEvidence: () -> Void

    @State private var simulateCancel = false
    @State private var selected: TermKind?
    @State private var revealed = false

    private var offer: Offer { model.offer }
    private let cancelAfterMonths = 6

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                HStack(spacing: 12) {
                    RoundIconButton(systemImage: "chevron.left", label: "Back", size: 44) { dismiss() }
                    ScreenHeader(title: "TrueCost reveal") { SourceBadge(kind: model.mode.badge) }
                }

                totalCard
                warningCard

                HStack {
                    Text("Simulate early cancellation").font(.inter(14, relativeTo: .subheadline))
                    Spacer(minLength: 8)
                    Toggle("Simulate early cancellation", isOn: $simulateCancel.animation(.smooth))
                        .labelsHidden()
                        .tint(.tcAmber)
                }
                .tcCard(radius: TCMetric.cardRadius, padding: 16)

                OfferPaper(offer: offer, highlighted: selected.map { [$0] } ?? [], emphasised: selected)

                Button("Show me where it says that", action: onShowEvidence)
                    .buttonStyle(.tcPrimary)
                    .padding(.top, 4)
            }
            .padding(.horizontal, TCMetric.screenPadding)
            .padding(.vertical, 12)
        }
        .tcScreen()
        .toolbar(.hidden, for: .navigationBar)
        .toolbar(.hidden, for: .tabBar)
        .sensoryFeedback(.success, trigger: revealed)
        .sensoryFeedback(.impact, trigger: simulateCancel)
        .onAppear { revealed = true }
    }

    private var totalCard: some View {
        VStack(alignment: .leading, spacing: 0) {
            Text("Advertised").font(.inter(14, relativeTo: .subheadline)).foregroundStyle(.tcGrey)
            Text(offer.headline)
                .strikethrough()
                .font(.inter(18, relativeTo: .headline)).monospacedDigit().foregroundStyle(.tcGrey)
            Text(simulateCancel ? "If you cancel after \(cancelAfterMonths) months" : "\(offer.months)-month commitment")
                .font(.inter(14, relativeTo: .subheadline)).foregroundStyle(.tcGrey)
                .padding(.top, 12)
            AmountText(Money.format(simulateCancel ? offer.earlyCancelTotalPaise(afterMonths: cancelAfterMonths) : offer.totalPaise), size: 44)
            Text(simulateCancel
                 ? "Illustrative: \(cancelAfterMonths) × ₹999 + GST + ₹2,000 fee. Assumes no remaining payments are owed and no GST on the fee."
                 : "\(offer.months) × ₹999 + \(offer.gstPercent)% GST")
                .font(.inter(11, relativeTo: .caption2)).foregroundStyle(.tcGrey)
                .padding(.top, 2)
            HStack(spacing: 4) {
                ForEach(0..<offer.months, id: \.self) { month in
                    Capsule()
                        .fill(simulateCancel && month == 5 ? Color.tcAmber : Color.tcLime)
                        .frame(height: 8)
                }
            }
            .padding(.top, 12)
            .accessibilityHidden(true)
        }
        .tcCard(radius: TCMetric.cardRadius, padding: 22)
    }

    private var warningCard: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text("⚠ 2 conditions you might have missed")
                .font(.inter(14, weight: .semibold, relativeTo: .subheadline)).foregroundStyle(.tcAmber)
            Text("Tap one to see where the offer says it.")
                .font(.inter(13, relativeTo: .footnote)).foregroundStyle(.tcGrey)
            FlowLayout(spacing: 6) {
                chip("\(offer.gstPercent)% GST excluded", kind: .gst)
                chip("\(Money.format(offer.cancellationFeePaise, trimmed: true)) cancellation fee", kind: .cancellationFee)
                chip("\(offer.months)-month lock-in", kind: .lockIn)
            }
        }
        .tcWarnCard()
    }

    private func chip(_ title: String, kind: TermKind) -> some View {
        let isOn = selected == kind
        return Button {
            selected = isOn ? nil : kind
        } label: {
            Text(title)
                .font(.inter(12, weight: .medium, relativeTo: .caption))
                .foregroundStyle(isOn ? Color.tcBlack : Color.tcAmber)
                .padding(.horizontal, 10)
                .padding(.vertical, 6)
                .background(isOn ? Color.tcAmber : Color.tcAmber.opacity(0.12), in: Capsule())
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(isOn ? .isSelected : [])
    }
}
