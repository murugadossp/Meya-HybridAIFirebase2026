import SwiftUI

struct CommitmentDetailView: View {
    let id: UUID
    @Environment(AppModel.self) private var model
    @Environment(\.dismiss) private var dismiss
    @State private var showStopConfirm = false
    @State private var reminderDenied = false
    @State private var showExpiryEditor = false
    @State private var showPaidEditor = false
    @State private var expiry = Date.now
    @State private var paid = 0

    private var index: Int? { model.commitments.firstIndex { $0.id == id } }

    var body: some View {
        Group {
            if let index, let schedule = model.commitments[index].schedule {
                content(item: model.commitments[index], schedule: schedule)
            } else {
                Color.clear.onAppear { dismiss() }
            }
        }
        .tcScreen()
        .toolbar(.hidden, for: .navigationBar)
        .toolbar(.hidden, for: .tabBar)
    }

    private func content(item: TrackedCommitment, schedule: CommitmentSchedule) -> some View {
        let next = schedule.nextPayment()
        return ScrollView {
            VStack(spacing: 14) {
                HStack {
                    RoundIconButton(systemImage: "chevron.left", label: "Back", size: 44) { dismiss() }
                    Spacer()
                    StatusLabel(text: schedule.nextPayment() == nil ? "Payments complete" : "Active · \(item.source == .onDevice ? "on-device" : "cloud")")
                    Spacer()
                    Color.clear.frame(width: 44, height: 44)
                }

                VStack(spacing: 6) {
                    IconCircle(systemImage: item.symbol, size: 64, fill: .tcLime, tint: .tcBlack)
                    Text(item.name).font(.display(24, relativeTo: .title2)).tracking(-0.5).multilineTextAlignment(.center)
                    Text(billingNote(item, schedule)).font(.inter(13, relativeTo: .footnote)).foregroundStyle(.tcGrey)
                }
                .frame(maxWidth: .infinity)

                VStack(spacing: 2) {
                    Text("Next payment").font(.inter(13, relativeTo: .footnote)).foregroundStyle(.tcGrey)
                    if let next {
                        AmountText(Money.format(next.paise), size: 38)
                        Text("\(next.date.formatted(.dateTime.day().month(.abbreviated).year())) · \(DayCount.phrase(to: next.date))")
                            .font(.inter(11, relativeTo: .caption2)).foregroundStyle(.tcGrey)
                    } else {
                        Text("None left").font(.display(28, relativeTo: .title)).foregroundStyle(.tcGrey)
                    }
                    if schedule.endDate != nil {
                        PaymentTimeline(elapsed: schedule.elapsed(), finishesAmber: schedule.cancelBy != nil).padding(.top, 8)
                        HStack {
                            Text(shortMonth(item.startDate))
                            Spacer()
                            Text("Now")
                            Spacer()
                            Text(schedule.endDate.map(shortMonth) ?? "")
                        }
                        .font(.inter(11, relativeTo: .caption2)).foregroundStyle(.tcGrey)
                    }
                }
                .frame(maxWidth: .infinity)
                .tcCard()

                endCard(item: item, schedule: schedule)

                VStack(alignment: .leading, spacing: 8) {
                    Text("Paid so far").font(.headline)
                    if let confirmed = schedule.confirmedPaidPaise {
                        Text("\(Money.format(confirmed)) of \(Money.format(schedule.totalPaise))")
                            .font(.subheadline.monospacedDigit())
                        Text(item.confirmedPayments == 1 ? "1 payment confirmed by you" : "\(item.confirmedPayments ?? 0) payments confirmed by you")
                            .font(.caption).foregroundStyle(.tcGrey)
                    } else {
                        Text("Confirm the payments you’ve made so far.").font(.subheadline).foregroundStyle(.tcGrey)
                    }
                    Button("Update payments made") {
                        paid = item.confirmedPayments ?? 0
                        showPaidEditor = true
                    }
                    .frame(minHeight: 44)
                }
                .tcCard(padding: 16)
                .sheet(isPresented: $showPaidEditor) {
                    editor("Payments made") {
                        Stepper("Payments made: \(paid)", value: $paid, in: 0...schedule.paymentCount)
                    } onSave: {
                        guard let index = self.index else { return }
                        model.commitments[index].confirmedPayments = paid
                        let updated = model.commitments[index]
                        Task { await ReminderScheduler.schedule(updated) }
                        showPaidEditor = false
                    }
                }

                Button(item.remindersOn ? "Reminders on" : reminderTitle(schedule)) {
                    Task { await toggleReminders() }
                }
                .buttonStyle(.tcPrimary)
                .sensoryFeedback(.success, trigger: item.remindersOn)
                .padding(.top, 8)

                if reminderDenied {
                    Text("Notifications are off for Meya. Turn them on in Settings to get reminders.")
                        .font(.inter(11, relativeTo: .caption2)).foregroundStyle(.tcAmber)
                }

                if let audit = item.audit { contractEvidence(audit) }

                NavigationLink {
                    EvidenceView()
                } label: {
                    Text("See the original terms")
                }
                .buttonStyle(.tcGhost)
                .simultaneousGesture(TapGesture().onEnded { model.session.load(item.record) })

                Button("Stop tracking", role: .destructive) { showStopConfirm = true }
                    .buttonStyle(.tcGhost)
                    .foregroundStyle(.tcAmber)
                    .confirmationDialog("Stop tracking \(item.name)?", isPresented: $showStopConfirm, titleVisibility: .visible) {
                        Button("Stop tracking", role: .destructive) {
                            Task { await ReminderScheduler.cancel(item) }
                            model.commitments.removeAll { $0.id == id }
                        }
                    } message: {
                        Text("The saved scan stays in TrueCost history.")
                    }
            }
            .padding(.horizontal, TCMetric.screenPadding)
            .padding(.vertical, 12)
        }
    }

