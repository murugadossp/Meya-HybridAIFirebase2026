import SwiftUI

/// Roadmap screen: not part of the MVP.
struct CommitmentDetailView: View {
    let item: Commitment
    @Environment(\.dismiss) private var dismiss
    @Environment(AppModel.self) private var model
    @State private var reminderSet = false

    var body: some View {
        ScrollView {
            VStack(spacing: 14) {
                HStack {
                    RoundIconButton(systemImage: "chevron.left", label: "Back", size: 44) { dismiss() }
                    Spacer()
                    StatusLabel(text: "Active · on-device")
                    Spacer()
                    Color.clear.frame(width: 44, height: 44)
                }

                VStack(spacing: 6) {
                    IconCircle(systemImage: item.symbol, size: 64, fill: .tcLime, tint: .tcBlack)
                    Text(item.name).font(.display(24, relativeTo: .title2)).tracking(-0.5)
                    Text(item.billingNote).font(.inter(13, relativeTo: .footnote)).foregroundStyle(.tcGrey)
                }
                .frame(maxWidth: .infinity)

                VStack(spacing: 2) {
                    Text("Next payment").font(.inter(13, relativeTo: .footnote)).foregroundStyle(.tcGrey)
                    AmountText(Money.format(item.amountPaise), size: 38)
                    Text(item.nextPaymentNote).font(.inter(11, relativeTo: .caption2)).foregroundStyle(.tcGrey)
                    PaymentTimeline().padding(.top, 8)
                    HStack {
                        Text("Nov"); Spacer(); Text("Dec"); Spacer(); Text("Jan"); Spacer(); Text("…"); Spacer(); Text("Nov ’27")
                    }
                    .font(.inter(11, relativeTo: .caption2)).foregroundStyle(.tcGrey)
                }
                .frame(maxWidth: .infinity)
                .tcCard()

                VStack(alignment: .leading, spacing: 4) {
                    Text(item.cancelByTitle).font(.inter(14, weight: .semibold, relativeTo: .subheadline)).foregroundStyle(.tcAmber)
                    Text(item.cancelByBody).font(.inter(13, relativeTo: .footnote)).foregroundStyle(.tcGrey)
                }
                .tcWarnCard(padding: 16)

                HStack {
                    Text("Paid so far").font(.inter(14, relativeTo: .subheadline))
                    Spacer(minLength: 8)
                    Text(item.paidNote).font(.inter(15, relativeTo: .subheadline)).monospacedDigit()
                }
                .tcCard(padding: 16)

                Button(reminderSet ? "Reminder set" : item.reminderTitle) { reminderSet.toggle() }
                    .buttonStyle(.tcPrimary)
                    .sensoryFeedback(.success, trigger: reminderSet)
                    .padding(.top, 8)

                if item.hasOriginalTerms {
                    NavigationLink {
                        EvidenceView()
                    } label: {
                        Text("See the original terms")
                    }
                    .buttonStyle(.tcGhost)
                    .simultaneousGesture(TapGesture().onEnded { model.session.load(.fitZoneSample) })
                }
            }
            .padding(.horizontal, TCMetric.screenPadding)
            .padding(.vertical, 12)
        }
        .tcScreen()
        .toolbar(.hidden, for: .navigationBar)
        .toolbar(.hidden, for: .tabBar)
    }
}

/// Past payments in lime, future ones dashed, and the cancel-by point in amber.
private struct PaymentTimeline: View {
    private let grey = Color(hex: 0x3A3B3C)

    var body: some View {
        HStack(spacing: 0) {
            node(.tcLime); solid
            node(.tcLime); dashed
            node(grey); dashed
            node(grey); dashed
            node(.tcAmber)
        }
        .frame(height: 14)
        .accessibilityHidden(true)
    }

    private func node(_ color: Color) -> some View {
        Circle().strokeBorder(color, lineWidth: 3).background(Circle().fill(Color.tcBlack)).frame(width: 14, height: 14)
    }

    private var solid: some View {
        Capsule().fill(Color.tcLime).frame(height: 3).frame(maxWidth: .infinity)
    }

    private var dashed: some View {
        HLine().stroke(grey, style: StrokeStyle(lineWidth: 3, dash: [6, 5])).frame(height: 3).frame(maxWidth: .infinity)
    }
}

private struct HLine: Shape {
    func path(in rect: CGRect) -> Path {
        var p = Path()
        p.move(to: CGPoint(x: rect.minX, y: rect.midY))
        p.addLine(to: CGPoint(x: rect.maxX, y: rect.midY))
        return p
    }
}
