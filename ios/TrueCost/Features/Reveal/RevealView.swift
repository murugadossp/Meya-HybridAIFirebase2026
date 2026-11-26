import SwiftUI

struct RevealView: View {
    @Environment(AppModel.self) private var model
    @Environment(\.dismiss) private var dismiss
    let onShowEvidence: () -> Void

    @State private var simulateCancel = false
    @State private var selected: TermKind?
    @State private var revealed = false
    @State private var showTrack = false

    private var session: ScanSession { model.session }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                HStack(spacing: 12) {
                    RoundIconButton(systemImage: "chevron.left", label: "Back", size: 44) { dismiss() }
                    ScreenHeader(title: "TrueCost reveal") { SourceBadge(kind: session.source.badge) }
                }

                totalCard

                if !session.hiddenCosts.isEmpty || session.lockInLabel != nil {
                    warningCard
                }

                if session.cancelAfterMonths != nil {
                    HStack {
                        Text("Simulate early cancellation").font(.inter(14, relativeTo: .subheadline))
                        Spacer(minLength: 8)
                        Toggle("Simulate early cancellation", isOn: $simulateCancel.animation(.smooth))
                            .labelsHidden()
                            .tint(.tcAmber)
                    }
                    .tcCard(radius: TCMetric.cardRadius, padding: 16)
                }

                if !session.ignoredSentences.isEmpty { ignoredCard }

                OfferPaper(text: session.text, highlights: selected.map { kind in session.highlights.filter { $0.kind == kind } } ?? [], emphasised: selected)

                Button("Show me where it says that", action: onShowEvidence)
                    .buttonStyle(.tcPrimary)
                    .padding(.top, 4)

                if session.cost.total != nil {
                    trackButton
                }

