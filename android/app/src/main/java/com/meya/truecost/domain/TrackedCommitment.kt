package com.meya.truecost.domain

import kotlinx.serialization.Serializable
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToLong

@Serializable
data class ContractExtraFinding(
    val title: String,
    val quote: String,
    val page: Int? = null,
    val note: String? = null
)

@Serializable
data class TrackedCommitment(
    val id: String,
    val name: String,
    val category: String = "Fitness",
    val text: String,
    val terms: OfferTerms,
    val source: InferenceSourceKind,
    val startDateIso: String, // YYYY-MM-DD
    val remindersOn: Boolean = false,
    val renewalNoticeDays: Int? = null,
    val renewalNoticeFromRenewalDate: Boolean = false,
    val hasRenewalNoticeConflict: Boolean = false,
    val renewalIntervalMonths: Int? = null,
    val contractFindings: List<ContractExtraFinding> = emptyList(),
    val isPrivate: Boolean = false,
    val contractPdfPath: String? = null,
    val contractPdfName: String? = null
) {
    val startDate: LocalDate
        get() = runCatching { LocalDate.parse(startDateIso) }.getOrDefault(LocalDate.now())

    val schedule: CommitmentSchedule?
        get() = CommitmentSchedule.create(terms, startDate, renewalIntervalMonths)

    /**
     * Returns (deadline, referenceDate) from the SAME renewal cycle, preserving whether the
     * notice period is measured from renewal boundary or from last-day expiry (boundary - 1).
     */
    fun effectiveCancelCycle(asOf: LocalDate = LocalDate.now()): Pair<LocalDate, LocalDate>? {
        if (hasRenewalNoticeConflict) return null
        val sched = schedule ?: return null
        val boundaries = sched.upcomingRenewalBoundaries(count = 6, asOf = asOf)
        if (boundaries.isEmpty()) return null
        val notice = renewalNoticeDays
        if (notice == null) {
            val first = boundaries.first()
            return first to first
        }
        val pairs = boundaries.map { b ->
            val ref = if (renewalNoticeFromRenewalDate) b else b.minusDays(1)
            ref.minusDays(notice.toLong()) to ref
        }
        return pairs.firstOrNull { !it.first.isBefore(asOf) } ?: pairs.first()
    }

    /** Notice-adjusted cancellation deadline used consistently across Home bell, Subscriptions list, and Detail. */
    val effectiveCancelBy: LocalDate?
        get() = effectiveCancelBy(LocalDate.now())

    fun effectiveCancelBy(asOf: LocalDate): LocalDate? = effectiveCancelCycle(asOf)?.first
}

/**
 * Payment schedule computed strictly in integer paise using running-total tax allocation
 * so individual payments always sum exactly to Finance.commitmentCost(terms).total.
 */
