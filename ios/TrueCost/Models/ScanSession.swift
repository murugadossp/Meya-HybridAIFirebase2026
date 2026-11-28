import Foundation

enum TermKind: Hashable {
    case lockIn, tax, cancellationFee, autoRenew, other
}

struct Highlight: Hashable {
    let quote: String
    let kind: TermKind
}

/// Something the offer didn't state clearly enough to use. The user fills it in. We never guess.
enum ConfirmQuestion: Hashable, CaseIterable {
    case currency, price, billing, commitment, introPrice, introPeriod, tax, cancellationFee, autoRenew
}

enum EvidenceStatus {
    case sourceMatched, needsConfirmation, enteredByYou
}

struct EvidenceRow: Identifiable {
    let field: TermField
    let kind: TermKind
    let title: String
    let detail: String
    let quote: String
    let status: EvidenceStatus
    var emphasised = false

    var id: String { field.rawValue }
}

struct HiddenCost: Identifiable {
    let kind: TermKind
    let label: String

    var id: TermKind { kind }
}

/// One finished scan, kept in memory for the Recently scanned list.
struct ScanRecord: Identifiable, Codable {
    var id = UUID()
    var name: String
    var text: String
    var terms: OfferTerms
    var source: InferenceSource
    var seconds: Double
    var date = Date()
    /// Sentences aimed at an AI that were ignored. Optional so older saved scans still load.
    var ignoredSentences: [String]?

    var cost: CommitmentCost { Finance.commitmentCost(terms) }

    var advertisedText: String {
        guard let price = terms.advertisedPrice else { return "Price not stated" }
        return "Advertised \(ScanSession.priceText(terms, price))"
    }

    /// Shorter title from the first words of an offer.
    static func title(for text: String) -> String {
        let flat = text.split(whereSeparator: { $0.isWhitespace }).joined(separator: " ")
        guard flat.count > 30 else { return flat.isEmpty ? "Scanned offer" : flat }
        return String(flat.prefix(30)).trimmingCharacters(in: .whitespaces) + "…"
    }
}

/// The scan being read, confirmed and revealed. Everything the screens show is derived from `terms` and `text`.
@Observable
final class ScanSession {
    private(set) var id = UUID()
    private(set) var date = Date()
    var text = ""
    var terms = OfferTerms()
    var original = OfferTerms()
    var source: InferenceSource = .onDevice
    var seconds = 0.0
    var name = ""
    var ignoredSentences: [String] = []

    /// How many months to assume for the "if you cancel early" simulation.
    var cost: CommitmentCost { Finance.commitmentCost(terms) }
    var isEdited: Bool { terms != original }

    func load(_ result: ExtractionResult, text: String) {
        id = UUID()
        date = .now
        self.text = text
        terms = result.terms
        original = result.terms
        source = result.source
        seconds = result.seconds
        ignoredSentences = result.ignoredSentences
        name = ScanRecord.title(for: text)
    }

    func load(_ record: ScanRecord) {
        id = record.id
        date = record.date
        text = record.text
        terms = record.terms
        original = record.terms
        source = record.source
        seconds = record.seconds
        name = record.name
        ignoredSentences = record.ignoredSentences ?? []
    }

    var record: ScanRecord {
        ScanRecord(id: id, name: name, text: text, terms: terms, source: source, seconds: seconds, date: date, ignoredSentences: ignoredSentences.isEmpty ? nil : ignoredSentences)
    }

    // MARK: Confirm

    var questions: [ConfirmQuestion] {
        var result: [ConfirmQuestion] = []
        if terms.currency == nil { result.append(.currency) }
        if terms.advertisedPrice == nil { result.append(.price) }
        if terms.billingPeriod == nil { result.append(.billing) }
        if terms.billingPeriod != .oneTime && terms.minimumCommitmentMonths == nil { result.append(.commitment) }
        if terms.introPrice != nil && terms.introMonths == nil { result.append(.introPeriod) }
        if terms.taxExcludedPercent == nil { result.append(.tax) }
        if terms.autoRenews == nil { result.append(.autoRenew) }
        return result
    }

    /// How many fields the offer text backed up with a quote that checks out.
    var matchedCount: Int {
        TermField.allCases.filter { field in
            terms.hasValue(field) && field != .introMonths && matchedQuote(for: field)
        }.count
    }

    /// The sentence that mentions renewal, shown with the auto-renew question.
    var renewalSentence: String? {
        Rx.firstMatch("[^.\\n]*renew[^.\\n]*\\.?", in: text)?.trimmingCharacters(in: .whitespaces)
    }

    // MARK: Reveal

    var hiddenCosts: [HiddenCost] {
        var items: [HiddenCost] = []
        if let tax = terms.taxExcludedPercent, tax > 0 {
            items.append(HiddenCost(kind: .tax, label: "\(Finance.plain(tax))% tax extra"))
        }
        if let fee = terms.cancellationFee, fee > 0 {
            items.append(HiddenCost(kind: .cancellationFee, label: "\(Money.format(Int((fee * 100).rounded()), trimmed: true)) cancellation fee"))
        }
        if terms.autoRenews == true {
            items.append(HiddenCost(kind: .autoRenew, label: "Renews automatically"))
        }
        return items
    }

    var lockInLabel: String? {
        terms.minimumCommitmentMonths.map { "\($0)-month lock-in" }
    }

    /// Where early cancellation is simulated: halfway through the commitment, at least one month.
    var cancelAfterMonths: Int? {
        guard terms.billingPeriod == .monthly, terms.cancellationFee != nil,
              let months = terms.minimumCommitmentMonths, months >= 2 else { return nil }
        return max(1, months / 2)
    }

