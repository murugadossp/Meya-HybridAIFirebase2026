import SwiftUI

struct ExpenseListView: View {
    @Environment(AppModel.self) private var model
    @State private var editing: Expense?
    @State private var deleteTarget: Expense?
    @State private var showError = false
    var entries: [Expense]

    private var days: [Date] {
        Set(entries.map { Calendar.current.startOfDay(for: $0.date) }).sorted(by: >)
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 16) {
            ForEach(days, id: \.self) { day in
                VStack(alignment: .leading, spacing: 8) {
                    Text(dayLabel(day))
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(MeyaDesign.muted)
                        .accessibilityAddTraits(.isHeader)
                    ForEach(entries.filter { Calendar.current.isDate($0.date, inSameDayAs: day) }) { item in
                        Button { editing = item } label: {
                            HStack(spacing: 12) {
                                IconCircle(systemImage: item.category.symbol, size: 36, fill: MeyaDesign.raised, tint: .tcLime)
                                VStack(alignment: .leading, spacing: 3) {
                                    Text(item.note.isEmpty ? item.category.rawValue : item.note)
                                        .font(.subheadline.weight(.semibold))
                                    if !item.note.isEmpty {
                                        Text(item.category.rawValue).font(.caption).foregroundStyle(MeyaDesign.muted)
                                    }
                                }
                                Spacer(minLength: 8)
                                Text(Money.format(item.amountPaise, trimmed: true))
                                    .font(.subheadline.monospacedDigit().weight(.semibold))
                            }
                            .meyaPanel(padding: 12)
                            .accessibilityElement(children: .combine)
                        }
                        .buttonStyle(.plain)
                        .accessibilityHint("Edit expense")
                        .contextMenu {
                            Button("Edit", systemImage: "pencil") { editing = item }
                            Button("Delete", systemImage: "trash", role: .destructive) { deleteTarget = item }
                        }
                        .accessibilityAction(named: Text("Delete expense")) { deleteTarget = item }
                    }
                }
            }
        }
        .sheet(item: $editing) { expense in
            NavigationStack { ExpenseEditorView(expense: expense) }
        }
        .confirmationDialog("Delete this expense?", isPresented: Binding(
            get: { deleteTarget != nil }, set: { if !$0 { deleteTarget = nil } }
        ), titleVisibility: .visible, presenting: deleteTarget) { item in
            Button("Delete expense", role: .destructive) {
                do { try model.deleteExpense(id: item.id) } catch { showError = true }
            }
        }
        .alert("Couldn’t delete expense", isPresented: $showError) {
            Button("OK", role: .cancel) {}
        } message: {
            Text("The expense is still saved. Try again.")
        }
    }

    private func dayLabel(_ date: Date) -> String {
        let calendar = Calendar.current
        if calendar.isDateInToday(date) { return "Today" }
        if calendar.isDateInYesterday(date) { return "Yesterday" }
        return date.formatted(.dateTime.day().month(.abbreviated).year())
    }
}
