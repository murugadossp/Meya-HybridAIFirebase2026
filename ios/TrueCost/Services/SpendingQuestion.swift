import Foundation

enum SpendingQuestion {
    struct Answer {
        var detail: String
        var entries: [Expense]
        var total: Int { Expense.total(entries) }

        var spokenSummary: String {
            let context = detail.replacingOccurrences(of: " · ", with: ", ")
            guard !entries.isEmpty else { return "\(context). There are no saved expenses matching this question." }

            let (rupees, paise) = total.quotientAndRemainder(dividingBy: 100)
            let wholeAmount = rupees.formatted(.number.locale(Locale(identifier: "en_IN")))
            let rupeeAmount = "\(wholeAmount) \(rupees == 1 ? "rupee" : "rupees")"
            let paiseAmount = "\(paise) \(paise == 1 ? "paisa" : "paise")"
            let amount = paise == 0 ? rupeeAmount : rupees == 0 ? paiseAmount : "\(rupeeAmount) and \(paiseAmount)"
            let confirmed = entries.count == 1 ? "1 confirmed expense" : "\(entries.count) confirmed expenses"
            return "\(context). Your recorded spending was \(amount), from \(confirmed)."
        }
    }

    static func answer(_ input: String, from entries: [Expense], now: Date = .now, calendar: Calendar = .current) -> Answer? {
        let text = input.lowercased().split { !$0.isLetter && !$0.isNumber }.joined(separator: " ")
        let categories = ExpenseCategory.matches(in: text)
        guard categories.count <= 1,
              !text.contains(" and "), !text.contains(" or "), !text.contains(" versus "),
              !text.contains(" except "), !text.contains(" without "), !text.contains(" compare "),
              !text.contains("subscription"), !text.contains("income"), !text.contains("budget"),
              !text.contains("average"), !text.contains("highest"), !text.contains("lowest"),
              text.range(of: #"\b(?:should|will|next|forecast|recommend|afford)\b"#, options: .regularExpression) == nil,
              text.contains("how much") || text.contains("spend") || text.contains("spent") || text.contains("total") || text.contains("expenses") || !categories.isEmpty else {
            return nil
        }
        if categories.isEmpty && (text.contains(" on ") || text.contains(" at ") || text.contains(" for ")) {
            return nil
        }

        let today = calendar.startOfDay(for: now)
        guard let tomorrow = calendar.date(byAdding: .day, value: 1, to: today) else { return nil }
        let interval: DateInterval
        let label: String
        if text.contains("last four weeks") || text.contains("last 4 weeks") || text.contains("last 28 days") {
            guard let start = calendar.date(byAdding: .day, value: -28, to: tomorrow) else { return nil }
            interval = DateInterval(start: start, end: tomorrow)
            label = "Last four weeks"
        } else if text.contains("last week") || text.contains("last month") || text.contains("this week") || text.contains("this month") {
            let component: Calendar.Component = text.contains("week") ? .weekOfYear : .month
            let previous = text.contains("last")
            guard let anchor = calendar.date(byAdding: component, value: previous ? -1 : 0, to: today),
                  let dates = calendar.dateInterval(of: component, for: anchor) else { return nil }
            interval = DateInterval(start: dates.start, end: min(dates.end, tomorrow))
            label = (previous ? "Last " : "This ") + (component == .weekOfYear ? "week" : "month")
        } else if text.contains("today") || text.contains("yesterday") {
            let previous = text.contains("yesterday")
            guard let start = calendar.date(byAdding: .day, value: previous ? -1 : 0, to: today) else { return nil }
            interval = DateInterval(start: start, end: previous ? today : tomorrow)
            label = previous ? "Yesterday" : "Today"
        } else {
            guard text.range(of: #"\b(?:last|ago|since|before|after|between|year|years|quarter|week|weeks|month|months|day|days|monday|tuesday|wednesday|thursday|friday|saturday|sunday|january|february|march|april|may|june|july|august|september|october|november|december)\b|\d"#,
                             options: .regularExpression) == nil else { return nil }
            interval = DateInterval(start: .distantPast, end: tomorrow)
            label = "All recorded spending"
        }

        let category = categories.first
        let matching = entries.filter {
            $0.date >= interval.start && $0.date < interval.end && (category == nil || $0.category == category)
        }
        let detail = category.map { "\($0.rawValue) · \(label)" } ?? label
        return Answer(detail: detail, entries: matching.sorted { $0.date > $1.date })
    }
}
