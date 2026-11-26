import Foundation
import Testing
@testable import TrueCost

/// Ported from web/tests/finance.test.mjs so both apps agree on every number.
struct FinanceTests {
    private let gym = OfferTerms(
        currency: .inr, advertisedPrice: 999, billingPeriod: .monthly, minimumCommitmentMonths: 12,
        taxExcludedPercent: 18, cancellationFee: 2000
    )
    private let base = OfferTerms(
        currency: .inr, advertisedPrice: 999, billingPeriod: .monthly, minimumCommitmentMonths: 12,
        taxExcludedPercent: 0
    )

    @Test func gymOfferTotal() {
        let cost = Finance.commitmentCost(gym)
        #expect(cost.total == 1_414_584)
        #expect(cost.conditionalFee == 200_000)
    }

    @Test func unknownTaxStaysUnknown() {
        var terms = gym
        terms.taxExcludedPercent = nil
        #expect(Finance.commitmentCost(terms).taxUnknown)
    }

    @Test func missingPriceIsReported() {
        var terms = gym
        terms.advertisedPrice = nil
        #expect(Finance.commitmentCost(terms).missing == ["price"])
        #expect(Finance.commitmentCost(terms).total == nil)
    }

    @Test func otherCurrenciesAndPeriodsStayUnknown() {
        var usd = base; usd.currency = .usd
        var none = base; none.currency = nil
        var noPeriod = base; noPeriod.billingPeriod = nil
        var zeroMonths = base; zeroMonths.minimumCommitmentMonths = 0
        #expect(Finance.commitmentCost(usd).total == nil)
        #expect(Finance.commitmentCost(none).total == nil)
        #expect(Finance.commitmentCost(noPeriod).total == nil)
        #expect(Finance.commitmentCost(zeroMonths).total == nil)
    }

    @Test func introPeriodLongerThanCommitmentIsCapped() {
        var terms = base; terms.introPrice = 1; terms.introMonths = 99
        #expect(Finance.commitmentCost(terms).total == 1 * 100 * 12)
    }

    @Test func yearlyNeedsStatedCommitment() {
        let yearly = OfferTerms(currency: .inr, advertisedPrice: 9999, billingPeriod: .yearly, taxExcludedPercent: 0)
        #expect(Finance.commitmentCost(yearly).total == nil)
        #expect(Finance.commitmentCost(yearly).missing == ["commitment length"])
        var twelve = yearly; twelve.minimumCommitmentMonths = 12
        #expect(Finance.commitmentCost(twelve).total == 9999 * 100)
        var thirteen = yearly; thirteen.minimumCommitmentMonths = 13
        #expect(Finance.commitmentCost(thirteen).total == 9999 * 100 * 2)
    }

    @Test func introPriceNeedsIntroPeriod() {
        var terms = base; terms.introPrice = 1; terms.introMonths = nil
        #expect(Finance.commitmentCost(terms).total == nil)
        #expect(Finance.commitmentCost(terms).missing == ["intro period"])
    }

    @Test func introBreakdown() {
        var terms = base; terms.introPrice = 499; terms.introMonths = 3
        let cost = Finance.commitmentCost(terms)
        #expect(cost.total == (499 * 3 + 999 * 9) * 100)
        #expect(Finance.breakdownText(terms, cost) == "3 × ₹499 intro + 9 × ₹999 = ₹10,488.00 + 0% tax (₹0.00)")
    }

    @Test func breakdownWithoutTax() {
        var terms = base; terms.taxExcludedPercent = nil
        #expect(Finance.breakdownText(terms, Finance.commitmentCost(terms)) == "12 × ₹999 = ₹11,988.00")
    }

    @Test func invalidAmountsStayUnknown() {
        var negative = base; negative.advertisedPrice = -999
        #expect(Finance.commitmentCost(negative).missing == ["valid amounts"])
        var negativeIntro = base; negativeIntro.introPrice = -1; negativeIntro.introMonths = 2
        #expect(Finance.commitmentCost(negativeIntro).total == nil)
        var nanFee = base; nanFee.cancellationFee = .nan
        #expect(Finance.commitmentCost(nanFee).total == nil)
        var negativeTax = base; negativeTax.taxExcludedPercent = -18
        #expect(Finance.commitmentCost(negativeTax).total == nil)
    }

    @Test func hugeAmountsStayUnknown() {
        var huge = base; huge.advertisedPrice = 1e300
        #expect(Finance.commitmentCost(huge).total == nil)
        #expect(Finance.commitmentCost(huge).missing == ["amount too large"])
        var hugeFee = base; hugeFee.cancellationFee = 1e300
        #expect(Finance.commitmentCost(hugeFee).total == nil)
    }

    @Test func commitmentMustBeWholeMonths() {
        // The Swift type is Int, so a fractional commitment can't be represented; the decoder clears it instead.
        let json = #"{"currency":"INR","advertised_price":999,"billing_period":"monthly","minimum_commitment_months":6.5}"#
        let decoded = try? JSONDecoder().decode(OfferTerms.self, from: Data(json.utf8))
        #expect(decoded?.minimumCommitmentMonths == nil)
    }

    @Test func evidenceMatchingIgnoresCaseAndSpacing() {
        let text = "₹999/month. Prices are exclusive of 18% GST."
        let result = Finance.matchEvidence(sourceText: text, evidence: [
            TermEvidence(field: "tax", quote: "prices are  exclusive of 18% GST"),
            TermEvidence(field: "x", quote: "free installation"),
        ])
        #expect(result.map(\.matched) == [true, false])
    }
}

struct EarlyCancelTextTests {
    @Test func spellsOutTheIntroMonths() {
        let terms = OfferTerms(currency: .inr, advertisedPrice: 699, billingPeriod: .monthly, minimumCommitmentMonths: 24,
                               introPrice: 499, introMonths: 3, cancellationFee: 5_000)
        #expect(Finance.earlyCancelCost(terms, afterMonths: 12) == 1_278_800)
        #expect(Finance.earlyCancelText(terms, afterMonths: 12)
                == "Illustrative: 3 × ₹499 intro + 9 × ₹699 (tax not stated) + the cancellation fee. Assumes no remaining payments are owed and no tax on the fee.")
    }

    @Test func noFeeOffersSayThereIsNoFee() {
        let terms = OfferTerms(currency: .inr, advertisedPrice: 299, billingPeriod: .monthly, minimumCommitmentMonths: 6,
                               taxExcludedPercent: 18, cancellationFee: 0)
        #expect(Finance.earlyCancelText(terms, afterMonths: 3)
                == "Illustrative: 3 × ₹299 + 18% tax. The offer says there is no cancellation fee. Assumes no remaining payments are owed.")
    }
}
