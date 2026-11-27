import FoundationModels

/// Shared structured extraction for Apple's local model and Firebase's Gemini adapter.
@available(iOS 26.0, *)
enum FoundationModelsOfferSession {
    static func read(
        _ offer: String,
        using session: LanguageModelSession,
        options: GenerationOptions = GenerationOptions()
    ) async throws -> OfferTerms {
        let response = try await session.respond(
            to: OfferPrompt.request(for: offer),
            generating: GeneratedTerms.self,
            options: options
        )
        return TermsSanitizer.sanitize(response.content.terms, sourceText: offer)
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
