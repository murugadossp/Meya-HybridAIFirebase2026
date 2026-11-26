import SwiftUI

struct CommitmentsView: View {
    @Environment(AppModel.self) private var model
    @State private var path: [UUID] = []

    private var active: [(item: TrackedCommitment, schedule: CommitmentSchedule)] {
        model.commitments.compactMap { item in
            guard let schedule = item.schedule, !schedule.isFinished else { return nil }
            return (item, schedule)
        }
        .sorted { ($0.schedule.nextPayment()?.date ?? .distantFuture) < ($1.schedule.nextPayment()?.date ?? .distantFuture) }
    }

    private var monthlyPaise: Int { active.compactMap { $0.schedule.monthlyPaise }.reduce(0, +) }
    private var anyTaxUnknown: Bool { active.contains { $0.item.terms.taxExcludedPercent == nil } }
    private var cancelSoon: Int {
        active.filter { entry in
            guard let by = entry.schedule.cancelBy else { return false }
            return (0...30).contains(DayCount.days(to: by))
        }.count
    }

    var body: some View {
        NavigationStack(path: $path) {
            ScrollView {
                VStack(spacing: 12) {
                    ScreenHeader(title: "My commitments", subtitle: "Everything you've signed up for", titleSize: 24) { EmptyView() }

                    HeroCard(trend: cancelSoon > 0 ? "\(cancelSoon) cancel-by soon" : nil, trendIsAmber: true) {
                        VStack(alignment: .leading, spacing: 2) {
                            Text("Real monthly cost").font(.inter(13, relativeTo: .footnote)).foregroundStyle(.tcGrey)
                            AmountText(Money.format(monthlyPaise, wholeRupees: true), size: 40).padding(.top, 2)
                            Text("\(Money.format(monthlyPaise * 12, wholeRupees: true)) / year · \(active.count) active\(anyTaxUnknown ? " · tax not always stated" : " · incl. tax")")
                                .font(.inter(13, relativeTo: .footnote)).foregroundStyle(.tcGrey)
                            Button("+ Scan an offer") {
                                model.pendingScan = true
                                model.selectedTab = .home
                            }
                            .buttonStyle(.tcPrimary)
                            .padding(.top, 16)
                        }
                    }
                    .padding(.top, 6)

                    if active.isEmpty {
                        VStack(alignment: .leading, spacing: 8) {
                            IconCircle(systemImage: "calendar.badge.clock")
                            Text("Nothing tracked yet").font(.display(20, relativeTo: .title3)).tracking(-0.4)
                            Text("After you scan an offer, tap “Track this commitment” on the reveal screen. TrueCost then shows each payment and when to cancel.")
                                .font(.inter(14, relativeTo: .subheadline)).lineSpacing(4).foregroundStyle(.tcGrey)
                        }
                        .tcCard()
                    } else {
                        HStack {
                            Text("Coming up").font(.inter(15, relativeTo: .subheadline))
                            Spacer()
                        }
                        VStack(spacing: 8) {
                            ForEach(active, id: \.item.id) { entry in
                                Button { path.append(entry.item.id) } label: { CommitmentRow(item: entry.item, schedule: entry.schedule) }
                                    .buttonStyle(.plain)
                            }
                        }
                    }
                }
                .padding(.horizontal, TCMetric.screenPadding)
                .padding(.top, 8)
                .padding(.bottom, 24)
            }
            .tcScreen()
            .toolbar(.hidden, for: .navigationBar)
            .navigationDestination(for: UUID.self) { id in CommitmentDetailView(id: id) }
            .task { await refreshReminders() }
        }
    }

    /// Payment dates move on, so reminders are refreshed whenever this tab opens.
    private func refreshReminders() async {
        for item in model.commitments where item.remindersOn { await ReminderScheduler.schedule(item) }
    }
}

private struct CommitmentRow: View {
    let item: TrackedCommitment
    let schedule: CommitmentSchedule

    var body: some View {
        let next = schedule.nextPayment()
        let urgent = schedule.cancelBy.map { (0...30).contains(DayCount.days(to: $0)) } ?? false
        HStack(spacing: 14) {
            IconCircle(systemImage: item.symbol)
            VStack(alignment: .leading, spacing: 2) {
                Text(item.name).font(.inter(15, relativeTo: .subheadline)).lineLimit(1)
                Text(note(next: next, urgent: urgent))
                    .font(.inter(11, relativeTo: .caption2))
                    .foregroundStyle(urgent ? Color.tcAmber : Color.tcGrey)
                    .multilineTextAlignment(.leading)
            }
            Spacer(minLength: 8)
            if let next {
                VStack(alignment: .trailing, spacing: 2) {
                    Text(Money.format(next.paise, trimmed: true)).font(.inter(15, relativeTo: .subheadline)).monospacedDigit()
                    Text(DayCount.phrase(to: next.date)).font(.inter(11, relativeTo: .caption2)).foregroundStyle(.tcGrey)
                }
            }
        }
        .tcSubRow(borderColor: urgent ? Color.tcAmber.opacity(0.5) : Color(hex: 0x262728))
        .accessibilityElement(children: .combine)
    }

    private func note(next: CommitmentSchedule.Payment?, urgent: Bool) -> String {
        if urgent, let by = schedule.cancelBy { return "Cancel by \(by.formatted(.dateTime.day().month(.abbreviated))) to avoid renewal" }
        guard let next else { return "Finished" }
        let day = next.date.formatted(.dateTime.day().month(.abbreviated))
        return schedule.paymentCount > 1 ? "\(day) · payment \(next.number) of \(schedule.paymentCount)" : day
    }
}
