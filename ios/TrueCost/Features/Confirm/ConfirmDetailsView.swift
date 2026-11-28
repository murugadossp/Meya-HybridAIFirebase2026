import SwiftUI

/// Asks only about what the offer didn't state clearly. Answers feed the total; nothing is guessed.
struct ConfirmDetailsView: View {
    @Environment(AppModel.self) private var model
    @Environment(\.dismiss) private var dismiss
    var isEditing = false
    var reviewAll = false
    let onContinue: (OfferTerms) -> Void

    @State private var draft = ScanSession()
    @State private var loadedDraft = false
    @State private var showMatched = false
    @State private var shown: [ConfirmQuestion] = []
    @State private var taxChoice: TaxChoice = .notStated

    private var showAll: Bool { isEditing || reviewAll }

    enum TaxChoice: Hashable { case notStated, included, extra }

    var body: some View {
        let session = draft
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                HStack(spacing: 12) {
                    RoundIconButton(systemImage: "chevron.left", label: "Back", size: 44) { dismiss() }
                    ScreenHeader(title: isEditing ? "Edit offer details" : (reviewAll ? "Review offer details" : "Check \(shown.count) detail\(shown.count == 1 ? "" : "s")")) {
                        SourceBadge(kind: session.source.badge)
                    }
                }

                Text(isEditing ? "Change any details you know from the offer."
                     : reviewAll ? "Check the extracted values against the original before continuing."
                     : "We found these, but the offer isn’t clear. Confirm them so the total stays accurate.")
                    .font(.inter(14, relativeTo: .subheadline)).lineSpacing(4).foregroundStyle(.tcGrey)

                ForEach(showAll || showMatched ? ConfirmQuestion.allCases : shown, id: \.self) { question in
                    card(for: question, session: session)
                }

                HStack {
                    Text("Details found in the offer text").font(.inter(14, relativeTo: .subheadline))
                    Spacer(minLength: 8)
                    StatusLabel(text: "\(session.matchedCount) matched")
                }
                .tcCard(radius: TCMetric.rowRadius, padding: 16)

                if !showAll && !showMatched {
                    Button("Edit matched details") { showMatched = true }.buttonStyle(.tcGhost)
                }

                Button("See the real cost") { onContinue(draft.terms) }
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
            guard !loadedDraft else { return }
            loadedDraft = true
            draft.load(model.session.record)
            draft.original = model.session.original
            shown = draft.questions
            taxChoice = switch draft.terms.taxExcludedPercent {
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
                OfferNumberField(prefix: "₹", placeholder: "Amount", value: $session.terms.advertisedPrice)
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
                OfferTermMonthsField(suffix: "months", value: $session.terms.minimumCommitmentMonths)
            }
        case .introPrice:
            FindingCard {
                header("What is the introductory price?", answered: session.terms.introPrice != nil)
                OfferNumberField(prefix: "₹", placeholder: "Optional", value: $session.terms.introPrice)
            }
        case .cancellationFee:
            FindingCard {
                header("Is there a cancellation fee?", answered: session.terms.cancellationFee != nil)
                OfferNumberField(prefix: "₹", placeholder: "Not stated", value: $session.terms.cancellationFee)
            }
        case .introPeriod:
            FindingCard {
                header("How many months does the intro price last?", answered: session.terms.introMonths != nil)
                OfferTermMonthsField(suffix: "months", value: $session.terms.introMonths)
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
                    OfferNumberField(prefix: nil, suffix: "% tax", placeholder: "Rate", value: $session.terms.taxExcludedPercent)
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
