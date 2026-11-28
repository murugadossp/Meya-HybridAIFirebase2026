import SwiftUI

struct AskMeyaView: View {
    @Environment(AppModel.self) private var model
    @Environment(\.dismiss) private var dismiss
    @FocusState private var editing: Bool
    @State var input = ""
    @State private var submittedQuestion: String?
    @State private var playback = ReadAloudPlayback()
    @State private var isDictating = false
    @State private var showTalk = false

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                Text("Ask about expenses you’ve saved on this phone.")
                    .font(.subheadline).foregroundStyle(MeyaDesign.muted)
                VStack(alignment: .leading, spacing: 12) {
                    HStack {
                        TextField("Ask about your spending", text: $input, axis: .vertical)
                            .accessibilityLabel("Your spending question")
                            .lineLimit(2...4)
                            .focused($editing)
                        MeyaSpeechButton(text: $input, onDictationChange: { isDictating = $0 }, onTalkWhenEmpty: model.liveTalkAllowed ? {
                            editing = false
                            showTalk = true
                        } : nil)
                            .disabled(playback.state != .idle)
                    }
                    Button("Ask Meya", systemImage: "arrow.up") { ask(input) }
                        .buttonStyle(.tcPrimary)
                        .disabled(input.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                }
                .meyaPanel()

                if let submittedQuestion {
                    if let answer = SpendingQuestion.answer(submittedQuestion, from: model.expenses) {
                        VStack(alignment: .leading, spacing: 7) {
                            Label(answer.detail, systemImage: "sparkle")
                                .font(.subheadline.weight(.semibold)).foregroundStyle(.tcLime)
                            if answer.entries.isEmpty {
                                Text("There are no saved expenses matching this question.")
                            } else {
                                Text(Money.format(answer.total, trimmed: true))
                                    .font(.display(38, relativeTo: .largeTitle))
                                    .monospacedDigit()
                                Text("From \(answer.entries.count) confirmed \(answer.entries.count == 1 ? "expense" : "expenses")")
                                    .font(.subheadline).foregroundStyle(MeyaDesign.muted)
                            }
                            ReadAloudControls(
                                script: SpeechScriptBuilder.forAskMeya(
                                    totalPaise: answer.total, count: answer.entries.count, language: MeyaVoicePreferences.language),
                                isDictating: isDictating, playback: playback)
                        }
                        .meyaPanel()
                        ExpenseListView(entries: answer.entries)
                    } else {
                        Text("Try asking about a spending total or one category. You can use today, yesterday, this week, last month, or the last four weeks.")
                            .font(.subheadline).foregroundStyle(.tcAmber)
                            .meyaPanel()
                    }
                } else {
                    ForEach(["How much did I spend this week?", "How much did I spend on groceries?", "Transport last month"], id: \.self) { example in
                        Button(example) { ask(example) }
                            .buttonStyle(.bordered)
                            .multilineTextAlignment(.leading)
                    }
                }
            }
            .meyaPage()
        }
        .scrollDismissesKeyboard(.interactively)
        .background(MeyaDesign.background.ignoresSafeArea())
        .navigationTitle("Ask Meya")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .cancellationAction) {
                Button("Done") { dismiss() }
            }
        }
        .sheet(isPresented: $showTalk) {
            // Reveal navigation belongs to the Home stack, so the offer card has no "Open full Reveal" here.
            MeyaLiveTalkSheet()
        }
    }

    private func ask(_ question: String) {
        playback.stop()
        editing = false
        input = question
        submittedQuestion = question
    }
}
