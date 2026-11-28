package com.meya.truecost.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import java.time.LocalDate

class CommitmentScheduleTest {

    @Test
    fun `individual payment amounts sum exactly to Finance commitmentCost total`() {
        val terms = OfferTerms(
            currency = Currency.INR,
            advertisedPrice = 999.0,
            billingPeriod = BillingPeriod.MONTHLY,
            minimumCommitmentMonths = 12,
            taxExcludedPercent = 18.0,
            autoRenews = true
        )
        val schedule = CommitmentSchedule.create(terms, LocalDate.of(2026, 11, 5))
        assertNotNull(schedule)
        val cost = Finance.commitmentCost(terms)
        assertEquals(12, schedule!!.paymentCount)
        assertEquals(cost.total, schedule.totalPaise)
        assertEquals(LocalDate.of(2027, 11, 5), schedule.cancelBy)
    }

    @Test
    fun `schedule tax rounding matches Finance reveal total on half-paise edge case`() {
        val terms = OfferTerms(
            currency = Currency.INR,
            advertisedPrice = 15.0,
            billingPeriod = BillingPeriod.ONE_TIME,
            taxExcludedPercent = 5.1
        )
        val schedule = CommitmentSchedule.create(terms, LocalDate.of(2026, 11, 5))
        assertNotNull(schedule)
        assertEquals(Finance.commitmentCost(terms).total, schedule!!.totalPaise)
    }

    @Test
    fun `prepaid yearly commitment remains active until endDate`() {
        val nonRenewing = OfferTerms(
            currency = Currency.INR,
            advertisedPrice = 9999.0,
            billingPeriod = BillingPeriod.YEARLY,
            minimumCommitmentMonths = 12,
            autoRenews = false
        )
        val start = LocalDate.of(2026, 1, 1)
        val schedule = CommitmentSchedule.create(nonRenewing, start)!!
        assertEquals(true, schedule.isActive(LocalDate.of(2026, 6, 15)))
        assertEquals(false, schedule.isActive(LocalDate.of(2027, 1, 2)))

        val autoRenewing = nonRenewing.copy(autoRenews = true)
        val renewingSchedule = CommitmentSchedule.create(autoRenewing, start)!!
        assertEquals(true, renewingSchedule.isActive(LocalDate.of(2027, 1, 2)))
    }
}
