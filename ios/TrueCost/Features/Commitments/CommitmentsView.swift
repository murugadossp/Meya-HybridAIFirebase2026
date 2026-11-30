import SwiftUI

struct CommitmentsView: View {
    @Environment(AppModel.self) private var model
    @State private var category: CommitmentCategory?

    private var entries: [Entry] {
        model.commitments.compactMap { item in
            item.schedule.map { Entry(item: item, schedule: $0) }
        }
        .sorted { $0.nextDate < $1.nextDate }
    }

    private var active: [Entry] { entries.filter { $0.schedule.nextPayment() != nil || $0.upcomingNotice != nil } }
    private var monthlyPaise: Int {
        active.filter { $0.schedule.nextPayment() != nil }.compactMap { $0.schedule.monthlyPaise }.reduce(0, +)
    }
    private var anyTaxUnknown: Bool { active.contains { $0.item.terms.taxExcludedPercent == nil } }
    private var cancelSoon: Int { active.count { $0.urgent } }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(spacing: 14) {
                    ScreenHeader(title: "Subscriptions", subtitle: "Everything you’ve signed up for", titleSize: 30) {
                        NavigationLink {
                            RemindersView()
                        } label: {
                            Image(systemName: "bell")
                                .frame(width: 44, height: 44)
                                .background(Color.tcChar2, in: .circle)
                                .accessibilityLabel("Reminders")
                        }
                        .buttonStyle(.plain)
                    }

                    overview

                    if entries.isEmpty {
                        VStack(alignment: .leading, spacing: 8) {
                            IconCircle(systemImage: "calendar.badge.clock")
                            Text("Nothing tracked yet").font(.headline)
                            Text("Scan an offer and choose “Save as Subscription” on the reveal to track payments and cancellation dates.")
                                .font(.subheadline).foregroundStyle(.tcGrey)
                        }
                        .tcCard()
                    } else {
                        filters
                        let visible = entries.filter { category == nil || $0.item.category == category }
                        let upcoming = visible.filter { $0.schedule.nextPayment() != nil || $0.upcomingNotice != nil }
                        let completed = visible.filter { $0.schedule.nextPayment() == nil && $0.upcomingNotice == nil }
                        if !upcoming.isEmpty { section("Coming up", entries: upcoming) }
                        if !completed.isEmpty { section("Previous subscriptions", entries: completed) }
                        if visible.isEmpty {
                            Text("No subscriptions in this category.").foregroundStyle(.tcGrey)
                                .frame(maxWidth: .infinity, alignment: .leading)
                        }
                    }
                }
                .meyaPage()
            }
            .tcScreen()
            .toolbar(.hidden, for: .navigationBar)
            .navigationDestination(for: UUID.self) { id in CommitmentDetailView(id: id) }
            .task {
                for item in model.commitments where item.remindersOn { await ReminderScheduler.schedule(item) }
            }
        }
    }

    private var overview: some View {
        VStack(alignment: .leading, spacing: 6) {
            if cancelSoon > 0 {
                StatusLabel(text: "\(cancelSoon) cancel-by soon", kind: .question)
            }
            Text("Monthly cost from saved scans").font(.subheadline).foregroundStyle(.tcGrey)
            AmountText(Money.format(monthlyPaise), size: 38)
            if !active.isEmpty {
                Text("\(Money.format(monthlyPaise * 12, trimmed: true)) annualised · \(active.count) active")
                    .font(.subheadline).foregroundStyle(.tcGrey)
                Text(anyTaxUnknown ? "Tax isn’t stated for every plan." : "Includes stated taxes. Yearly prices are spread over 12 months.")
                    .font(.caption).foregroundStyle(.tcGrey)
            }

            Button("Scan an offer", systemImage: "plus") {
                model.selectedTab = .home
                model.pendingScan = true
            }
            .buttonStyle(.tcPrimary)
            .padding(.top, 10)
        }
        .tcCard(radius: 28, padding: 20)
    }

    private var filters: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 7) {
                filter("All", count: entries.count, value: nil)
                ForEach(CommitmentCategory.allCases) { item in
                    let count = entries.count { $0.item.category == item }
                    if count > 0 { filter(item.rawValue, count: count, value: item) }
                }
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    private func filter(_ title: String, count: Int, value: CommitmentCategory?) -> some View {
        Button { category = value } label: {
            Text("\(title) (\(count))")
                .font(.subheadline.weight(.medium))
                .padding(.horizontal, 13)
                .frame(minHeight: 44)
                .foregroundStyle(category == value ? Color.tcBlack : Color.tcWhite)
                .background(category == value ? Color.tcLime : Color.tcChar, in: .capsule)
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(category == value ? .isSelected : [])
    }

    private func section(_ title: String, entries: [Entry]) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            Text(title).font(.headline).accessibilityAddTraits(.isHeader)
            ForEach(entries) { entry in
                NavigationLink(value: entry.item.id) {
                    CommitmentRow(entry: entry)
                }
                .buttonStyle(.plain)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }
}

private struct Entry: Identifiable {
    let item: TrackedCommitment
    let schedule: CommitmentSchedule
    var id: UUID { item.id }
    var upcomingNotice: Date? { schedule.cancelBy.flatMap { DayCount.days(to: $0) >= 0 ? $0 : nil } }
    var urgent: Bool { upcomingNotice.map { DayCount.days(to: $0) <= 30 } ?? false }
    var nextDate: Date {
        min(schedule.nextPayment()?.date ?? .distantFuture, upcomingNotice ?? .distantFuture)
    }
}

private struct CommitmentRow: View {
    let entry: Entry

    var body: some View {
        let next = entry.schedule.nextPayment()
        HStack(spacing: 12) {
            IconCircle(systemImage: entry.item.symbol)
            VStack(alignment: .leading, spacing: 3) {
                Text(entry.item.name).font(.subheadline.weight(.semibold))
                Text(note(next: next))
                    .font(.caption)
                    .foregroundStyle(entry.urgent ? Color.tcAmber : Color.tcGrey)
            }
            Spacer(minLength: 4)
            if let next {
                VStack(alignment: .trailing, spacing: 3) {
                    Text(Money.format(next.paise, trimmed: true)).font(.subheadline.monospacedDigit())
                    Text(DayCount.phrase(to: next.date)).font(.caption).foregroundStyle(.tcGrey)
                }
            }
        }
        .tcSubRow(borderColor: entry.urgent ? Color.tcAmber.opacity(0.5) : Color(hex: 0x262728))
        .accessibilityElement(children: .combine)
    }

    private func note(next: CommitmentSchedule.Payment?) -> String {
        if entry.urgent, let by = entry.upcomingNotice { return "Cancel by \(by.formatted(.dateTime.day().month(.abbreviated)))" }
        guard let next else { return "Payments complete" }
        let day = next.date.formatted(.dateTime.day().month(.abbreviated))
        return entry.schedule.paymentCount > 1 ? "\(day) · payment \(next.number) of \(entry.schedule.paymentCount)" : day
    }
}
