package com.meya.truecost.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TermsSanitizerTest {

    @Test
    fun `ungrounded hallucinated values are stripped`() {
        val source = "₹999/month. Start your fitness journey today."
        val hallucinated = OfferTerms(
            currency = Currency.INR,
            advertisedPrice = 999.0,
            billingPeriod = BillingPeriod.MONTHLY,
            minimumCommitmentMonths = 12,
            cancellationFee = 2000.0,
            autoRenews = true,
            evidence = listOf(
                TermEvidence("currency", "₹999/month"),
                TermEvidence("advertised_price", "₹999/month"),
                TermEvidence("billing_period", "₹999/month"),
                TermEvidence("minimum_commitment_months", "12-month minimum term"),
                TermEvidence("cancellation_fee", "₹2,000 exit fee"),
                TermEvidence("auto_renews", "renews automatically")
            )
        )
        val clean = TermsSanitizer.sanitize(hallucinated, source)
        assertEquals(999.0, clean.advertisedPrice)
        assertNull(clean.minimumCommitmentMonths)
        assertNull(clean.cancellationFee)
        assertNull(clean.autoRenews)
    }

    @Test
    fun `may be renewed does not pass auto renew guard`() {
        val source = "₹999/month. Plan may be renewed on expiry."
        val input = OfferTerms(
            autoRenews = true,
            evidence = listOf(TermEvidence("auto_renews", "Plan may be renewed on expiry."))
        )
        val clean = TermsSanitizer.sanitize(input, source)
        assertNull(clean.autoRenews)
    }

    @Test
    fun `evidence recovery restores missing quote for valid price and tax`() {
        val source = "₹999/month. Minimum commitment of 12 months. Prices are exclusive of 18% GST."
        val input = OfferTerms(
            currency = Currency.INR,
            advertisedPrice = 999.0,
            billingPeriod = BillingPeriod.MONTHLY,
            minimumCommitmentMonths = 12,
            taxExcludedPercent = 18.0,
            evidence = listOf(TermEvidence("currency", "₹999/month"))
        )
        val clean = TermsSanitizer.sanitize(input, source)
        assertEquals(999.0, clean.advertisedPrice)
        assertEquals(12, clean.minimumCommitmentMonths)
        assertEquals(18.0, clean.taxExcludedPercent)
        assertTrue(clean.evidence.any { it.field == "tax_excluded_percent" })
    }

    @Test
    fun `rejects extracted price when quote contains a different amount`() {
        val source = "₹999/month membership"
        val wrongPrice = OfferTerms(
            currency = Currency.INR,
            advertisedPrice = 99.0,
            billingPeriod = BillingPeriod.MONTHLY,
            evidence = listOf(
                TermEvidence("currency", "₹999/month"),
                TermEvidence("advertised_price", "₹999/month"),
                TermEvidence("billing_period", "₹999/month")
            )
        )
        val clean = TermsSanitizer.sanitize(wrongPrice, source)
        assertNull(clean.advertisedPrice)
    }

    @Test
    fun `rejects truncated decimal amount when source has fractional price`() {
        val source = "₹99.99/month subscription"
        val truncated = OfferTerms(
            currency = Currency.INR,
            advertisedPrice = 99.0,
            billingPeriod = BillingPeriod.MONTHLY,
            evidence = listOf(
                TermEvidence("currency", "₹99.99/month"),
                TermEvidence("advertised_price", "₹99.99/month"),
                TermEvidence("billing_period", "₹99.99/month")
            )
        )
        val clean = TermsSanitizer.sanitize(truncated, source)
        assertNull(clean.advertisedPrice)
    }

    @Test
    fun `rejects negated auto-renewal clause`() {
        val source = "₹999/month. This plan does not auto-renew."
        val wrong = OfferTerms(
            autoRenews = true,
            evidence = listOf(TermEvidence("auto_renews", "This plan does not auto-renew."))
        )
        val clean = TermsSanitizer.sanitize(wrong, source)
        assertNull(clean.autoRenews)
    }

    @Test
    fun `rejects INR currency when quote only shows USD`() {
        val source = "US$45 per month subscription."
        val wrongCurrency = OfferTerms(
            currency = Currency.INR,
            advertisedPrice = 45.0,
            billingPeriod = BillingPeriod.MONTHLY,
            evidence = listOf(
                TermEvidence("currency", "US$45 per month"),
                TermEvidence("advertised_price", "US$45 per month"),
                TermEvidence("billing_period", "US$45 per month")
            )
        )
        val clean = TermsSanitizer.sanitize(wrongCurrency, source)
        assertNull(clean.currency)
    }

    @Test
    fun `accepts sentence-ending period after verified price and preserves 3-month minimum over 12-month renewal`() {
        val source = "The one-time price is ₹499. Minimum commitment of 3 months. Then renews for a 12-month term."
        val input = OfferTerms(
            currency = Currency.INR,
            advertisedPrice = 499.0,
            billingPeriod = BillingPeriod.ONE_TIME,
            minimumCommitmentMonths = 3,
            evidence = listOf(
                TermEvidence("currency", "₹499."),
                TermEvidence("advertised_price", "₹499."),
                TermEvidence("billing_period", "one-time"),
                TermEvidence("minimum_commitment_months", "Minimum commitment of 3 months.")
            )
        )
        val clean = TermsSanitizer.sanitize(input, source)
        assertEquals(499.0, clean.advertisedPrice)
        assertEquals(3, clean.minimumCommitmentMonths)
    }

    @Test
    fun `rejects zero tax when quote says GST is not included`() {
        val source = "₹999/month. GST is not included."
        val wrongTax = OfferTerms(
            taxExcludedPercent = 0.0,
            evidence = listOf(TermEvidence("tax_excluded_percent", "GST is not included."))
        )
        val clean = TermsSanitizer.sanitize(wrongTax, source)
        assertNull(clean.taxExcludedPercent)
    }

    @Test
    fun `rejects 24 months when quote explicitly says 2-month minimum`() {
        val source = "₹999/month. 2-month minimum commitment."
        val wrong = OfferTerms(
            minimumCommitmentMonths = 24,
            evidence = listOf(TermEvidence("minimum_commitment_months", "2-month minimum commitment."))
        )
        val clean = TermsSanitizer.sanitize(wrong, source)
        assertNull(clean.minimumCommitmentMonths)
    }

    @Test
    fun `rejects promotional percentage discount as tax`() {
        val source = "₹999 per month, plus 10% off when you refer a friend."
        val wrong = OfferTerms(
            taxExcludedPercent = 10.0,
            evidence = listOf(TermEvidence("tax_excluded_percent", "plus 10% off"))
        )
        val clean = TermsSanitizer.sanitize(wrong, source)
        assertNull(clean.taxExcludedPercent)
    }

    @Test
    fun `rejects truncated price quote inside decimal amount`() {
        val source = "Membership is ₹99.99/month for a 12-month minimum commitment."
        val truncated = OfferTerms(
            advertisedPrice = 99.0,
            evidence = listOf(TermEvidence("advertised_price", "₹99"))
        )
        val clean = TermsSanitizer.sanitize(truncated, source)
        assertNull(clean.advertisedPrice)
    }

    @Test
    fun `rejects post-term disabled auto-renewal wording`() {
        val source = "₹999/month. Auto-renewal is disabled by default."
        val wrong = OfferTerms(
            autoRenews = true,
            evidence = listOf(TermEvidence("auto_renews", "Auto-renewal is disabled by default."))
        )
        val clean = TermsSanitizer.sanitize(wrong, source)
        assertNull(clean.autoRenews)
    }

    @Test
    fun `rejects modal optional auto-renewal and negated minimum commitment and accepts decimal tax`() {
        val modalSource = "Membership may renew automatically."
        val modalTerms = OfferTerms(
            autoRenews = true,
            evidence = listOf(TermEvidence("auto_renews", modalSource))
        )
        assertNull(TermsSanitizer.sanitize(modalTerms, modalSource).autoRenews)

        val negatedMinSource = "₹999/month. No 12-month minimum commitment."
        assertNull(TermsSanitizer.sanitize(OfferTerms(), negatedMinSource).minimumCommitmentMonths)
        val prePopulatedNegated = OfferTerms(
            minimumCommitmentMonths = 12,
            evidence = listOf(TermEvidence("minimum_commitment_months", "No 12-month minimum commitment."))
        )
        assertNull(TermsSanitizer.sanitize(prePopulatedNegated, negatedMinSource).minimumCommitmentMonths)
        val truncatedNegated = OfferTerms(
            minimumCommitmentMonths = 12,
            evidence = listOf(TermEvidence("minimum_commitment_months", "12-month minimum"))
        )
        assertNull(TermsSanitizer.sanitize(truncatedNegated, negatedMinSource).minimumCommitmentMonths)

        val decimalTaxSource = "₹999/month plus 18.0% GST."
        val decimalTaxTerms = OfferTerms(
            taxExcludedPercent = 18.0,
            evidence = listOf(TermEvidence("tax_excluded_percent", "plus 18.0% GST"))
        )
        assertEquals(18.0, TermsSanitizer.sanitize(decimalTaxTerms, decimalTaxSource).taxExcludedPercent)
    }

    @Test
    fun `rejects truncated auto-renew quote when enclosing clause negates it and rejects waived cancellation fee`() {
        val negatedSource = "₹999/month. Plan does not auto-renew after the 12-month term."
        val truncatedAutoRenew = OfferTerms(
            autoRenews = true,
            evidence = listOf(TermEvidence("auto_renews", "auto-renew"))
        )
        assertNull(TermsSanitizer.sanitize(truncatedAutoRenew, negatedSource).autoRenews)

        val waivedSource = "₹999/month. Early cancellation fee of ₹2,500 is waived for annual members."
        val waivedFee = OfferTerms(
            cancellationFee = 2500.0,
            evidence = listOf(TermEvidence("cancellation_fee", "cancellation fee of ₹2,500"))
        )
        assertNull(TermsSanitizer.sanitize(waivedFee, waivedSource).cancellationFee)
    }

    @Test
    fun `rejects cancellation fee masquerading as advertised price and accepts mo yr abbreviations`() {
        val feeSource = "Early cancellation fee ₹2,000 applies."
        val wrongPrice = OfferTerms(
            currency = Currency.INR,
            advertisedPrice = 2000.0,
            evidence = listOf(
                TermEvidence("currency", "₹2,000"),
                TermEvidence("advertised_price", "Early cancellation fee ₹2,000")
            )
        )
        assertNull(TermsSanitizer.sanitize(wrongPrice, feeSource).advertisedPrice)

        val abbrevSource = "Plan costs ₹999/mo with no lock-in."
        val abbrevTerms = OfferTerms(
            currency = Currency.INR,
            advertisedPrice = 999.0,
            billingPeriod = BillingPeriod.MONTHLY,
            evidence = listOf(
                TermEvidence("currency", "₹999/mo"),
                TermEvidence("advertised_price", "₹999/mo"),
                TermEvidence("billing_period", "/mo")
            )
        )
        val cleanedAbbrev = TermsSanitizer.sanitize(abbrevTerms, abbrevSource)
        assertEquals(999.0, cleanedAbbrev.advertisedPrice)
        assertEquals(BillingPeriod.MONTHLY, cleanedAbbrev.billingPeriod)

        // Regular membership price must never be accepted as a cancellation fee.
        val regularPriceSource = "Membership costs ₹499 per month."
        val bogusCancelFee = OfferTerms(
            cancellationFee = 499.0,
            evidence = listOf(TermEvidence("cancellation_fee", regularPriceSource))
        )
        assertNull(TermsSanitizer.sanitize(bogusCancelFee, regularPriceSource).cancellationFee)

        // GST on a cancellation fee must not be applied to the subscription total.
        val feeGstSource = "₹500/month. Cancellation fee of ₹2,000 plus 18% GST."
        val feeGstTerms = OfferTerms(
            taxExcludedPercent = 18.0,
            evidence = listOf(TermEvidence("tax_excluded_percent", "plus 18% GST"))
        )
        assertNull(TermsSanitizer.sanitize(feeGstTerms, feeGstSource).taxExcludedPercent)

        // Conditional cooling-off waiver must not be accepted as a blanket ₹0 exit fee.
        val conditionalZeroSource = "No early cancellation fee is charged if cancelled during the 7-day cooling-off window."
        val conditionalZeroTerms = OfferTerms(
            cancellationFee = 0.0,
            evidence = listOf(TermEvidence("cancellation_fee", conditionalZeroSource))
        )
        assertNull(TermsSanitizer.sanitize(conditionalZeroTerms, conditionalZeroSource).cancellationFee)

        // Flat multi-month intro total must not be recovered as a per-month intro price.
        val flatIntroSource = "₹99 for the first 3 months in total, then ₹499/month."
        assertNull(TermsSanitizer.sanitize(OfferTerms(), flatIntroSource).introPrice)

        // Fee-only inclusive tax must not set subscription taxExcludedPercent to 0.
        val feeInclusiveSource = "Membership is ₹999/month. The joining fee is inclusive of all taxes."
        assertNull(TermsSanitizer.sanitize(OfferTerms(), feeInclusiveSource).taxExcludedPercent)

        // Weekly price with 12-month commitment must NOT pass monthly billing period validation.
        val weeklySource = "₹99/week. 12-month minimum commitment."
        val badMonthly = OfferTerms(
            currency = Currency.INR,
            advertisedPrice = 99.0,
            billingPeriod = BillingPeriod.MONTHLY,
            minimumCommitmentMonths = 12,
            evidence = listOf(
                TermEvidence("currency", "₹99/week"),
                TermEvidence("advertised_price", "₹99/week"),
                TermEvidence("billing_period", "12-month minimum commitment"),
                TermEvidence("minimum_commitment_months", "12-month minimum commitment")
            )
        )
        assertNull(TermsSanitizer.sanitize(badMonthly, weeklySource).billingPeriod)

        // Explicit non-renewal (auto_renews = false) is preserved when backed by explicit negation.
        val nonRenewSource = "₹999/month. Membership does not renew automatically."
        val explicitFalse = OfferTerms(
            autoRenews = false,
            evidence = listOf(TermEvidence("auto_renews", "Membership does not renew automatically."))
        )
        assertEquals(false, TermsSanitizer.sanitize(explicitFalse, nonRenewSource).autoRenews)

        // Decimal fee amount must not split the clause and leak fee-only GST into subscription tax.
        val decFeeGstSource = "₹500/month. Cancellation fee: ₹2,000.50 plus 18% GST."
        val decFeeGstTerms = OfferTerms(
            taxExcludedPercent = 18.0,
            evidence = listOf(TermEvidence("tax_excluded_percent", "plus 18% GST"))
        )
        assertNull(TermsSanitizer.sanitize(decFeeGstTerms, decFeeGstSource).taxExcludedPercent)

        // Conditional opt-out ("unless turned off") must preserve autoRenews = true.
        val condOptOutSource = "₹999/month. Membership auto-renews unless turned off."
        val condOptOutTerms = OfferTerms(
            autoRenews = true,
            evidence = listOf(TermEvidence("auto_renews", "Membership auto-renews unless turned off."))
        )
        assertEquals(true, TermsSanitizer.sanitize(condOptOutTerms, condOptOutSource).autoRenews)
    }
}
