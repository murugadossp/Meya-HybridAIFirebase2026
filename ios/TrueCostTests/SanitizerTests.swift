import Foundation
import Testing
@testable import TrueCost

struct SanitizerTests {
    private func terms(_ json: String) throws -> OfferTerms {
        try JSONDecoder().decode(OfferTerms.self, from: Data(json.utf8))
    }

    private let gymText = "₹999/month. Start your fitness journey today. Membership requires a minimum commitment of 12 months. Prices are exclusive of 18% GST. Cancellation before the end of the commitment attracts an additional ₹2,000 fee. Plan may be renewed on expiry."

    @Test func keepsSupportedValues() throws {
        let raw = try terms(#"""
        {"currency":"INR","advertised_price":999,"billing_period":"monthly","minimum_commitment_months":12,
         "intro_price":null,"intro_months":null,"tax_excluded_percent":18,"cancellation_fee":2000,"auto_renews":null,
         "evidence":[{"field":"currency","quote":"₹999/month"},{"field":"advertised_price","quote":"₹999/month"},
         {"field":"billing_period","quote":"₹999/month"},
         {"field":"minimum_commitment_months","quote":"minimum commitment of 12 months"},
         {"field":"tax_excluded_percent","quote":"Prices are exclusive of 18% GST"},
         {"field":"cancellation_fee","quote":"additional ₹2,000 fee"}]}
        """#)
        let clean = TermsSanitizer.sanitize(raw, sourceText: gymText)
        #expect(clean.advertisedPrice == 999)
        #expect(clean.taxExcludedPercent == 18)
        #expect(clean.cancellationFee == 2000)
        #expect(Finance.commitmentCost(clean).total == 1_414_584)
    }

    @Test func clearsValueWhoseQuoteIsNotInTheText() throws {
        let raw = try terms(#"""
        {"currency":"INR","advertised_price":999,"billing_period":"monthly","cancellation_fee":500,
         "evidence":[{"field":"currency","quote":"₹999/month"},{"field":"advertised_price","quote":"₹999/month"},
         {"field":"billing_period","quote":"₹999/month"},{"field":"cancellation_fee","quote":"fee of ₹500 on exit"}]}
        """#)
        let clean = TermsSanitizer.sanitize(raw, sourceText: gymText)
        #expect(clean.cancellationFee == nil)
        #expect(clean.advertisedPrice == 999)
    }

    @Test func recoversMissingQuotesFromText() throws {
        let raw = try terms(#"{"currency":"INR","advertised_price":999,"billing_period":"monthly","evidence":[{"field":"currency","quote":"₹999/month"}]}"#)
        let clean = TermsSanitizer.sanitize(raw, sourceText: gymText)
        #expect(clean.advertisedPrice == 999)
        #expect(clean.billingPeriod == .monthly)
    }

    @Test func autoRenewNeedsExplicitWording() throws {
        let raw = try terms(#"{"auto_renews":true,"evidence":[{"field":"auto_renews","quote":"Plan may be renewed on expiry"}]}"#)
        #expect(TermsSanitizer.sanitize(raw, sourceText: gymText).autoRenews == nil)
    }

    @Test func standaloneTaxRateIsNotExtra() throws {
        let text = "₹500/month. GST 18%."
        let raw = try terms(#"{"currency":"INR","advertised_price":500,"billing_period":"monthly","tax_excluded_percent":18,"evidence":[{"field":"currency","quote":"₹500/month"},{"field":"advertised_price","quote":"₹500/month"},{"field":"billing_period","quote":"₹500/month"},{"field":"tax_excluded_percent","quote":"GST 18%"}]}"#)
        #expect(TermsSanitizer.sanitize(raw, sourceText: text).taxExcludedPercent == nil)
    }

    @Test func taxIncludedBecomesZero() throws {
        let text = "₹500/month. Prices are inclusive of all taxes."
        let raw = try terms(#"{"currency":"INR","advertised_price":500,"billing_period":"monthly","evidence":[{"field":"currency","quote":"₹500/month"},{"field":"advertised_price","quote":"₹500/month"},{"field":"billing_period","quote":"₹500/month"}]}"#)
        #expect(TermsSanitizer.sanitize(raw, sourceText: text).taxExcludedPercent == 0)
    }

    @Test func bareDollarClearsCurrency() throws {
        let text = "$20 per month, renews automatically."
        let raw = try terms(#"{"currency":"USD","advertised_price":20,"billing_period":"monthly","evidence":[{"field":"currency","quote":"$20 per month"},{"field":"advertised_price","quote":"$20 per month"},{"field":"billing_period","quote":"$20 per month"}]}"#)
        #expect(TermsSanitizer.sanitize(raw, sourceText: text).currency == nil)
    }

    @Test func introPriceRecoveredFromText() throws {
        let text = "Get started for ₹499/month for the first 3 months, then ₹699/month. 24-month contract. Taxes extra. Early exit fee ₹5,000."
        let raw = try terms(#"{"currency":"INR","advertised_price":699,"billing_period":"monthly","minimum_commitment_months":3,"evidence":[{"field":"currency","quote":"₹499/month"},{"field":"advertised_price","quote":"₹699/month"},{"field":"billing_period","quote":"₹699/month"},{"field":"minimum_commitment_months","quote":"24-month contract"}]}"#)
        let clean = TermsSanitizer.sanitize(raw, sourceText: text)
        #expect(clean.introPrice == 499)
        #expect(clean.introMonths == 3)
        #expect(clean.advertisedPrice == 699)
        #expect(clean.minimumCommitmentMonths == 24)
    }
}
