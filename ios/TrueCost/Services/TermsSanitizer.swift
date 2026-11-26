import Foundation

/// Port of `sanitize` in web/src/ai.js. The model's answer is only trusted where the offer text backs it up:
/// every value needs a quote that appears in the text, and values with no support are cleared so the app asks the user.
enum TermsSanitizer {
    static func sanitize(_ input: OfferTerms, sourceText: String = "") -> OfferTerms {
        var out = input
        out.evidence = input.evidence.filter { !$0.field.isEmpty }
        let hasSource = !sourceText.isEmpty

        // Evidence recovery: the model gave a value but no quote, so look for the wording in the offer text.
        if hasSource {
            for field in TermField.allCases {
                guard let quote = recover(field, in: out, source: sourceText),
                      out.hasValue(field),
                      !out.evidence.contains(where: { $0.field == field.rawValue }) else { continue }
                out.evidence.append(TermEvidence(field: field.rawValue, quote: quote))
            }
        }

        // Deterministic guards: cleared unless their own quote shows the wording.
        if out.autoRenews != true || !Rx.test("automatic|auto-?renew", out.quote(for: .autoRenews)) {
            out.autoRenews = nil
        }
        let introWording = "intro|introductory|first\\s+(month|\\d+)|discount"
        if out.introPrice != nil && !Rx.test(introWording, out.quote(for: .introPrice)) { out.introPrice = nil }
        if out.introMonths != nil && !Rx.test(introWording, out.quote(for: .introMonths)) { out.introMonths = nil }

        // Tax: a rate is kept only if the quote states that exact percentage as extra. A 0 needs "included".
        if let percent = out.taxExcludedPercent {
            let quote = out.quote(for: .taxExcludedPercent)
            let number = Finance.plain(percent)
            let stated = Rx.test("(^|[^0-9.])\(number)\\s*(%|per ?cent)", quote)
            let included = Rx.test("includ|inclusive", quote)
            let excluded = Rx.test("plus|\\+|exclusive|excluding|excl\\.|extra|additional|not included|on top", quote)
            if percent == 0 ? !included : !(stated && excluded) { out.taxExcludedPercent = nil }
        }

        // Currency: the quote must show a currency symbol or code. A bare $ or nothing clears it.
        if out.currency != nil && !Rx.test("₹|rs\\.?\\s?\\d|rupee|inr|us\\$|usd|a\\$|aud|€|£|eur|gbp", out.quote(for: .currency)) {
            out.currency = nil
        }

        // Billing period: the quote must name the period.
        if let period = out.billingPeriod {
            let wording: String
            switch period {
            case .monthly: wording = "month"
            case .yearly: wording = "year|annual"
            case .oneTime: wording = "one[- ]?time|one[- ]off|single payment|lifetime"
            }
            if !Rx.test(wording, out.quote(for: .billingPeriod)) { out.billingPeriod = nil }
        }

        // Commitment length: the quote must name a commitment. "Billed per year" alone does not.
        if out.minimumCommitmentMonths != nil && !Rx.test("commitment|minimum|contract|term|lock", out.quote(for: .minimumCommitmentMonths)) {
            out.minimumCommitmentMonths = nil
        }

        // Zero fee: kept only when the quote says there is no cancellation fee.
        if out.cancellationFee == 0 && !Rx.test("no (early )?(cancellation|termination|exit) fee|no fee", out.quote(for: .cancellationFee)) {
            out.cancellationFee = nil
        }

        if hasSource {
            // Tax included: the text says prices include all taxes and the model left tax null, so set 0.
            if out.taxExcludedPercent == nil,
               let included = Rx.firstMatch("(prices?|fees?|amount)\\s+(are\\s+|is\\s+)?(include|inclusive of)\\s+(all\\s+)?tax(es)?", in: sourceText) {
                out.taxExcludedPercent = 0
                replaceEvidence(&out, .taxExcludedPercent, with: included)
            }

            // Commitment length: "N-month contract/minimum/commitment" wins over the intro period.
            if let groups = Rx.groups("(\\d+)[- ]months?\\s+(contract|minimum|commitment|term)", in: sourceText),
               let months = Int(groups[1]), months != out.minimumCommitmentMonths {
                out.minimumCommitmentMonths = months
                replaceEvidence(&out, .minimumCommitmentMonths, with: groups[0])
            }

            // Currency: only kept if the text shows a currency symbol or code.
            if !Rx.test("₹|rs\\.?\\s?\\d|rupee|us\\$|usd|aud|a\\$|inr|€|£|eur|gbp", sourceText) { out.currency = nil }

            // Intro price: "₹N [/month] for the first M months", with "then ₹P" as the standard price.
            if out.introPrice == nil,
               let groups = Rx.groups("₹\\s*([\\d,]+)\\s*(\\/\\s*month|per month|a month)?\\s*for the first\\s+(\\d+)\\s+months?", in: sourceText),
               let price = Double(groups[1].replacingOccurrences(of: ",", with: "")), let months = Int(groups[3]) {
                out.introPrice = price
                out.introMonths = months
                out.evidence.removeAll { $0.field == TermField.introPrice.rawValue || $0.field == TermField.introMonths.rawValue }
                out.evidence.append(TermEvidence(field: TermField.introPrice.rawValue, quote: groups[0]))
                out.evidence.append(TermEvidence(field: TermField.introMonths.rawValue, quote: groups[0]))
                if let then = Rx.groups("then\\s*₹\\s*([\\d,]+)", in: sourceText),
                   let standard = Double(then[1].replacingOccurrences(of: ",", with: "")) {
                    out.advertisedPrice = standard
                    replaceEvidence(&out, .advertisedPrice, with: then[0])
                }
            }

            // Intro period only: take N from the text. The intro price stays unknown so the user confirms it.
            if out.introMonths == nil, let groups = Rx.groups("for the first\\s+(\\d+)\\s+months?", in: sourceText), let months = Int(groups[1]) {
                out.introMonths = months
                if !out.evidence.contains(where: { $0.field == TermField.introMonths.rawValue }) {
                    out.evidence.append(TermEvidence(field: TermField.introMonths.rawValue, quote: groups[0]))
                }
            }

            // Grounding: a quote only counts if it appears in the offer text.
            let source = Finance.normalise(sourceText)
            out.evidence = out.evidence.filter { item in
                let quote = Finance.normalise(item.quote)
                return !quote.isEmpty && source.contains(quote)
            }
        }

        // A value with no supporting quote is cleared.
        for field in TermField.allCases where out.hasValue(field) {
            if !out.evidence.contains(where: { $0.field == field.rawValue }) { out.clear(field) }
        }
        // No evidence row may contradict a cleared field.
        out.evidence = out.evidence.filter { item in
            TermField(rawValue: item.field).map(out.hasValue) ?? false
        }
        return out
    }

