import SwiftUI

struct RevealView: View {
    @Environment(AppModel.self) private var model
    @Environment(\.dismiss) private var dismiss
    let onShowEvidence: () -> Void
    let onEdit: () -> Void
    let onAudit: () -> Void
    let onUpdateTerms: (OfferTerms) -> Void

    @State private var newPrice: Double?
    @State private var newMonths: Int?
    @State private var simulateCancel = false
    @State private var selected: TermKind?
    @State private var revealed = false
    @State private var showTrack = false
    @State private var playback = ReadAloudPlayback()

    private var session: ScanSession { model.session }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                HStack(spacing: 12) {
                    RoundIconButton(systemImage: "chevron.left", label: "Back", size: 44) { dismiss() }
                    ScreenHeader(title: "TrueCost reveal") { SourceBadge(kind: session.source.badge) }
                }

                totalCard

                // The script doesn't say "before tax", so an unknown-tax total isn't read aloud.
                if let total = session.cost.total, !session.cost.taxUnknown {
                    ReadAloudControls(
                        script: SpeechScriptBuilder.forReveal(
                            totalPaise: total, months: session.cost.months > 0 ? session.cost.months : nil,
                            language: MeyaVoicePreferences.language),
                        isDictating: false, playback: playback, allowsCloud: session.source == .cloud)
                }

                if session.cost.total == nil {
                    missingInputs
                }

                if !session.hiddenCosts.isEmpty || session.lockInLabel != nil {
                    warningCard
                }

                if let fee = session.cost.conditionalFee, fee > 0 {
                    HStack {
                        Text("Simulate early cancellation").font(.inter(14, relativeTo: .subheadline))
                        Spacer(minLength: 8)
                        Toggle("Simulate early cancellation", isOn: $simulateCancel.animation(.smooth))
                            .labelsHidden()
                            .tint(.tcAmber)
                    }
                    .tcCard(radius: TCMetric.cardRadius, padding: 16)
                    if simulateCancel {
                        Text("An early cancellation adds a \(Money.format(fee, trimmed: true)) fee. What you pay in total depends on when you cancel.")
                            .font(.footnote)
                            .foregroundStyle(.tcAmber)
                    }
                }

                if !session.ignoredSentences.isEmpty { ignoredCard }

                OfferPaper(text: session.text, highlights: selected.map { kind in session.highlights.filter { $0.kind == kind } } ?? [], emphasised: selected)

                Button("Show me where it says that", action: onShowEvidence)
                    .buttonStyle(.tcPrimary)
                    .padding(.top, 4)

                if session.cost.total != nil {
                    trackButton
                }

                if session.cost.total != nil {
                    Button("Edit offer details", action: onEdit).buttonStyle(.tcGhost)
                }

                Button("Check the full contract (PDF)", systemImage: "doc.text", action: onAudit)
                    .buttonStyle(.tcGhost)

