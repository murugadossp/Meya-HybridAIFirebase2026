import Foundation

struct CommitmentCost: Equatable {
    var total: Int?
    var base = 0
    var tax = 0
    var months = 0
    var years = 0
    var introMonths = 0
    var taxUnknown = false
    var conditionalFee: Int?
    /// What is missing when `total` is nil. Unknown inputs stay unknown.
    var missing: [String] = []
}

/// Port of web/src/finance.js. Money is integer paise so totals never pick up rounding errors.
enum Finance {
    private static let maxSafe: Double = 9_007_199_254_740_991

    private static func paise(_ rupees: Double) -> Double { (rupees * 100).rounded() }

    static func commitmentCost(_ t: OfferTerms) -> CommitmentCost {
        var missing: [String] = []
        if t.advertisedPrice == nil { missing.append("price") }
        let amounts = [t.advertisedPrice, t.introPrice, t.cancellationFee]
        if amounts.contains(where: { $0 != nil && (!$0!.isFinite || $0! < 0) }) { missing.append("valid amounts") }
        if let tax = t.taxExcludedPercent, !tax.isFinite || tax < 0 { missing.append("valid tax rate") }
        if t.billingPeriod == nil { missing.append("billing period") }
        // Totals are shown in rupees only. Other currencies need conversion, so they stay unknown.
        if let currency = t.currency {
            if currency != .inr { missing.append("rupee total (offer is in \(currency.rawValue))") }
        } else {
            missing.append("currency")
        }
        if !missing.isEmpty { return CommitmentCost(total: nil, missing: missing) }

        let period = t.billingPeriod!
        let price = t.advertisedPrice!

        // Never assume a commitment length.
        let months = t.minimumCommitmentMonths ?? 0
        if period != .oneTime && months < 1 { return CommitmentCost(total: nil, missing: ["commitment length"]) }
        // Whole months only, and an intro price needs a stated intro period.
        if t.introPrice != nil && (t.introMonths == nil || t.introMonths! < 0) {
            return CommitmentCost(total: nil, missing: ["intro period"])
        }

        var base: Double
        var years = 0
        var introMonths = 0
        switch period {
        case .oneTime:
            base = paise(price)
        case .yearly:
            years = max(1, Int((Double(months) / 12).rounded(.up)))
            base = paise(price) * Double(years)
        case .monthly:
            if let intro = t.introPrice, let introLength = t.introMonths {
                introMonths = max(0, min(introLength, months))
                base = paise(intro) * Double(introMonths) + paise(price) * Double(months - introMonths)
            } else {
                base = paise(price) * Double(months)
            }
        }

        let taxPercent = t.taxExcludedPercent ?? 0
        let tax = (base * taxPercent / 100).rounded()
        let fee = t.cancellationFee.map(paise)
        // Huge inputs can leave the safe range; report unknown rather than a wrong total.
        guard [base, tax, base + tax, fee ?? 0].allSatisfy({ $0.isFinite && abs($0) <= maxSafe }) else {
            return CommitmentCost(total: nil, missing: ["amount too large"])
        }
        return CommitmentCost(
            total: Int(base + tax), base: Int(base), tax: Int(tax), months: months, years: years,
            introMonths: introMonths, taxUnknown: t.taxExcludedPercent == nil,
            conditionalFee: fee.map { Int($0) }, missing: []
        )
    }


    /// Illustrative total if the user cancels after `afterMonths` months of a monthly plan:
    /// the payments made, plus tax on them, plus the cancellation fee. The fee is not taxed.
    static func earlyCancelCost(_ t: OfferTerms, afterMonths: Int) -> Int? {
        guard t.billingPeriod == .monthly, t.currency == .inr, let price = t.advertisedPrice, let fee = t.cancellationFee,
              afterMonths >= 1, price >= 0, fee >= 0 else { return nil }
        let introMonths = t.introPrice != nil ? max(0, min(t.introMonths ?? 0, afterMonths)) : 0
        let introPaise = (t.introPrice.map(paise) ?? 0) * Double(introMonths)
        let base = introPaise + paise(price) * Double(afterMonths - introMonths)
        let tax = (base * (t.taxExcludedPercent ?? 0) / 100).rounded()
        let total = base + tax + paise(fee)
        return total.isFinite && total <= maxSafe ? Int(total) : nil
    }

    /// The sentence under the early-cancellation total, spelling out exactly what was added up.
    static func earlyCancelText(_ t: OfferTerms, afterMonths months: Int) -> String {
        let price = "₹\(plain(t.advertisedPrice ?? 0))"
        let introMonths = t.introPrice != nil ? max(0, min(t.introMonths ?? 0, months)) : 0
        var sum: String
        if introMonths > 0, let intro = t.introPrice {
            sum = "\(introMonths) × ₹\(plain(intro)) intro"
            if months > introMonths { sum += " + \(months - introMonths) × \(price)" }
        } else {
            sum = "\(months) × \(price)"
        }
        switch t.taxExcludedPercent {
        case nil: sum += " (tax not stated)"
        case let tax? where tax > 0: sum += " + \(plain(tax))% tax"
        default: break
        }
        let hasFee = (t.cancellationFee ?? 0) > 0
        if hasFee { sum += " + the cancellation fee" }
        var text = "Illustrative: \(sum)."
        if !hasFee { text += " The offer says there is no cancellation fee." }
        text += hasFee ? " Assumes no remaining payments are owed and no tax on the fee." : " Assumes no remaining payments are owed."
        return text
    }

    /// "₹14,145.84"
    static func formatINR(_ paise: Int) -> String { Money.format(paise) }

    /// One line showing how the total was built, matching the billing period.
    static func breakdownText(_ t: OfferTerms, _ c: CommitmentCost) -> String {
        guard c.total != nil, let priceValue = t.advertisedPrice else { return "" }
        let price = "₹\(plain(priceValue))"
        let equation: String
        switch t.billingPeriod {
        case .oneTime:
            equation = "\(price) one-time = \(formatINR(c.base))"
        case .yearly:
            equation = "\(c.years) × \(price) per year = \(formatINR(c.base))"
        default:
            if c.introMonths > 0, let intro = t.introPrice {
                equation = "\(c.introMonths) × ₹\(plain(intro)) intro + \(c.months - c.introMonths) × \(price) = \(formatINR(c.base))"
            } else {
                equation = "\(c.months) × \(price) = \(formatINR(c.base))"
            }
        }
        if c.taxUnknown { return equation }
        return "\(equation) + \(plain(t.taxExcludedPercent ?? 0))% tax (\(formatINR(c.tax)))"
    }

    /// 999.0 prints as "999", 99.5 as "99.5" (same as JavaScript).
    static func plain(_ value: Double) -> String {
        value == value.rounded() && abs(value) < 1e15 ? String(Int(value)) : String(value)
    }

    /// Evidence check: a quote is matched only if it appears in the source text (ignoring case and spacing).
    static func matchEvidence(sourceText: String, evidence: [TermEvidence]) -> [(evidence: TermEvidence, matched: Bool)] {
        let source = normalise(sourceText)
        return evidence.map { item in
            let quote = normalise(item.quote)
            return (item, !quote.isEmpty && source.contains(quote))
        }
    }

    static func normalise(_ text: String) -> String {
        text.lowercased()
            .split(whereSeparator: { $0.isWhitespace })
            .joined(separator: " ")
    }
}