    var earlyCancelTotal: Int? {
        guard let after = cancelAfterMonths else { return nil }
        return Finance.earlyCancelCost(terms, afterMonths: after)
    }

    var highlights: [Highlight] {
        let pairs: [(TermField, TermKind)] = [
            (.minimumCommitmentMonths, .lockIn), (.taxExcludedPercent, .tax),
            (.cancellationFee, .cancellationFee), (.autoRenews, .autoRenew),
        ]
        return pairs.compactMap { field, kind in
            let quote = terms.quote(for: field)
            return terms.hasValue(field) && !quote.isEmpty ? Highlight(quote: quote, kind: kind) : nil
        }
    }

    // MARK: Evidence

    private func matchedQuote(for field: TermField) -> Bool {
        let quote = terms.quote(for: field)
        guard !quote.isEmpty else { return false }
        return Finance.matchEvidence(sourceText: text, evidence: [TermEvidence(field: field.rawValue, quote: quote)]).first?.matched ?? false
    }

    func status(for field: TermField) -> EvidenceStatus {
        if original.hasValue(field) == false || originalValue(field) != currentValue(field) { return .enteredByYou }
        return matchedQuote(for: field) ? .sourceMatched : .needsConfirmation
    }

    private func currentValue(_ field: TermField) -> String { Self.valueText(terms, field) }
    private func originalValue(_ field: TermField) -> String { Self.valueText(original, field) }

    private static func valueText(_ terms: OfferTerms, _ field: TermField) -> String {
        switch field {
        case .currency: terms.currency?.rawValue ?? ""
        case .advertisedPrice: terms.advertisedPrice.map { String($0) } ?? ""
        case .billingPeriod: terms.billingPeriod?.rawValue ?? ""
        case .minimumCommitmentMonths: terms.minimumCommitmentMonths.map { String($0) } ?? ""
        case .introPrice: terms.introPrice.map { String($0) } ?? ""
        case .introMonths: terms.introMonths.map { String($0) } ?? ""
        case .taxExcludedPercent: terms.taxExcludedPercent.map { String($0) } ?? ""
        case .cancellationFee: terms.cancellationFee.map { String($0) } ?? ""
        case .autoRenews: terms.autoRenews.map { String($0) } ?? ""
        }
    }

    /// Evidence for every field that has a value, hidden costs first.
    var evidenceRows: [EvidenceRow] {
        let order: [TermField] = [.taxExcludedPercent, .cancellationFee, .minimumCommitmentMonths, .autoRenews,
                                  .advertisedPrice, .introPrice, .billingPeriod, .currency]
        return order.compactMap { field -> EvidenceRow? in
            guard terms.hasValue(field), let text = Self.rowText(field, terms: terms, cost: cost) else { return nil }
            let kind: TermKind = switch field {
            case .taxExcludedPercent: .tax
            case .cancellationFee: .cancellationFee
            case .minimumCommitmentMonths: .lockIn
            case .autoRenews: .autoRenew
            default: .other
            }
            return EvidenceRow(
                field: field, kind: kind, title: text.title, detail: text.detail, quote: terms.quote(for: field),
                status: status(for: field), emphasised: field == .taxExcludedPercent && (terms.taxExcludedPercent ?? 0) > 0
            )
        }
    }

    static func rowText(_ field: TermField, terms: OfferTerms, cost: CommitmentCost) -> (title: String, detail: String)? {
        switch field {
        case .taxExcludedPercent:
            let tax = terms.taxExcludedPercent ?? 0
            if tax == 0 { return ("Tax included", "The offer says the price includes tax.") }
            let detail = cost.total != nil ? "Adds \(Money.format(cost.tax)) over \(cost.months) months." : "Added on top of the price."
            return ("\(Finance.plain(tax))% tax not included", detail)
        case .cancellationFee:
            let fee = terms.cancellationFee ?? 0
            if fee == 0 { return ("No cancellation fee", "The offer says there is no fee.") }
            let months = terms.minimumCommitmentMonths.map { " before \($0) months" } ?? " early"
            return ("\(Money.format(Int((fee * 100).rounded()), trimmed: true)) cancellation fee", "Only if you cancel\(months).")
        case .minimumCommitmentMonths:
            let months = terms.minimumCommitmentMonths ?? 0
            let detail = terms.billingPeriod == .monthly ? "You're committing to \(months) payments." : "A minimum of \(months) months."
            return ("\(months)-month lock-in", detail)
        case .autoRenews:
            return ("Renews automatically", "Cancel before the renewal date to avoid another term.")
        case .advertisedPrice:
            guard let price = terms.advertisedPrice else { return nil }
            return ("Price \(priceText(terms, price))", "The standard price in the offer.")
        case .introPrice:
            guard let price = terms.introPrice else { return nil }
            let months = terms.introMonths.map { " for \($0) months" } ?? ""
            return ("Intro price ₹\(Finance.plain(price))\(months)", "Then the standard price applies.")
        case .billingPeriod:
            guard let period = terms.billingPeriod else { return nil }
            return ("Billed \(period == .oneTime ? "once" : period.rawValue)", "How often you pay.")
        case .currency:
            guard let currency = terms.currency else { return nil }
            return ("Currency \(currency.rawValue)", "The currency shown in the offer.")
        case .introMonths:
            return nil
        }
    }

    static func priceText(_ terms: OfferTerms, _ price: Double) -> String {
        let suffix: String = switch terms.billingPeriod {
        case .monthly: "/month"
        case .yearly: "/year"
        case .oneTime: " one-time"
        case nil: ""
        }
        return "₹\(Finance.plain(price))\(suffix)"
    }
}