    private static func replaceEvidence(_ terms: inout OfferTerms, _ field: TermField, with quote: String) {
        terms.evidence.removeAll { $0.field == field.rawValue }
        terms.evidence.append(TermEvidence(field: field.rawValue, quote: quote))
    }

    // MARK: Evidence recovery

    private static func amount(_ value: Double) -> String {
        let plain = Finance.plain(value)
        let parts = plain.split(separator: ".", maxSplits: 1).map(String.init)
        var grouped = ""
        for (index, character) in parts[0].reversed().enumerated() {
            if index > 0 && index % 3 == 0 { grouped.append(",") }
            grouped.append(character)
        }
        let withCommas = String(grouped.reversed()) + (parts.count > 1 ? "." + parts[1] : "")
        return "(?<![\\d.])(?:\(plain)|\(withCommas))(?!\\d)"
    }

    private static func recover(_ field: TermField, in terms: OfferTerms, source: String) -> String? {
        switch field {
        case .advertisedPrice:
            guard let v = terms.advertisedPrice else { return nil }
            return Rx.firstMatch("(?:₹|US\\$|\\$|Rs\\.?\\s?|INR\\s?)\\s?\(amount(v))(?:\\s*\\/\\s*(?:month|year|mo)|\\s+(?:per|a)\\s+(?:month|year))?", in: source)
        case .introPrice:
            guard let v = terms.introPrice else { return nil }
            return Rx.firstMatch("(?:₹|Rs\\.?\\s?)\\s?\(amount(v))[^.\\n]{0,40}first\\s+\\d+\\s+months?", in: source)
        case .billingPeriod:
            guard let v = terms.billingPeriod else { return nil }
            let pattern: String
            switch v {
            case .monthly: pattern = "per month|a month|\\/\\s?month|monthly"
            case .yearly: pattern = "per year|a year|\\/\\s?year|yearly|annually"
            case .oneTime: pattern = "one[- ]time"
            }
            return Rx.firstMatch(pattern, in: source)
        case .taxExcludedPercent:
            guard let v = terms.taxExcludedPercent else { return nil }
            if v == 0 { return Rx.firstMatch("[^.\\n]{0,40}inclusive of (?:all )?(?:GST|tax(?:es)?)[^.\\n]{0,10}", in: source) }
            return Rx.firstMatch("[^.\\n]{0,40}(?:plus|excluding|exclusive of|excl\\.|\\+)\\s*\(Finance.plain(v))\\s?(?:%|per ?cent)[^.\\n]{0,15}", in: source)
        case .cancellationFee:
            guard let v = terms.cancellationFee else { return nil }
            if v == 0 { return Rx.firstMatch("no (?:early )?(?:cancellation|termination|exit) fee|no fee", in: source) }
            return Rx.firstMatch("[^.\\n]*(?:cancel|exit|termination)[^.\\n]*?(?:₹|Rs\\.?\\s?)\\s?\(amount(v))", in: source)
        case .minimumCommitmentMonths:
            guard let v = terms.minimumCommitmentMonths else { return nil }
            let n = amount(Double(v))
            return Rx.firstMatch("(?:commitment|minimum|contract|term)[^.\\n]{0,30}?\(n)[- ]months?|\(n)[- ]months?[^.\\n]{0,20}?(?:commitment|minimum|contract|term)", in: source)
        case .currency, .introMonths, .autoRenews:
            return nil
        }
    }
}

/// Small case-insensitive regex helpers using JavaScript-style patterns.
enum Rx {
    static func firstMatch(_ pattern: String, in text: String) -> String? {
        groups(pattern, in: text)?.first
    }

    /// Group 0 is the whole match. Missing optional groups come back as "".
    static func groups(_ pattern: String, in text: String) -> [String]? {
        guard let regex = try? NSRegularExpression(pattern: pattern, options: [.caseInsensitive]) else { return nil }
        let range = NSRange(text.startIndex..., in: text)
        guard let match = regex.firstMatch(in: text, options: [], range: range) else { return nil }
        return (0..<match.numberOfRanges).map { index in
            Range(match.range(at: index), in: text).map { String(text[$0]) } ?? ""
        }
    }

    static func test(_ pattern: String, _ text: String) -> Bool {
        firstMatch(pattern, in: text) != nil
    }
}
