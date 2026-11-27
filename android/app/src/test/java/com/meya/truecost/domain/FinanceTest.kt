package com.meya.truecost.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FinanceTest {

    @Test
    fun `fitzone 12 month commitment with 18 percent GST equals exact paise`() {
        val terms = OfferTerms(
            currency = Currency.INR,
            advertisedPrice = 999.0,
            billingPeriod = BillingPeriod.MONTHLY,
            minimumCommitmentMonths = 12,
            taxExcludedPercent = 18.0,
            cancellationFee = 2000.0
        )
        val cost = Finance.commitmentCost(terms)
        assertEquals(1414584L, cost.total)
        assertEquals(1198800L, cost.base)
        assertEquals(215784L, cost.tax)
        assertEquals(200000L, cost.conditionalFee)
        assertFalse(cost.taxUnknown)
        assertEquals("₹14,145.84", Finance.formatINR(cost.total!!))
    }

    @Test
    fun `missing commitment length returns null total and reports missing field`() {
        val terms = OfferTerms(
            currency = Currency.INR,
            advertisedPrice = 499.0,
            billingPeriod = BillingPeriod.MONTHLY,
            minimumCommitmentMonths = null
        )
        val cost = Finance.commitmentCost(terms)
        assertNull(cost.total)
        assertTrue(cost.missing.contains("commitment length"))
    }

    @Test
    fun `intro pricing calculates intro months plus regular months accurately`() {
        val terms = OfferTerms(
            currency = Currency.INR,
            advertisedPrice = 450.0,
            billingPeriod = BillingPeriod.MONTHLY,
            minimumCommitmentMonths = 9,
            introPrice = 250.0,
            introMonths = 2,
            taxExcludedPercent = 12.0
        )
        // Base = 2 * 250 + 7 * 450 = 500 + 3150 = 3650 -> 365000 paise
        // Tax = 12% of 365000 = 43800 paise -> Total = 408800 paise
        val cost = Finance.commitmentCost(terms)
        assertEquals(365000L, cost.base)
        assertEquals(43800L, cost.tax)
        assertEquals(408800L, cost.total)
    }

    @Test
    fun `non INR currency does not fabricate rupee total`() {
        val terms = OfferTerms(
            currency = Currency.USD,
            advertisedPrice = 45.0,
            billingPeriod = BillingPeriod.MONTHLY,
            minimumCommitmentMonths = 12
        )
        val cost = Finance.commitmentCost(terms)
        assertNull(cost.total)
        assertTrue(cost.missing.any { it.contains("USD") })
    }

    @Test
    fun `half-paise rounding matches half-away-from-zero parity with iOS and Web`() {
        val terms = OfferTerms(
            currency = Currency.INR,
            advertisedPrice = 10.0,
            billingPeriod = BillingPeriod.ONE_TIME,
            taxExcludedPercent = 5.25 // 1000 paise * 5.25% = 52.5 paise -> rounds to 53 (not banker's 52)
        )
        val cost = Finance.commitmentCost(terms)
        assertEquals(53L, cost.tax)
        assertEquals(1053L, cost.total)
    }

    @Test
    fun `early cancel cost adds paid months tax and untaxed fee`() {
        val terms = OfferTerms(
            currency = Currency.INR,
            advertisedPrice = 999.0,
            billingPeriod = BillingPeriod.MONTHLY,
            minimumCommitmentMonths = 12,
            taxExcludedPercent = 18.0,
            cancellationFee = 2000.0
        )
        // 3 * 999 = 299700, 18% tax = 53946, fee = 200000 -> 553646
        assertEquals(553646L, Finance.earlyCancelCost(terms, afterMonths = 3))
    }

    @Test
    fun `indian rupee formatting handles lakhs and crores`() {
        assertEquals("₹999.00", Finance.formatINR(99900))
        assertEquals("₹12,450", Finance.formatINR(1245000, alwaysShowPaise = false))
        assertEquals("₹1,25,000.50", Finance.formatINR(12500050))
    }
}