    /// "Nov ’26"
    private func shortMonth(_ date: Date) -> String {
        date.formatted(.dateTime.month(.abbreviated)) + " ’" + date.formatted(.dateTime.year(.twoDigits))
    }

    private func billingNote(_ item: TrackedCommitment, _ schedule: CommitmentSchedule) -> String {
        let day = item.startDate.formatted(.dateTime.day())
        switch schedule.period {
        case .monthly: return "\(schedule.paymentCount)-month commitment · billed monthly from the \(ordinal(Int(day) ?? 1))"
        case .yearly: return "\(schedule.paymentCount)-year commitment · billed yearly"
        case .oneTime: return "One-time payment"
        }
    }

    private func ordinal(_ n: Int) -> String {
        let suffix = (11...13).contains(n % 100) ? "th" : ["th", "st", "nd", "rd", "th", "th", "th", "th", "th", "th"][n % 10]
        return "\(n)\(suffix)"
    }

    @ViewBuilder
    private func endCard(item: TrackedCommitment, schedule: CommitmentSchedule) -> some View {
        if let notice = item.audit?.notice {
            VStack(alignment: .leading, spacing: 8) {
                if let by = schedule.cancelBy {
                    Text("Renewal notice by \(by.formatted(.dateTime.day().month(.abbreviated).year()))")
                        .font(.headline).foregroundStyle(.tcAmber)
                    if let expires = item.confirmedExpiry {
                        Text("Expiry you confirmed: \(expires.formatted(.dateTime.day().month(.abbreviated).year())).")
                            .font(.caption).foregroundStyle(.tcGrey)
                    }
                } else {
                    Text("Confirm the contract expiry date").font(.headline).foregroundStyle(.tcAmber)
                }
                Text("The contract asks for notice \(notice.daysBeforeExpiry) days before expiry.")
                    .font(.subheadline).foregroundStyle(.tcGrey)
                QuoteBlock(highlight: notice.quote)
                Text("Contract, page \(notice.page)").font(.caption).foregroundStyle(.tcGrey)
                if let fee = Finance.commitmentCost(item.terms).conditionalFee, fee > 0 {
                    Text("Early-cancellation fee in the offer: \(Money.format(fee, trimmed: true)).")
                        .font(.caption).foregroundStyle(.tcGrey)
                }
                Button(item.confirmedExpiry == nil ? "Confirm expiry date" : "Change expiry date") {
                    expiry = item.confirmedExpiry ?? schedule.endDate ?? .now
                    showExpiryEditor = true
                }
                .frame(minHeight: 44)
            }
            .tcWarnCard()
            .sheet(isPresented: $showExpiryEditor) {
                editor("Confirm expiry date") {
                    DatePicker("Contract expiry", selection: $expiry, in: item.startDate..., displayedComponents: .date)
                } onSave: {
                    guard let index = self.index else { return }
                    model.commitments[index].confirmedExpiry = Calendar.current.startOfDay(for: expiry)
                    let updated = model.commitments[index]
                    Task { await ReminderScheduler.schedule(updated) }
                    showExpiryEditor = false
                }
            }
        } else if let end = schedule.endDate {
            let endText = end.formatted(.dateTime.day().month(.abbreviated).year())
            VStack(alignment: .leading, spacing: 4) {
                Text(schedule.cancelBy != nil ? "Cancel by \(endText)" : "Ends \(endText)")
                    .font(.inter(14, weight: .semibold, relativeTo: .subheadline)).foregroundStyle(.tcAmber)
                Text(endBody(item, schedule))
                    .font(.inter(13, relativeTo: .footnote)).foregroundStyle(.tcGrey)
            }
            .tcWarnCard()
        }
    }