                if session.source == .onDevice && session.seconds > 0 {
                    MetaNote(text: String(format: "Read on-device in %.1f s", session.seconds))
                }
            }
            .padding(.horizontal, TCMetric.screenPadding)
            .padding(.vertical, 12)
        }
        .scrollDismissesKeyboard(.interactively)
        .tcScreen()
        .toolbar(.hidden, for: .navigationBar)
        .toolbar(.hidden, for: .tabBar)
        .sheet(isPresented: $showTrack) {
            TrackSheet(record: session.record) { name, date, paid in
                model.track(session.record, name: name, startDate: date, confirmedPayments: paid)
                showTrack = false
            }
        }
        .sensoryFeedback(.success, trigger: revealed)
        .sensoryFeedback(.impact, trigger: simulateCancel)
        .onAppear { revealed = true }
    }

    private var missingInputs: some View {
        let needsPrice = session.terms.advertisedPrice == nil
        let needsMonths = session.terms.minimumCommitmentMonths == nil && session.terms.billingPeriod != .oneTime

        return VStack(alignment: .leading, spacing: 10) {
            Text("Add any missing details you know to see the total.")
                .font(.subheadline)
                .foregroundStyle(.tcGrey)

            if needsPrice {
                Text(session.terms.introPrice == nil ? "Regular price" : "Price after the introductory offer")
                    .font(.subheadline.weight(.medium))
                OfferNumberField(prefix: "₹", placeholder: "Not stated", value: $newPrice)
            }

            if needsMonths {
                Text("Minimum commitment").font(.subheadline.weight(.medium))
                OfferTermMonthsField(suffix: "months", value: $newMonths)
            }

            if needsPrice || needsMonths {
                Button("Apply details") {
                    var terms = session.terms
                    if needsPrice, let newPrice { terms.advertisedPrice = newPrice }
                    if needsMonths, let newMonths, newMonths > 0 { terms.minimumCommitmentMonths = newMonths }
                    onUpdateTerms(terms)
                }
                .buttonStyle(.tcPrimary)
                .disabled((!needsPrice || newPrice == nil) && (!needsMonths || (newMonths ?? 0) < 1))
            }

            Button("Edit all details", action: onEdit).buttonStyle(.tcGhost)
        }
        .tcCard(padding: 16)
    }

    private var tracked: Bool { model.isTracking(session.record) }

    private var trackButton: some View {
        Button {
            if tracked { model.selectedTab = .commitments } else { showTrack = true }
        } label: {
            Label(tracked ? "Saved · see Subscriptions" : "Save as commitment", systemImage: tracked ? "checkmark.circle.fill" : "calendar.badge.plus")
        }
        .buttonStyle(.tcGhost)
        .foregroundStyle(tracked ? Color.tcLime : Color.tcWhite)
    }

    // MARK: Total

    private var totalCard: some View {
        let cost = session.cost
        let terms = session.terms
        return VStack(alignment: .leading, spacing: 0) {
            if let price = terms.advertisedPrice {
                Text("Advertised").font(.inter(14, relativeTo: .subheadline)).foregroundStyle(.tcGrey)
                Text(ScanSession.priceText(terms, price))
                    .strikethrough()
                    .font(.inter(18, relativeTo: .headline)).monospacedDigit().foregroundStyle(.tcGrey)
            }

            Text(label(cost: cost))
                .font(.inter(14, relativeTo: .subheadline)).foregroundStyle(.tcGrey)
                .padding(.top, terms.advertisedPrice == nil ? 0 : 12)

            if let total = cost.total {
                AmountText(Money.format(total), size: 44)
            } else {
                Text("Needs your input")
                    .font(.display(30, relativeTo: .title)).foregroundStyle(.tcAmber)
            }

            Text(note(cost: cost))
                .font(.inter(11, relativeTo: .caption2)).foregroundStyle(.tcGrey)
                .padding(.top, 2)

            if cost.total != nil, cost.months > 0, terms.billingPeriod == .monthly {
                HStack(spacing: 4) {
                    ForEach(0..<min(cost.months, 24), id: \.self) { _ in
                        Capsule()
                            .fill(Color.tcLime)
                            .frame(height: 8)
                    }
                }
                .padding(.top, 12)
                .accessibilityHidden(true)
            }
        }
        .tcCard(radius: TCMetric.cardRadius, padding: 22)
    }

    private func label(cost: CommitmentCost) -> String {
        if cost.total == nil { return "Real cost" }
        let base = session.terms.billingPeriod == .oneTime ? "One-time payment" : "\(cost.months)-month commitment"
        return cost.taxUnknown ? "\(base), before tax" : base
    }

    private func note(cost: CommitmentCost) -> String {
        let terms = session.terms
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
        let count = hidden.count + (session.lockInLabel == nil ? 0 : 1)
        return VStack(alignment: .leading, spacing: 8) {
            Label("\(count) condition\(count == 1 ? "" : "s") you might have missed", systemImage: "exclamationmark.triangle")
                .font(.inter(14, weight: .semibold, relativeTo: .subheadline)).foregroundStyle(.tcAmber)
            Text("Tap one to see where the offer says it.")
                .font(.inter(13, relativeTo: .footnote)).foregroundStyle(.tcGrey)
            FlowLayout(spacing: 6) {
                ForEach(hidden) { chip($0.label, kind: $0.kind) }
                if let lockIn = session.lockInLabel { chip(lockIn, kind: .lockIn) }
            }
            if session.cost.conditionalFee != nil, session.terms.cancellationFee ?? 0 > 0, let fee = session.cost.conditionalFee {
                Text("Plus \(Money.format(fee)) if you cancel early (not included above).")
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
