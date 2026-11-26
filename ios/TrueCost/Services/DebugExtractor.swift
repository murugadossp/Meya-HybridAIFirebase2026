#if DEBUG
import Foundation

/// Debug builds only. Stands in for the model on simulators that have no Apple Intelligence.
/// It finds the common wordings with simple patterns, and its answers still go through the same checks as the model's.
struct DebugExtractor: OfferExtracting {
    func extract(text: String) async throws -> ExtractionResult {
        try await Task.sleep(for: .milliseconds(600))
        return ExtractionResult(terms: TermsSanitizer.sanitize(Self.guess(text), sourceText: text), source: .onDevice, seconds: 0.6)
    }

    static func guess(_ text: String) -> OfferTerms {
        var terms = OfferTerms()
        func add(_ field: TermField, _ quote: String?) {
            if let quote { terms.evidence.append(TermEvidence(field: field.rawValue, quote: quote)) }
        }
        if let g = Rx.groups("₹\\s?([\\d,]+)\\s*(?:/|per|a)\\s*(month|year)", in: text), let price = Double(g[1].replacingOccurrences(of: ",", with: "")) {
            terms.currency = .inr
            terms.advertisedPrice = price
            terms.billingPeriod = g[2].lowercased() == "year" ? .yearly : .monthly
            add(.currency, g[0]); add(.advertisedPrice, g[0]); add(.billingPeriod, g[0])
        }
        if let g = Rx.groups("(?:minimum|commitment|contract|term)[^.]{0,40}?(\\d+)[- ]months?|(\\d+)[- ]months?\\s+(?:contract|minimum|commitment|term)", in: text),
           let months = Int(g[1].isEmpty ? g[2] : g[1]) {
            terms.minimumCommitmentMonths = months
            add(.minimumCommitmentMonths, g[0])
        }
        if let g = Rx.groups("(?:plus|exclusive of|excluding)\\s+(\\d+(?:\\.\\d+)?)\\s?%\\s*(?:GST|tax)", in: text), let rate = Double(g[1]) {
            terms.taxExcludedPercent = rate
            add(.taxExcludedPercent, g[0])
        }
        if let g = Rx.groups("(?:cancel|exit|termination)[^.]*?(?:₹|Rs\\.?\\s?)\\s?([\\d,]+)", in: text), let fee = Double(g[1].replacingOccurrences(of: ",", with: "")) {
            terms.cancellationFee = fee
            add(.cancellationFee, g[0])
        }
        if let quote = Rx.firstMatch("renews? automatically[^.]*", in: text) {
            terms.autoRenews = true
            add(.autoRenews, quote)
        }
        return terms
    }
}
#endif
