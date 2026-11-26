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
        let prompt = "Offer:\n\"\"\"\(offer)\"\"\""
        do {
            let response = try await session.respond(
                to: prompt,
                generating: GeneratedTerms.self,
                options: GenerationOptions(sampling: .greedy)
            )
            let terms = TermsSanitizer.sanitize(response.content.terms, sourceText: offer)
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

/// Mirrors shared/offer.schema.json for guided generation.
@available(iOS 26.0, *)
@Generable
struct GeneratedTerms {
    @Guide(description: "INR, USD, AUD or OTHER. Null if the offer shows no currency.")
    var currency: String?
    var advertisedPrice: Double?
    @Guide(description: "monthly, yearly or one_time. Null for other periods.")
    var billingPeriod: String?
    var minimumCommitmentMonths: Int?
    @Guide(description: "Introductory price only if the offer states a discounted price for a first period.")
    var introPrice: Double?
    var introMonths: Int?
    @Guide(description: "The tax rate only if the offer says tax is extra. 0 if prices include all taxes. Null if tax is not mentioned.")
    var taxExcludedPercent: Double?
    @Guide(description: "0 only if the offer says there is no cancellation fee. Null if it says nothing about one.")
    var cancellationFee: Double?
    @Guide(description: "true only if the offer says it renews automatically.")
    var autoRenews: Bool?
    @Guide(description: "One item per non-null field, quoting the words that support it exactly as they appear in the offer.")
    var evidence: [GeneratedEvidence]

    var terms: OfferTerms {
        OfferTerms(
            currency: currency.flatMap { Currency(rawValue: $0.uppercased()) },
            advertisedPrice: advertisedPrice,
            billingPeriod: billingPeriod.flatMap { BillingPeriod(rawValue: $0.lowercased()) },
            minimumCommitmentMonths: minimumCommitmentMonths,
            introPrice: introPrice,
            introMonths: introMonths,
            taxExcludedPercent: taxExcludedPercent,
            cancellationFee: cancellationFee,
            autoRenews: autoRenews,
            evidence: evidence.map { TermEvidence(field: $0.field, quote: $0.quote) }
        )
    }
}

@available(iOS 26.0, *)
@Generable
struct GeneratedEvidence {
    @Guide(description: "Exact schema field name, such as advertised_price.")
    var field: String
    var quote: String
}
