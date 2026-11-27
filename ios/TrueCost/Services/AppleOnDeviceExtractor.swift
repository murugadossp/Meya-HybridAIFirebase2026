import Foundation
import FoundationModels

/// Reads an offer with Apple's on-device model. Nothing leaves the phone.
@available(iOS 26.0, *)
struct AppleOnDeviceExtractor: OfferExtracting {
    static var status: OnDeviceStatus {
        switch SystemLanguageModel.default.availability {
        case .available: .available
        case .unavailable(.deviceNotEligible): .unavailable(.deviceNotEligible)
        case .unavailable(.appleIntelligenceNotEnabled): .unavailable(.appleIntelligenceOff)
        case .unavailable(.modelNotReady): .unavailable(.modelNotReady)
        case .unavailable: .unavailable(.unknown)
        }
    }

    func extract(text: String) async throws -> ExtractionResult {
        let offer = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !offer.isEmpty else { throw ExtractionError.emptyText }
        if case .unavailable(let reason) = Self.status { throw ExtractionError.onDeviceUnavailable(reason) }
        guard OfferPrompt.wordCount(offer) <= OfferPrompt.maxOnDeviceWords else { throw ExtractionError.tooLong }

        let started = ContinuousClock.now
        let session = LanguageModelSession(instructions: OfferPrompt.instructions)
        do {
            let terms = try await FoundationModelsOfferSession.read(
                offer, using: session, options: GenerationOptions(sampling: .greedy)
            )
            let elapsed = started.duration(to: .now)
            let seconds = Double(elapsed.components.seconds) + Double(elapsed.components.attoseconds) / 1e18
            return ExtractionResult(terms: terms, source: .onDevice, seconds: seconds)
        } catch let error as LanguageModelSession.GenerationError {
            switch error {
            case .exceededContextWindowSize: throw ExtractionError.tooLong
            case .guardrailViolation, .refusal: throw ExtractionError.refused
            case .assetsUnavailable: throw ExtractionError.onDeviceUnavailable(.modelNotReady)
            default: throw ExtractionError.failed("On-device AI failed: \(String(String(describing: error).prefix(240)))")
            }
        } catch {
            // Without downloaded model assets (for example in a simulator) the system reports a generic error.
            let detail = String(describing: error) + " " + error.localizedDescription + " " + String(describing: (error as NSError).domain) + " \((error as NSError).code)"
            print("[TrueCost] on-device generation failed: \(detail)")
            if detail.contains("modelcatalog") || detail.contains("UnifiedAssetFramework") || (error as NSError).code == -1 {
                throw ExtractionError.onDeviceUnavailable(.modelNotReady)
            }
            throw ExtractionError.failed(error.localizedDescription)
        }
    }
}
