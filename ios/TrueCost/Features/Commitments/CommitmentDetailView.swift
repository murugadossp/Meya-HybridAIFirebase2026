import SwiftUI

struct CommitmentDetailView: View {
    let id: UUID
    @Environment(AppModel.self) private var model
    @Environment(\.dismiss) private var dismiss
    @State private var showStopConfirm = false
    @State private var reminderDenied = false

    private var index: Int? { model.commitments.firstIndex { $0.id == id } }

    var body: some View {
        Group {
            if let index, let schedule = model.commitments[index].schedule {
                content(item: model.commitments[index], schedule: schedule, index: index)
            } else {
                Color.clear.onAppear { dismiss() }
            }
        }
        .tcScreen()
        .toolbar(.hidden, for: .navigationBar)
        .toolbar(.hidden, for: .tabBar)
    }

    private func content(item: TrackedCommitment, schedule: CommitmentSchedule, index: Int) -> some View {
        let next = schedule.nextPayment()
        return ScrollView {
            VStack(spacing: 14) {
                HStack {
                    RoundIconButton(systemImage: "chevron.left", label: "Back", size: 44) { dismiss() }
                    Spacer()
                    StatusLabel(text: schedule.isFinished ? "Finished" : "Active · \(item.source == .onDevice ? "on-device" : "cloud")")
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

                HStack {
                    Text("Paid so far").font(.inter(14, relativeTo: .subheadline))
                    Spacer(minLength: 8)
                    Text("\(Money.format(schedule.paidSoFarPaise())) of \(Money.format(schedule.totalPaise))")
                        .font(.inter(15, relativeTo: .subheadline)).monospacedDigit()
                }
                .tcCard(padding: 16)

                Button(item.remindersOn ? "Reminders on" : reminderTitle(schedule)) {
                    Task { await toggleReminders(index) }
                }
                .buttonStyle(.tcPrimary)
                .sensoryFeedback(.success, trigger: item.remindersOn)
                .padding(.top, 8)

                if reminderDenied {
                    Text("Notifications are off for TrueCost. Turn them on in Settings to get reminders.")
                        .font(.inter(11, relativeTo: .caption2)).foregroundStyle(.tcAmber)
                }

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
                        Text("The saved scan stays on your Home screen.")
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
        if let end = schedule.endDate {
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

    private func toggleReminders(_ index: Int) async {
        guard model.commitments.indices.contains(index) else { return }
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
        model.commitments[index].remindersOn = true
        await ReminderScheduler.schedule(model.commitments[index])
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
