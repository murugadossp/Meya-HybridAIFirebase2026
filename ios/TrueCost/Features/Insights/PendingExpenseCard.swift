import SwiftUI

/// The expense Meya read back. Only this tap logs it.
struct PendingExpenseCard: View {
    var expense: PendingLiveExpense
    var onConfirm: () -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            Label("Pending expense", systemImage: expense.category.symbol)
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(.tcLime)
            Text(Money.format(expense.amountPaise, trimmed: true))
                .font(.display(32, relativeTo: .title))
                .monospacedDigit()
            Text(expense.note.isEmpty ? expense.category.rawValue : "\(expense.category.rawValue) · \(expense.note)")
                .font(.footnote).foregroundStyle(MeyaDesign.muted)
            if expense.saveFailed {
                Text("The expense couldn’t be saved. Try again.")
                    .font(.footnote).foregroundStyle(.tcAmber)
            }
            if expense.isSaved {
                Label("Logged ✓", systemImage: "checkmark.circle.fill")
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(.tcLime)
            } else {
                Button("Confirm & Log Expense", systemImage: "checkmark", action: onConfirm)
                    .buttonStyle(.tcPrimary)
            }
        }
        .meyaPanel()
    }
}
