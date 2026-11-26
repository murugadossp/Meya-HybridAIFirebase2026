import Foundation
import Testing
@testable import TrueCost

struct CloudTests {
    @Test func retriesOnlyWhenTheServerIsBusy() {
        #expect(CloudRetry.classify("[500 ] Internal error") == .retry)
        #expect(CloudRetry.classify("Status code: 503, the model is overloaded") == .retry)
        #expect(CloudRetry.classify("The model is currently experiencing high demand") == .retry)
    }

    @Test func skipsAModelTheProjectDoesNotHave() {
        #expect(CloudRetry.classify("[404 ] models/gemini-x is not found") == .skipModel)
    }

    @Test func stopsOnBillingAndOtherErrors() {
        #expect(CloudRetry.classify("[429 ] quota exceeded") == .stop)
        #expect(CloudRetry.classify("permission denied") == .stop)
        #expect(CloudRetry.isQuota("[429 ] quota exceeded"))
        #expect(CloudRetry.isAppCheckFailure("Firebase App Check token is invalid"))
    }

    @Test func decodesAndChecksTheCloudAnswer() throws {
        let text = ScanRecord.fitZoneSample.text
        let raw = """
        ```json
        {"currency":"INR","advertised_price":999,"billing_period":"monthly","minimum_commitment_months":12,
         "intro_price":null,"intro_months":null,"tax_excluded_percent":18,"cancellation_fee":2000,"auto_renews":true,
         "evidence":[{"field":"currency","quote":"₹999/month"},{"field":"advertised_price","quote":"₹999/month"},
         {"field":"billing_period","quote":"₹999/month"},{"field":"minimum_commitment_months","quote":"minimum commitment of 12 months"},
         {"field":"tax_excluded_percent","quote":"Prices are exclusive of 18% GST"},
         {"field":"cancellation_fee","quote":"additional ₹2,000 fee"},
         {"field":"auto_renews","quote":"Plan may be renewed on expiry"}]}
        ```
        """
        let terms = try CloudExtractor.decode(raw, sourceText: text)
        #expect(Finance.commitmentCost(terms).total == 1_414_584)
        // "may be renewed" is not automatic renewal, so the same checks apply to cloud answers.
        #expect(terms.autoRenews == nil)
    }

    @Test func badAnswersAreRejected() {
        #expect(throws: ExtractionError.self) { try CloudExtractor.decode("not json", sourceText: "x") }
    }

    @Test func cloudNeedsConfigurationAndText() async {
        await #expect(throws: ExtractionError.emptyText) { try await CloudExtractor().extract(text: "  ") }
        // Without GoogleService-Info.plist in the test host, cloud reports that it isn't set up.
        if !CloudConfig.isConfigured {
            await #expect(throws: ExtractionError.cloudNotConfigured) { try await CloudExtractor().extract(text: "₹999/month") }
        }
    }
}
