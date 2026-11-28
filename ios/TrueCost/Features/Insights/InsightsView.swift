import Charts
import SwiftUI

struct InsightsView: View {
    @Environment(AppModel.self) private var model
    @State private var showAsk = false

    var body: some View {
        let summary = SpendingSummary(entries: model.expenses)
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                Text("A little more clarity, every week.")
                    .font(.subheadline).foregroundStyle(MeyaDesign.muted)
                SpendingTrendCard(summary: summary)
                if !summary.entries.isEmpty {
                    categories(summary)
                    patterns(summary)
                }
                Button("Ask Meya", systemImage: "sparkle") { showAsk = true }
                    .buttonStyle(.tcPrimary)
            }
            .meyaPage()
        }
        .background(MeyaDesign.background.ignoresSafeArea())
        .navigationTitle("Your insights")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar(.visible, for: .navigationBar)
        .sheet(isPresented: $showAsk) {
            NavigationStack { AskMeyaView() }
        }
    }

    private func categories(_ summary: SpendingSummary) -> some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack {
                Text("Where it went").font(.headline).accessibilityAddTraits(.isHeader)
                Spacer()
                Text(summary.entries.count == 1 ? "1 entry" : "\(summary.entries.count) entries").font(.caption).foregroundStyle(MeyaDesign.muted)
            }
            Chart(Array(summary.categories.enumerated()), id: \.element.id) { index, item in
                SectorMark(angle: .value("Amount", item.total), innerRadius: .ratio(0.73), angularInset: 2)
                    .cornerRadius(3)
                    .foregroundStyle(MeyaDesign.chartColors[index])
            }
            .chartBackground { proxy in
                GeometryReader { geometry in
                    if let frame = proxy.plotFrame {
                        let rect = geometry[frame]
                        VStack(spacing: 2) {
                            Text(Money.format(summary.total, trimmed: true))
                                .font(.headline.monospacedDigit())
                                .lineLimit(1)
                                .minimumScaleFactor(0.55)
                            Text("Total").font(.caption2).foregroundStyle(MeyaDesign.muted)
                        }
                        .frame(maxWidth: rect.width * 0.6)
                        .position(x: rect.midX, y: rect.midY)
                    }
                }
            }
            .frame(height: 150)
            .accessibilityHidden(true)

            ForEach(Array(summary.categories.enumerated()), id: \.element.id) { index, item in
                NavigationLink {
                    ExpenseBreakdownView(title: item.category.rawValue, category: item.category,
                                         interval: summary.weeks.first.map {
                                             DateInterval(start: $0.interval.start, end: summary.weeks.last?.interval.end ?? $0.interval.end)
                                         })
                } label: {
                    breakdownRow(item.category.rawValue, total: item.total, color: MeyaDesign.chartColors[index])
                }
                .buttonStyle(.plain)
            }
            if let leading = summary.categories.first, summary.total > 0 {
                let share = (Double(leading.total) / Double(summary.total)).formatted(.percent.precision(.fractionLength(0...1)))
                Text("\(leading.category.rawValue) accounted for \(share) of recorded spending.")
                    .font(.footnote).foregroundStyle(MeyaDesign.muted)
            }
        }
        .meyaPanel()
    }

    private func patterns(_ summary: SpendingSummary) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            Label("Meya noticed", systemImage: "sparkle")
                .font(.headline).foregroundStyle(.tcLime)
                .accessibilityAddTraits(.isHeader)
            if let week = summary.weeks.max(by: { $0.total < $1.total }) {
                Text("Your highest-spending week started \(week.interval.start.formatted(.dateTime.day().month(.abbreviated))).")
                    .font(.subheadline).foregroundStyle(MeyaDesign.muted)
                NavigationLink {
                    ExpenseBreakdownView(title: "Highest-spending week", interval: week.interval)
                } label: {
                    breakdownRow("See that week’s expenses", total: week.total, color: .tcLime)
                }
                .buttonStyle(.plain)
            }
        }
        .meyaPanel()
    }

    private func breakdownRow(_ title: String, total: Int, color: Color) -> some View {
        HStack(spacing: 8) {
            Circle().fill(color).frame(width: 8, height: 8).accessibilityHidden(true)
            Text(title)
            Spacer(minLength: 8)
            Text(Money.format(total, trimmed: true)).monospacedDigit()
            Image(systemName: "chevron.right").font(.caption2).foregroundStyle(MeyaDesign.muted)
        }
        .font(.subheadline)
        .frame(minHeight: 44)
        .contentShape(.rect)
        .accessibilityElement(children: .combine)
    }
}

private struct ExpenseBreakdownView: View {
    @Environment(AppModel.self) private var model
    var title: String
    var category: ExpenseCategory?
    var interval: DateInterval?

    var body: some View {
        let entries = model.expenses.filter { expense in
            (category == nil || expense.category == category)
                && (interval.map { expense.date >= $0.start && expense.date < $0.end } ?? true)
        }.sorted { $0.date > $1.date }

        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                Text(Money.format(Expense.total(entries), trimmed: true))
                    .font(.display(36, relativeTo: .largeTitle))
                    .monospacedDigit()
                if entries.isEmpty {
                    Text("No recorded expenses in this group.").foregroundStyle(MeyaDesign.muted)
                } else {
                    ExpenseListView(entries: entries)
                }
            }
            .meyaPage()
        }
        .background(MeyaDesign.background.ignoresSafeArea())
        .navigationTitle(title)
        .navigationBarTitleDisplayMode(.inline)
    }
}
