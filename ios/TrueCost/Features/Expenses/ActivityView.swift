import SwiftUI

struct ActivityView: View {
    @Environment(AppModel.self) private var model
    @State private var showExpense = false
    @State private var period: Period = .all

    private enum Period: String, CaseIterable, Identifiable {
        case all = "All expenses"
        case week = "This week"
        case month = "This month"

        var id: Self { self }
        var component: Calendar.Component? {
            switch self {
            case .all: nil
            case .week: .weekOfYear
            case .month: .month
            }
        }
    }

    private var visibleEntries: [Expense] {
        let dates = period.component.flatMap { Calendar.current.dateInterval(of: $0, for: .now) }
        return model.expenses.filter { item in
            guard let dates else { return true }
            return item.date >= dates.start && item.date < dates.end
        }.sorted { $0.date > $1.date }
    }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    ScreenHeader(title: "Activity", subtitle: "Your recent spending", titleSize: 34) {
                        RoundIconButton(systemImage: "plus", label: "Add expense", size: 44) { showExpense = true }
                    }
                    summary
                    if visibleEntries.isEmpty {
                        VStack(alignment: .leading, spacing: 8) {
                            Text(model.expenses.isEmpty ? "Your expenses will appear here" : "No expenses in this period")
                                .font(.headline)
                            if model.expenses.isEmpty {
                                Text("Add your first expense to start seeing where your money goes.")
                                    .font(.subheadline).foregroundStyle(MeyaDesign.muted)
                                Button("Add an expense") { showExpense = true }
                                    .buttonStyle(.tcPrimary)
                                    .padding(.top, 4)
                            }
                        }
                        .meyaPanel()
                    } else {
                        ExpenseListView(entries: visibleEntries)
                    }
                }
                .meyaPage()
            }
            .background(MeyaDesign.background.ignoresSafeArea())
            .toolbar(.hidden, for: .navigationBar)
            .sheet(isPresented: $showExpense) {
                NavigationStack { ExpenseEditorView() }
            }
        }
    }

    private var summary: some View {
        VStack(alignment: .leading, spacing: 8) {
            Picker("Period", selection: $period) {
                ForEach(Period.allCases) { Text($0.rawValue).tag($0) }
            }
            .pickerStyle(.menu)
            .padding(.leading, -8)

            Text(Money.format(Expense.total(visibleEntries), trimmed: true))
                .font(.display(38, relativeTo: .largeTitle))
                .monospacedDigit()
                .minimumScaleFactor(0.65)
            Text(visibleEntries.count == 1 ? "1 confirmed expense" : "\(visibleEntries.count) confirmed expenses")
                .font(.subheadline)
                .foregroundStyle(MeyaDesign.muted)
            NavigationLink {
                InsightsView()
            } label: {
                Label("View insights", systemImage: "chart.bar.xaxis")
                    .font(.subheadline.weight(.semibold))
                    .frame(minHeight: 44)
            }
        }
        .meyaPanel(fill: MeyaDesign.raised)
    }
}
