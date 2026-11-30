import SwiftUI

struct ExpenseEditorView: View {
    @Environment(AppModel.self) private var model
    @Environment(\.dismiss) private var dismiss
    @FocusState private var focus: Field?
    @State private var input = ""
    @State private var amount = ""
    @State private var category: ExpenseCategory = .other
    @State private var date = Date.now
    @State private var note = ""
    @State private var showFields = false
    @State private var suggested = false
    @State private var isReading = false
    @State private var failure: String?
    /// The expense just saved, shown with a share action before the screen closes.
    @State private var saved: Expense?

    var expense: Expense?
    var onSave: () -> Void = {}
    private enum Field { case input, amount }
    private var isEditing: Bool { expense != nil }
    private var paise: Int? { ExpenseReader.paise(from: amount.replacingOccurrences(of: ",", with: ".")) }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                if let saved {
                    savedPanel(saved)
                } else {
                    Text(isEditing ? "Edit your saved expense." : "Type or speak naturally. Review the details before saving.")
                        .font(.subheadline)
                        .foregroundStyle(MeyaDesign.muted)
                    if !isEditing { capture }
                    if showFields || isEditing { details }
                }
            }
            .meyaPage()
        }
        .scrollDismissesKeyboard(.interactively)
        .background(MeyaDesign.background.ignoresSafeArea())
        .navigationTitle(isEditing ? "Edit expense" : "Add an expense")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .cancellationAction) {
                Button("Cancel") { dismiss() }
            }
        }
        .onAppear {
            guard let expense else { return }
            amount = Self.rupees(expense.amountPaise)
            category = expense.category
            date = expense.date
            note = expense.note
        }
        .alert("Couldn’t save expense", isPresented: Binding(get: { failure != nil }, set: { if !$0 { failure = nil } })) {
            Button("OK", role: .cancel) {}
        } message: {
            Text(failure ?? "")
        }
    }

    private var capture: some View {
        VStack(alignment: .leading, spacing: 12) {
            Label("You said", systemImage: "sparkle")
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(.tcLime)
            HStack(alignment: .center, spacing: 10) {
                TextField("Spent ₹350 on vegetables today", text: $input, axis: .vertical)
                    .accessibilityLabel("Describe your expense")
                    .lineLimit(2...4)
                    .focused($focus, equals: .input)
                MeyaSpeechButton(text: $input)
            }
            HStack {
                Button {
                    focus = nil
                    Task { await read() }
                } label: {
                    if isReading { ProgressView() } else { Text("Review details") }
                }
                .buttonStyle(.borderedProminent)
                .foregroundStyle(.tcBlack)
                .disabled(isReading || input.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)

                Spacer()
                if !showFields {
                    Button("Enter manually") {
                        focus = .amount
                        showFields = true
                    }
                    .disabled(isReading)
                }
            }
        }
        .meyaPanel()
        .disabled(isReading)
    }

    private var details: some View {
        VStack(alignment: .leading, spacing: 14) {
            if !isEditing {
                Text(suggested ? "Meya found" : "Expense details")
                    .font(.headline)
                    .accessibilityAddTraits(.isHeader)
            }

            VStack(alignment: .leading, spacing: 6) {
                Text("Amount in rupees").font(.subheadline).foregroundStyle(MeyaDesign.muted)
                HStack {
                    Text("₹")
                    TextField("0.00", text: $amount)
                        .keyboardType(.decimalPad)
                        .focused($focus, equals: .amount)
                        .accessibilityLabel("Amount in rupees")
                }
                .font(.system(.title3, design: .monospaced).weight(.semibold))
            }

            Divider()
            Picker(suggested ? "Category · suggested" : "Category", selection: $category) {
                ForEach(ExpenseCategory.allCases) { item in Label(item.rawValue, systemImage: item.symbol).tag(item) }
            }
            .pickerStyle(.menu)
            DatePicker("Date", selection: $date, in: ...Date.now, displayedComponents: .date)

            Divider()
            TextField("Note (optional)", text: $note, axis: .vertical)
                .lineLimit(1...3)
                .accessibilityLabel("Expense note")

            if paise == nil && !amount.isEmpty {
                Text("Enter a positive rupee amount with up to two decimal places.")
                    .font(.footnote)
                    .foregroundStyle(.tcAmber)
            }

            Button(isEditing ? "Save changes" : "Confirm expense", action: save)
                .buttonStyle(.tcPrimary)
                .disabled(paise == nil || isReading)
        }
        .meyaPanel()
    }

    private func read() async {
        isReading = true
        defer { isReading = false }
        let draft = await ExpenseReader.read(input)
        guard !Task.isCancelled else { return }
        amount = draft.amountPaise.map(Self.rupees) ?? ""
        category = draft.category
        date = draft.date
        note = draft.note
        suggested = true
        showFields = true
        if amount.isEmpty { focus = .amount }
    }

    private func save() {
        guard let paise else { return }
        let item = Expense(id: expense?.id ?? UUID(), amountPaise: paise, category: category,
                           date: Calendar.current.startOfDay(for: date),
                           note: String(note.trimmingCharacters(in: .whitespacesAndNewlines).prefix(500)))
        do {
            try model.saveExpense(item)
            if isEditing {
                dismiss()
                onSave()
            } else {
                // A new expense stays on screen so the user can share it before closing.
                saved = item
            }
        } catch {
            failure = "Your changes are still here. Try saving again."
        }
    }

    private func savedPanel(_ item: Expense) -> some View {
        let message = ExpenseShareText.message(for: item)
        return VStack(alignment: .leading, spacing: 14) {
            Label("Expense saved", systemImage: "checkmark.circle.fill")
                .font(.headline)
                .foregroundStyle(.tcLime)
            Text(message)
                .font(.subheadline)
            ShareLink(item: message) {
                Label("Share expense", systemImage: "square.and.arrow.up")
                    .frame(maxWidth: .infinity, minHeight: 44)
            }
            .buttonStyle(.bordered)
            .accessibilityHint("Opens the share sheet, where you can pick WhatsApp or another app")
            Button("Done") {
                dismiss()
                onSave()
            }
            .buttonStyle(.tcPrimary)
        }
        .meyaPanel()
    }

    private static func rupees(_ paise: Int) -> String {
        NSDecimalNumber(decimal: Decimal(paise) / 100).stringValue
    }
}
