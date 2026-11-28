import Foundation

struct SpendingSummary {
    struct Week: Identifiable {
        var interval: DateInterval
        var entries: [Expense]
        var id: Date { interval.start }
        var total: Int { Expense.total(entries) }
    }

    struct Category: Identifiable {
        var category: ExpenseCategory
        var entries: [Expense]
        var id: ExpenseCategory { category }
        var total: Int { Expense.total(entries) }
    }

    var weeks: [Week]
    var entries: [Expense]
    var priorEntries: [Expense]
    var categories: [Category]

    init(entries allEntries: [Expense], now: Date = .now, calendar: Calendar = .current) {
        let today = calendar.startOfDay(for: now)
        let end = calendar.date(byAdding: .day, value: 1, to: today) ?? now
        let boundaries = (0...8).reversed().map { calendar.date(byAdding: .day, value: -7 * $0, to: end) ?? end }
        let intervals = zip(boundaries, boundaries.dropFirst()).map { DateInterval(start: $0, end: $1) }
        let weeks = intervals.map { interval in
            Week(interval: interval, entries: allEntries.filter { $0.date >= interval.start && $0.date < interval.end })
        }
        self.weeks = Array(weeks.suffix(4))
        entries = self.weeks.flatMap(\.entries)
        priorEntries = weeks.prefix(4).flatMap(\.entries)
        categories = Dictionary(grouping: entries, by: \.category).map {
            Category(category: $0.key, entries: $0.value)
        }
        .sorted { $0.total == $1.total ? $0.category.rawValue < $1.category.rawValue : $0.total > $1.total }
    }

    var total: Int { Expense.total(entries) }

    var comparison: String? {
        let prior = Expense.total(priorEntries)
        guard prior > 0 else { return nil }
        let change = Double(total - prior) / Double(prior)
        if abs(change) < 0.0005 { return "Same as the previous 4 weeks" }
        let percent = abs(change).formatted(.percent.precision(.fractionLength(0...1)))
        return "\(percent) \(change < 0 ? "lower" : "higher") than the previous 4 weeks"
    }
}