    private func endBody(_ item: TrackedCommitment, _ schedule: CommitmentSchedule) -> String {
        var parts: [String] = []
        switch item.terms.autoRenews {
        case true: parts.append("Otherwise it renews automatically.")
        case false: parts.append("The offer says it does not renew automatically.")
        case nil: parts.append("The offer doesn't say whether it renews.")
        }
        if let fee = item.terms.cancellationFee, fee > 0 {
            parts.append("Cancelling earlier costs \(Money.format(Int((fee * 100).rounded()), trimmed: true)).")
        }
        return parts.joined(separator: " ")
    }

    private func reminderTitle(_ schedule: CommitmentSchedule) -> String {
        if let by = schedule.cancelBy { return "Remind me before \(by.formatted(.dateTime.day().month(.abbreviated)))" }
        return "Remind me before each payment"
    }

    private func toggleReminders() async {
        guard let index else { return }
        reminderDenied = false
        if model.commitments[index].remindersOn {
            model.commitments[index].remindersOn = false
            await ReminderScheduler.cancel(model.commitments[index])
            return
        }
        guard await ReminderScheduler.requestPermission() else {
            reminderDenied = true
            return
        }
        guard let index = self.index else { return }
        model.commitments[index].remindersOn = true
        await ReminderScheduler.schedule(model.commitments[index])
    }

    private func contractEvidence(_ audit: CommitmentAudit) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            Text("Contract findings").font(.headline).accessibilityAddTraits(.isHeader)
            Text(audit.documentName).font(.caption).foregroundStyle(.tcGrey)
            ForEach(audit.findings.filter { $0.quote != audit.notice?.quote }) { finding in
                VStack(alignment: .leading, spacing: 6) {
                    Text(finding.title).font(.subheadline.weight(.semibold))
                    Text("Contract, page \(finding.page)").font(.caption).foregroundStyle(.tcGrey)
                    QuoteBlock(highlight: finding.quote)
                }
            }
        }
        .tcCard()
    }

    private func editor<Content: View>(_ title: String, @ViewBuilder content: () -> Content,
                                       onSave: @escaping () -> Void) -> some View {
        NavigationStack {
            Form { content() }
                .navigationTitle(title)
                .navigationBarTitleDisplayMode(.inline)
                .toolbar {
                    ToolbarItem(placement: .cancellationAction) {
                        Button("Cancel") {
                            showExpiryEditor = false
                            showPaidEditor = false
                        }
                    }
                    ToolbarItem(placement: .confirmationAction) {
                        Button("Save", action: onSave).fontWeight(.semibold)
                    }
                }
        }
        .presentationDetents([.medium, .large])
    }
}

/// Elapsed time in lime, what remains dashed, and the end in amber when it renews automatically.
private struct PaymentTimeline: View {
    let elapsed: Double
    let finishesAmber: Bool
    private let grey = Color(hex: 0x3A3B3C)

    var body: some View {
        GeometryReader { proxy in
            let width = proxy.size.width - 14
            ZStack(alignment: .leading) {
                HLine().stroke(grey, style: StrokeStyle(lineWidth: 3, dash: [6, 5])).frame(height: 3).padding(.horizontal, 7)
                Capsule().fill(Color.tcLime).frame(width: max(0, width * elapsed), height: 3).padding(.leading, 7)
                node(.tcLime).offset(x: 0)
                node(.tcLime).offset(x: width * elapsed)
                node(finishesAmber ? Color.tcAmber : grey).offset(x: width)
            }
            .frame(height: 14)
        }
        .frame(height: 14)
        .accessibilityHidden(true)
    }

    private func node(_ color: Color) -> some View {
        Circle().strokeBorder(color, lineWidth: 3).background(Circle().fill(Color.tcBlack)).frame(width: 14, height: 14)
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
