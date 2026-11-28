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
}
