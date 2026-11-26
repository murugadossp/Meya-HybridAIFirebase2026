#if DEBUG
import Foundation

/// Debug builds only. Stands in for the model on simulators that have no Apple Intelligence.
/// Its answers still go through the same checks as real model output.
struct DebugExtractor: OfferExtracting {
    func extract(text: String) async throws -> ExtractionResult {
        try await Task.sleep(for: .seconds(1))
        let raw: OfferTerms
        if text.contains("₹999/month") {
            raw = ScanRecord.fitZoneSample.terms
        } else {
            raw = OfferTerms()
        }
        return ExtractionResult(terms: TermsSanitizer.sanitize(raw, sourceText: text), source: .onDevice, seconds: 1)
    }
}
#endif
