import SwiftUI

/// Asks only about what the offer didn't state clearly. Answers feed the total; nothing is guessed.
struct ConfirmDetailsView: View {
    @Environment(AppModel.self) private var model
    @Environment(\.dismiss) private var dismiss
    let onContinue: () -> Void

    @State private var shown: [ConfirmQuestion] = []
    @State private var taxChoice: TaxChoice = .notStated

    enum TaxChoice: Hashable { case notStated, included, extra }

    var body: some View {
        @Bindable var session = model.session
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                HStack(spacing: 12) {
                    RoundIconButton(systemImage: "chevron.left", label: "Back", size: 44) { dismiss() }
                    ScreenHeader(title: "Check \(shown.count) detail\(shown.count == 1 ? "" : "s")") {
                        SourceBadge(kind: session.source.badge)
                    }
                }

                Text("We found these, but the offer isn't clear. Confirm them so the total stays accurate.")
                    .font(.inter(14, relativeTo: .subheadline)).lineSpacing(4).foregroundStyle(.tcGrey)

                ForEach(shown, id: \.self) { question in
                    card(for: question, session: session)
                }

                HStack {
                    Text("Details found in the offer text").font(.inter(14, relativeTo: .subheadline))
                    Spacer(minLength: 8)
                    StatusLabel(text: "\(session.matchedCount) matched")
                }
                .tcCard(radius: TCMetric.rowRadius, padding: 16)

                Button("See the real cost", action: onContinue)
                    .buttonStyle(.tcPrimary)
                    .padding(.top, 12)

                MetaNote(text: "Unknown details stay unknown. We never guess them.")
            }
            .padding(.horizontal, TCMetric.screenPadding)
            .padding(.vertical, 12)
        }
        .scrollDismissesKeyboard(.interactively)
        .tcScreen()
        .toolbar(.hidden, for: .navigationBar)
        .toolbar(.hidden, for: .tabBar)
        .onAppear {
            if shown.isEmpty { shown = model.session.questions }
            taxChoice = switch model.session.terms.taxExcludedPercent {
            case nil: .notStated
            case 0: .included
            default: .extra
            }
        }
    }

    // MARK: Cards

    @ViewBuilder
    private func card(for question: ConfirmQuestion, session: ScanSession) -> some View {
        @Bindable var session = session
        switch question {
        case .currency:
            FindingCard {
                header("Which currency is the price in?", answered: session.terms.currency != nil)
                Text(Rx.test("₹|\\brs\\.?\\s?\\d|rupee|\\binr\\b", session.text)
                     ? "The offer has a rupee sign, but it couldn't be tied to the price. Please confirm. Totals are only calculated in rupees."
                     : "The offer doesn't show a currency symbol. Totals are only calculated in rupees.")
                    .font(.inter(11, relativeTo: .caption2)).foregroundStyle(.tcGrey)
                OptionSegment(label: "Currency", options: [("₹ Rupees", Currency?.some(.inr)), ("Other", .some(.other)), ("Not stated", nil)],
                              selection: $session.terms.currency)
            }
        case .price:
            FindingCard {
                header("What is the price?", answered: session.terms.advertisedPrice != nil)
                NumberField(prefix: "₹", placeholder: "Amount", value: $session.terms.advertisedPrice)
            }
        case .billing:
            FindingCard {
                header("How often do you pay?", answered: session.terms.billingPeriod != nil)
                OptionSegment(label: "Billing period",
                              options: [("Monthly", BillingPeriod?.some(.monthly)), ("Yearly", .some(.yearly)), ("One-time", .some(.oneTime))],
                              selection: $session.terms.billingPeriod)
            }
        case .commitment:
            FindingCard {
                header("How many months is the minimum commitment?", answered: session.terms.minimumCommitmentMonths != nil)
                Text("Never assumed. Without it the total stays unknown.")
                    .font(.inter(11, relativeTo: .caption2)).foregroundStyle(.tcGrey)
                WholeNumberField(suffix: "months", value: $session.terms.minimumCommitmentMonths)
            }
        case .introPeriod:
            FindingCard {
                header("How many months does the intro price last?", answered: session.terms.introMonths != nil)
                WholeNumberField(suffix: "months", value: $session.terms.introMonths)
            }
        case .tax:
            FindingCard {
                header("Is tax charged on top of the price?", answered: session.terms.taxExcludedPercent != nil)
                OptionSegment(label: "Tax", options: [("Extra", TaxChoice.extra), ("Included", .included), ("Not stated", .notStated)], selection: Binding(
                    get: { taxChoice },
                    set: { choice in
                        taxChoice = choice
                        switch choice {
                        case .notStated, .extra: session.terms.taxExcludedPercent = nil
                        case .included: session.terms.taxExcludedPercent = 0
                        }
                    }
                ))
                if taxChoice == .extra {
                    NumberField(prefix: nil, suffix: "% tax", placeholder: "Rate", value: $session.terms.taxExcludedPercent)
                } else if taxChoice == .notStated {
                    Text("The total will say tax is not stated.")
                        .font(.inter(11, relativeTo: .caption2)).foregroundStyle(.tcGrey)
                }
            }
        case .autoRenew:
            FindingCard {
                header("Does it renew automatically?", answered: session.terms.autoRenews != nil)
                if let sentence = session.renewalSentence {
                    QuoteBlock(before: "…", highlight: sentence)
                } else {
                    Text("The offer doesn't say.").font(.inter(11, relativeTo: .caption2)).foregroundStyle(.tcGrey)
                }
                OptionSegment(label: "Auto renews",
                              options: [("Yes", Bool?.some(true)), ("No", .some(false)), ("Not stated", nil)],
                              selection: $session.terms.autoRenews)
            }
        }
    }

    private func header(_ title: String, answered: Bool) -> some View {
        HStack(alignment: .top) {
            Text(title).font(.inter(16, weight: .medium))
            Spacer(minLength: 8)
            StatusLabel(text: answered ? "Your entry" : "Not found", kind: answered ? .matched : .question)
        }
    }
}

/// A decimal amount field that keeps the value `nil` while it is empty.
private struct NumberField: View {
    var prefix: String?
    var suffix: String?
    let placeholder: String
    @Binding var value: Double?
    @State private var text = ""
    @FocusState private var focused: Bool

    var body: some View {
        HStack(spacing: 8) {
            if let prefix { Text(prefix).foregroundStyle(.tcGrey) }
            TextField(placeholder, text: $text)
                .keyboardType(.decimalPad)
                .focused($focused)
                .onChange(of: text) { _, newValue in
                    let cleaned = newValue.replacingOccurrences(of: ",", with: "")
                    value = cleaned.isEmpty ? nil : Double(cleaned)
                }
            if let suffix { Text(suffix).foregroundStyle(.tcGrey) }
        }
        .font(.inter(16))
        .padding(.horizontal, 16).frame(minHeight: 48)
        .background(Color.tcBlack, in: Capsule())
        .onAppear { if let value { text = Finance.plain(value) } }
    }
}

private struct WholeNumberField: View {
    var suffix: String
    @Binding var value: Int?
    @State private var text = ""

    var body: some View {
        HStack(spacing: 8) {
            TextField("Number", text: $text)
                .keyboardType(.numberPad)
                .onChange(of: text) { _, newValue in
                    value = Int(newValue.filter(\.isNumber))
                }
            Text(suffix).foregroundStyle(.tcGrey)
        }
        .font(.inter(16))
        .padding(.horizontal, 16).frame(minHeight: 48)
        .background(Color.tcBlack, in: Capsule())
        .onAppear { if let value { text = String(value) } }
    }
}
