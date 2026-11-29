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
        assertEquals(LocalDate.of(2027, 11, 5), schedule.cancelBy(LocalDate.of(2026, 11, 5)))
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

    @Test
    fun `rejects extreme start years and advances expired auto-renewing cancelBy deadline`() {
        val terms = OfferTerms(
            currency = Currency.INR,
            advertisedPrice = 999.0,
            billingPeriod = BillingPeriod.MONTHLY,
            minimumCommitmentMonths = 12,
            autoRenews = true
        )
        assertEquals(null, CommitmentSchedule.create(terms, LocalDate.of(9999, 1, 1)))
        assertEquals(null, CommitmentSchedule.create(terms, LocalDate.of(1900, 1, 1)))

        // Multi-month lock-in does NOT guess cycle 2 renewal interval after initial term ends.
        val pastStart = LocalDate.now().minusMonths(18)
        val pastLockIn = CommitmentSchedule.create(terms, pastStart)!!
        assertEquals(null, pastLockIn.cancelBy)

        // Yearly plan unambiguously renews yearly, so expired initial term rolls forward to next upcoming boundary.
        val yearlyTerms = terms.copy(billingPeriod = BillingPeriod.YEARLY, minimumCommitmentMonths = 12)
        val pastYearly = CommitmentSchedule.create(yearlyTerms, pastStart)!!
        assertNotNull(pastYearly.cancelBy)
        assertEquals(false, pastYearly.cancelBy!!.isBefore(LocalDate.now()))

        // Start Nov 5, 2026 -> 12-month term expires Nov 4, 2027 -> 30-day notice due Oct 5, 2027.
        val commitment = TrackedCommitment(
            id = "sub-notice-test",
            name = "FitZone",
            category = "Fitness",
            text = "₹999/month, 12 months, auto-renews",
            terms = terms,
            source = InferenceSourceKind.ON_DEVICE,
            startDateIso = "2026-11-05",
            renewalNoticeDays = 30
        )
        assertEquals(LocalDate.of(2027, 10, 5), commitment.effectiveCancelBy(LocalDate.of(2026, 11, 5)))

        // Conflicting notice periods suppress effectiveCancelBy so we never alert too late.
        assertEquals(null, commitment.copy(renewalNoticeDays = null, hasRenewalNoticeConflict = true).effectiveCancelBy(LocalDate.of(2026, 11, 5)))

        // 18-month commitment billed yearly anchors renewal to month 18 (not 24-month rounded installment count).
        val annual18 = terms.copy(billingPeriod = BillingPeriod.YEARLY, minimumCommitmentMonths = 18)
        val annual18Sched = CommitmentSchedule.create(annual18, LocalDate.of(2026, 1, 1))!!
        assertEquals(LocalDate.of(2027, 7, 1), annual18Sched.renewalBoundaryForCycle(1))

        // Anchored renewal cycles preserve month-end day (Jan 31 -> Mar 31, not Mar 28).
        val monthlyOne = terms.copy(minimumCommitmentMonths = 1)
        val jan31Schedule = CommitmentSchedule.create(monthlyOne, LocalDate.of(2026, 1, 31))!!
        assertEquals(LocalDate.of(2026, 3, 31), jan31Schedule.renewalBoundaryForCycle(2))

        // Explicit renewalIntervalMonths (e.g. 6-month renewal on a 6-month plan) projects cycle 2 accurately.
        val sixMonth = terms.copy(minimumCommitmentMonths = 6)
        val fiberSchedule = CommitmentSchedule.create(sixMonth, LocalDate.of(2026, 1, 15), renewalIntervalMonths = 6)!!
        assertEquals(LocalDate.of(2026, 7, 15), fiberSchedule.renewalBoundaryForCycle(1))
        assertEquals(LocalDate.of(2027, 1, 15), fiberSchedule.renewalBoundaryForCycle(2))

        // Future-start commitments are excluded from current monthlyPaise.
        assertEquals(null, fiberSchedule.monthlyPaise(LocalDate.of(2026, 1, 1)))
        assertNotNull(fiberSchedule.monthlyPaise(LocalDate.of(2026, 1, 15)))
    }
}
