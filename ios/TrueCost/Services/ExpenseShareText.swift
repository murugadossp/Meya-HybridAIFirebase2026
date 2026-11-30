import Foundation

/// The text shared from a saved expense. The note is left out, since it may be private.
enum ExpenseShareText {
    static func message(for expense: Expense) -> String {
        let amount = Money.format(expense.amountPaise, trimmed: true)
        let day = expense.date.formatted(date: .abbreviated, time: .omitted)
        return "Spent \(amount) on \(expense.category.rawValue) on \(day)."
    }
}