                if session.source == .onDevice && session.seconds > 0 {
                    MetaNote(text: String(format: "Read on-device in %.1f s", session.seconds))
                }
            }
            .padding(.horizontal, TCMetric.screenPadding)
            .padding(.vertical, 12)
        }
        .tcScreen()
        .toolbar(.hidden, for: .navigationBar)
        .toolbar(.hidden, for: .tabBar)
        .sheet(isPresented: $showTrack) {
            TrackSheet(name: session.name) { name, date in
                model.track(session.record, name: name, startDate: date)
                showTrack = false
            }
        }
        .sensoryFeedback(.success, trigger: revealed)
        .sensoryFeedback(.impact, trigger: simulateCancel)
        .onAppear { revealed = true }
    }

    private var tracked: Bool { model.isTracking(session.record) }

    private var trackButton: some View {
        Button {
            if tracked { model.selectedTab = .commitments } else { showTrack = true }
        } label: {
            Label(tracked ? "Tracking · see My commitments" : "Track this commitment", systemImage: tracked ? "checkmark.circle.fill" : "calendar.badge.plus")
        }
        .buttonStyle(.tcGhost)
        .foregroundStyle(tracked ? Color.tcLime : Color.tcWhite)
    }

    // MARK: Total

    private var totalCard: some View {
        let cost = session.cost
        let terms = session.terms
        let showCancel = simulateCancel && session.earlyCancelTotal != nil

        return VStack(alignment: .leading, spacing: 0) {
            if let price = terms.advertisedPrice {
                Text("Advertised").font(.inter(14, relativeTo: .subheadline)).foregroundStyle(.tcGrey)
                Text(ScanSession.priceText(terms, price))
                    .strikethrough()
                    .font(.inter(18, relativeTo: .headline)).monospacedDigit().foregroundStyle(.tcGrey)
            }

            Text(label(cost: cost, showCancel: showCancel))
                .font(.inter(14, relativeTo: .subheadline)).foregroundStyle(.tcGrey)
                .padding(.top, terms.advertisedPrice == nil ? 0 : 12)

            if showCancel, let total = session.earlyCancelTotal {
                AmountText(Money.format(total), size: 44)
            } else if let total = cost.total {
                AmountText(Money.format(total), size: 44)
            } else {
                Text("Needs your input")
                    .font(.display(30, relativeTo: .title)).foregroundStyle(.tcAmber)
            }

            Text(note(cost: cost, showCancel: showCancel))
                .font(.inter(11, relativeTo: .caption2)).foregroundStyle(.tcGrey)
                .padding(.top, 2)

            if cost.total != nil, cost.months > 0, terms.billingPeriod == .monthly {
                HStack(spacing: 4) {
                    ForEach(0..<min(cost.months, 24), id: \.self) { month in
                        Capsule()
                            .fill(showCancel && month == (session.cancelAfterMonths ?? 0) - 1 ? Color.tcAmber : Color.tcLime)
                            .frame(height: 8)
                    }
                }
                .padding(.top, 12)
                .accessibilityHidden(true)
            }
        }
        .tcCard(radius: TCMetric.cardRadius, padding: 22)
    }

    private func label(cost: CommitmentCost, showCancel: Bool) -> String {
        if showCancel, let after = session.cancelAfterMonths { return "If you cancel after \(after) months" }
        if cost.total == nil { return "Real cost" }
        let base = session.terms.billingPeriod == .oneTime ? "One-time payment" : "\(cost.months)-month commitment"
        return cost.taxUnknown ? "\(base), before tax" : base
    }

    private func note(cost: CommitmentCost, showCancel: Bool) -> String {
        let terms = session.terms
        if showCancel, let after = session.cancelAfterMonths {
            let paid = "\(after) × \(terms.advertisedPrice.map { "₹\(Finance.plain($0))" } ?? "")"
            if terms.cancellationFee == 0 {
                return "Illustrative: \(paid) + tax. The offer says there is no cancellation fee. Assumes no remaining payments are owed."
            }
            return "Illustrative: \(paid) + tax + the cancellation fee. Assumes no remaining payments are owed and no tax on the fee."
        }
        if cost.total == nil { return "Not stated in the offer: \(cost.missing.joined(separator: ", "))." }
        if cost.taxUnknown { return "Tax not stated. \(Finance.breakdownText(terms, cost))" }
        return Finance.breakdownText(terms, cost)
    }

    /// Tells the user that part of the text was talking to the AI and was left out of the reading.
    private var ignoredCard: some View {
        VStack(alignment: .leading, spacing: 6) {
            Text("Part of this text was aimed at an AI")
                .font(.inter(14, weight: .semibold, relativeTo: .subheadline)).foregroundStyle(.tcAmber)
            Text("It was ignored, and nothing in it was used for the numbers above:")
                .font(.inter(13, relativeTo: .footnote)).foregroundStyle(.tcGrey)
            ForEach(session.ignoredSentences, id: \.self) { sentence in
                Text("“\(sentence)”").strikethrough()
                    .font(.inter(12, relativeTo: .caption)).foregroundStyle(.tcGrey)
            }
        }
        .tcWarnCard()
    }

    // MARK: Hidden costs

    private var warningCard: some View {
        let hidden = session.hiddenCosts
        return VStack(alignment: .leading, spacing: 8) {
            Text(hidden.isEmpty ? "What you're committing to" : "⚠ \(hidden.count) condition\(hidden.count == 1 ? "" : "s") you might have missed")
                .font(.inter(14, weight: .semibold, relativeTo: .subheadline)).foregroundStyle(.tcAmber)
            Text("Tap one to see where the offer says it.")
                .font(.inter(13, relativeTo: .footnote)).foregroundStyle(.tcGrey)
            FlowLayout(spacing: 6) {
                ForEach(hidden) { chip($0.label, kind: $0.kind) }
                if let lockIn = session.lockInLabel { chip(lockIn, kind: .lockIn) }
            }
            if session.cost.conditionalFee != nil, session.terms.cancellationFee ?? 0 > 0, let fee = session.cost.conditionalFee {
                Text("⚠ Plus \(Money.format(fee)) if you cancel early (not included above).")
                    .font(.inter(13, relativeTo: .footnote)).foregroundStyle(.tcAmber)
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

/// Asks when the first payment is or was. Everything else comes from the offer.
private struct TrackSheet: View {
    @State var name: String
    @State private var date = Date()
    let onTrack: (String, Date) -> Void

    init(name: String, onTrack: @escaping (String, Date) -> Void) {
        _name = State(initialValue: name)
        self.onTrack = onTrack
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            Text("Track this commitment").font(.display(20, relativeTo: .title3)).tracking(-0.4)
            Text("TrueCost works out each payment and the cancel-by date from the offer. It only needs to know when the first payment is.")
                .font(.inter(14, relativeTo: .subheadline)).lineSpacing(4).foregroundStyle(.tcGrey)

            TextField("Name", text: $name)
                .font(.inter(16))
                .padding(.horizontal, 16).frame(minHeight: 48)
                .background(Color.tcBlack, in: Capsule())

            DatePicker("First payment", selection: $date, displayedComponents: .date)
                .font(.inter(15))
                .tint(.tcLime)
                .padding(.horizontal, 16).frame(minHeight: 48)
                .background(Color.tcBlack, in: Capsule())

            Button("Track") { onTrack(name.trimmingCharacters(in: .whitespaces).isEmpty ? "Commitment" : name, date) }
                .buttonStyle(.tcPrimary)
                .padding(.top, 4)
        }
        .padding(.horizontal, TCMetric.screenPadding)
        .padding(.top, 28)
        .padding(.bottom, 12)
        .frame(maxHeight: .infinity, alignment: .top)
        .foregroundStyle(.tcWhite)
        .font(.inter(16))
        .presentationBackground(Color.tcChar)
        .presentationCornerRadius(32)
        .presentationDetents([.height(400)])
        .presentationDragIndicator(.visible)
    }
}
