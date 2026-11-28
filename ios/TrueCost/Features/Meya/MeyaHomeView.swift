import SwiftUI

struct MeyaHomeView: View {
    @Environment(AppModel.self) private var model
    @Environment(\.dynamicTypeSize) private var dynamicType
    @Binding var path: [ScanRoute]
    @State private var showExpense = false
    @State private var showReminders = false
    @State private var showAsk = false
    @State private var showTalk = false

    private var greeting: String {
        switch Calendar.current.component(.hour, from: .now) {
        case 0..<12: "Good morning."
        case 12..<17: "Good afternoon."
        default: "Good evening."
        }
    }

    var body: some View {
        let summary = SpendingSummary(entries: model.expenses)
        ScrollView {
            VStack(alignment: .leading, spacing: 17) {
                HStack {
                    MeyaWordmark()
                    Spacer()
                    RoundIconButton(systemImage: "bell", label: "Reminders", size: 44) {
                        showReminders = true
                    }
                }

                VStack(alignment: .leading, spacing: 3) {
                    Text(greeting)
                        .font(.display(39, relativeTo: .largeTitle))
                        .tracking(-1.5)
                        .accessibilityAddTraits(.isHeader)
                    Text("Let’s make sense of your money.")
                        .font(.subheadline)
                        .foregroundStyle(MeyaDesign.muted)
                }

                NavigationLink(value: ScanRoute.insights) {
                    SpendingTrendCard(summary: summary, compact: true)
                }
                .buttonStyle(.plain)
                .accessibilityHint("Opens your spending insights")

                LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 10),
                                         count: dynamicType.isAccessibilitySize ? 1 : 2), spacing: 10) {
                    Button { path.append(.trueCost) } label: {
                        tile("TrueCost", subtitle: "Check before paying", symbol: "viewfinder", featured: true)
                    }
                    Button { showExpense = true } label: {
                        tile("Add expense", subtitle: "Type or speak", symbol: "plus.circle")
                    }
                    Button { model.selectedTab = .commitments } label: {
                        tile("Subscriptions", subtitle: "Recurring payments", symbol: "repeat")
                    }
                    Button { path.append(.insights) } label: {
                        tile("Insights", subtitle: "Spot a pattern", symbol: "chart.bar.xaxis")
                    }
                }
                .buttonStyle(.plain)

                VStack(alignment: .leading, spacing: 10) {
                    Label("Ask Meya", systemImage: "sparkle")
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(.tcLime)
                    Button {
                        showAsk = true
                    } label: {
                        HStack(spacing: 10) {
                            Text("How much did I spend on groceries?")
                                .multilineTextAlignment(.leading)
                                .font(.subheadline)
                                .foregroundStyle(MeyaDesign.muted)
                            Spacer(minLength: 0)
                            Image(systemName: "arrow.up.right")
                                .foregroundStyle(.tcLime)
                                .accessibilityHidden(true)
                        }
                        .frame(maxWidth: .infinity, minHeight: 44, alignment: .leading)
                        .contentShape(.rect)
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("Ask Meya about your spending")
                    if model.liveTalkAllowed {
                        Button {
                            showTalk = true
                        } label: {
                            Label("Talk live", systemImage: "waveform")
                                .font(.subheadline.weight(.semibold))
                                .frame(maxWidth: .infinity, minHeight: 44)
                        }
                        .buttonStyle(.bordered)
                        .accessibilityHint("Speak to Meya and hear the answer")
                    }
                }
                .meyaPanel(padding: 14)
            }
            .meyaPage()
        }
        .background(MeyaDesign.background.ignoresSafeArea())
        .toolbar(.hidden, for: .navigationBar)
        .sheet(isPresented: $showExpense) {
            NavigationStack {
                ExpenseEditorView { model.selectedTab = .activity }
            }
        }
        .sheet(isPresented: $showReminders) {
            NavigationStack { RemindersView(showsClose: true) }
        }
        .sheet(isPresented: $showAsk) {
            NavigationStack { AskMeyaView() }
        }
        .sheet(isPresented: $showTalk) {
            MeyaLiveTalkSheet { record in
                model.session.load(record)
                showTalk = false
                path.append(.reveal)
            }
        }
    }

    private func tile(_ title: String, subtitle: String, symbol: String, featured: Bool = false) -> some View {
        VStack(alignment: .leading, spacing: 5) {
            Image(systemName: symbol)
                .font(.system(size: 20, weight: .semibold))
                .padding(.bottom, 3)
                .accessibilityHidden(true)
            Text(title).font(.headline)
            Text(subtitle).font(.caption.weight(.medium))
        }
        .foregroundStyle(featured ? Color.tcBlack : Color.tcWhite)
        .padding(14)
        .frame(maxWidth: .infinity, minHeight: 102, alignment: .leading)
        .background(featured ? Color.tcLime : MeyaDesign.panel, in: .rect(cornerRadius: 19))
        .overlay {
            if !featured {
                RoundedRectangle(cornerRadius: 19).strokeBorder(MeyaDesign.line).allowsHitTesting(false)
            }
        }
        .accessibilityElement(children: .combine)
    }
}