class CommitmentSchedule private constructor(
    val terms: OfferTerms,
    val start: LocalDate,
    val renewalIntervalMonths: Int? = null
) {
    val period: BillingPeriod get() = terms.billingPeriod ?: BillingPeriod.MONTHLY

    val paymentCount: Int
        get() = when (period) {
            BillingPeriod.MONTHLY -> terms.minimumCommitmentMonths ?: 1
            BillingPeriod.YEARLY -> max(1, ceil((terms.minimumCommitmentMonths ?: 12).toDouble() / 12.0).toInt())
            BillingPeriod.ONE_TIME -> 1
        }

    fun dateOf(index: Int): LocalDate = when (period) {
        BillingPeriod.ONE_TIME -> start
        BillingPeriod.YEARLY -> start.plusYears(index.toLong())
        BillingPeriod.MONTHLY -> start.plusMonths(index.toLong())
    }

    /** Contractual initial term length in months (distinct from rounded installment count for e.g. 18-month annual plans). */
    val initialTermMonths: Long
        get() = terms.minimumCommitmentMonths?.takeIf { it > 0 }?.toLong() ?: when (period) {
            BillingPeriod.YEARLY -> paymentCount.toLong() * 12L
            BillingPeriod.MONTHLY -> paymentCount.toLong()
            BillingPeriod.ONE_TIME -> 0L
        }

    val endDate: LocalDate?
        get() = if (period == BillingPeriod.ONE_TIME || initialTermMonths <= 0L) null else start.plusMonths(initialTermMonths)

    private fun roundHalfUp(x: Double): Double =
        if (x >= 0.0) kotlin.math.floor(x + 0.5) else kotlin.math.ceil(x - 0.5)

    val amounts: List<Long>
        get() {
            val pricePaise = (terms.advertisedPrice ?: 0.0) * 100.0
            val introMonths = if (terms.introPrice != null) (terms.introMonths ?: 0) else 0
            val tax = terms.taxExcludedPercent ?: 0.0
            val base = (0 until paymentCount).map { idx ->
                if (period == BillingPeriod.MONTHLY && idx < introMonths && terms.introPrice != null) {
                    roundHalfUp(terms.introPrice * 100.0)
                } else {
                    roundHalfUp(pricePaise)
                }
            }
            val result = mutableListOf<Long>()
            var cumulative = 0.0
            var taxedBefore = 0.0
            for (amt in base) {
                cumulative += amt
                // Share exact Finance tax rounding (base + roundHalfUp(base * tax / 100)) so installment sum == reveal total.
                val taxedNow = cumulative + Finance.roundHalfUp(cumulative * tax / 100.0)
                result.add((taxedNow - taxedBefore).roundToLong())
                taxedBefore = taxedNow
            }
            return result
        }

    val totalPaise: Long get() = amounts.sum()

    fun paidCount(asOf: LocalDate = LocalDate.now()): Int =
        (0 until paymentCount).count { dateOf(it).isBefore(asOf) }

    fun paidSoFarPaise(asOf: LocalDate = LocalDate.now()): Long =
        amounts.take(paidCount(asOf)).sum()

    fun isFinished(asOf: LocalDate = LocalDate.now()): Boolean = paidCount(asOf) >= paymentCount

    data class Payment(val number: Int, val date: LocalDate, val paise: Long)

    fun nextPayment(asOf: LocalDate = LocalDate.now()): Payment? {
        val idx = paidCount(asOf)
        if (idx >= paymentCount) return null
        return Payment(number = idx + 1, date = dateOf(idx), paise = amounts[idx])
    }

    /**
     * Computes renewal boundary for 1-based [cycle] anchored to [start].
     * Cycle 1 is always the end of the initial commitment. Subsequent cycles use the verified
     * [renewalIntervalMonths] if explicitly stated in the contract, or the billing cadence ONLY
     * when the initial commitment is a single billing cycle (1-year YEARLY or 1-month MONTHLY).
     */
    fun renewalBoundaryForCycle(cycle: Long): LocalDate? {
        if (cycle <= 0L) return null
        if (cycle == 1L) return endDate
        if (period == BillingPeriod.ONE_TIME || initialTermMonths <= 0L) return null
        val explicitInterval = renewalIntervalMonths?.takeIf { it in 1..60 }?.toLong()
        if (explicitInterval != null) {
            return start.plusMonths(initialTermMonths + (cycle - 1L) * explicitInterval)
        }
        return when (period) {
            BillingPeriod.YEARLY -> if (initialTermMonths == 12L) start.plusMonths(initialTermMonths + (cycle - 1L) * 12L) else null
            BillingPeriod.MONTHLY -> if (initialTermMonths == 1L) start.plusMonths(cycle) else null
            BillingPeriod.ONE_TIME -> null
        }
    }

    val cancelBy: LocalDate?
        get() = cancelBy(LocalDate.now())

    fun cancelBy(asOf: LocalDate): LocalDate? =
        upcomingRenewalBoundaries(count = 1, asOf = asOf).firstOrNull()

    /** Upcoming confirmed renewal boundaries (1-based cycles anchored to [start]) on or after [asOf]. */
    fun upcomingRenewalBoundaries(count: Int = 3, asOf: LocalDate = LocalDate.now()): List<LocalDate> {
        if (terms.autoRenews != true || period == BillingPeriod.ONE_TIME) return emptyList()
        val out = mutableListOf<LocalDate>()
        var cycle = 1L
        while (out.size < count && cycle <= 120L) {
            val boundary = renewalBoundaryForCycle(cycle) ?: break
            if (!boundary.isBefore(asOf)) {
                out.add(boundary)
            }
            cycle++
        }
        return out
    }

    /** Last day of the current auto-renewing term (one day before the next renewal billing boundary). */
    val currentCycleExpiry: LocalDate?
        get() = cancelBy?.minusDays(1)

    fun isActive(asOf: LocalDate = LocalDate.now()): Boolean =
        terms.autoRenews == true || (endDate != null && asOf.isBefore(endDate)) || !isFinished(asOf)

    fun monthlyPaise(asOf: LocalDate = LocalDate.now()): Long? {
        if (asOf.isBefore(start) || !isActive(asOf)) return null
        val upcoming = nextPayment(asOf)?.paise
        if (upcoming != null) {
            return when (period) {
                BillingPeriod.MONTHLY -> upcoming
                BillingPeriod.YEARLY -> upcoming / 12L
                BillingPeriod.ONE_TIME -> null
            }
        }
        // Initial term finished on an auto-renewing plan: use verified post-promotion standard rate (never a ₹0 trial installment).
        val stdPrice = terms.advertisedPrice ?: return null
        val base = roundHalfUp(stdPrice * 100.0)
        val tax = terms.taxExcludedPercent ?: 0.0
        val postPromo = (base + Finance.roundHalfUp(base * tax / 100.0)).roundToLong()
        return when (period) {
            BillingPeriod.MONTHLY -> postPromo
            BillingPeriod.YEARLY -> postPromo / 12L
            BillingPeriod.ONE_TIME -> null
        }
    }

    fun elapsed(asOf: LocalDate = LocalDate.now()): Float {
        val end = endDate ?: return 1f
        val totalDays = ChronoUnit.DAYS.between(start, end).toDouble()
        if (totalDays <= 0) return 1f
        val passed = ChronoUnit.DAYS.between(start, asOf).toDouble()
        return (passed / totalDays).coerceIn(0.0, 1.0).toFloat()
    }

    companion object {
        fun create(terms: OfferTerms, start: LocalDate, renewalIntervalMonths: Int? = null): CommitmentSchedule? {
            if (start.year !in 1970..2100) return null
            if (Finance.commitmentCost(terms).total == null) return null
            if ((terms.minimumCommitmentMonths ?: 0) > Finance.MAX_COMMITMENT_MONTHS) return null
            return CommitmentSchedule(terms, start, renewalIntervalMonths)
        }
    }
}

object DayCount {
    fun days(to: LocalDate, from: LocalDate = LocalDate.now()): Long =
        ChronoUnit.DAYS.between(from, to)

    fun phrase(to: LocalDate, from: LocalDate = LocalDate.now()): String {
        val d = days(to, from)
        return when {
            d == 0L -> "today"
            d == 1L -> "tomorrow"
            d < 0L -> "${-d} day${if (d == -1L) "" else "s"} ago"
            else -> "$d days"
        }
    }
}
