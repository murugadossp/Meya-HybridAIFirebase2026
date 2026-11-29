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
    val contractFindings: List<ContractExtraFinding> = emptyList(),
    val isPrivate: Boolean = false
) {
    val startDate: LocalDate
        get() = runCatching { LocalDate.parse(startDateIso) }.getOrDefault(LocalDate.now())

    val schedule: CommitmentSchedule?
        get() = CommitmentSchedule.create(terms, startDate)

    /** Notice-adjusted cancellation deadline used consistently across Home bell, Subscriptions list, and Detail. */
    val effectiveCancelBy: LocalDate?
        get() {
            val sched = schedule ?: return null
            val renewalBoundary = sched.cancelBy ?: return null
            val notice = renewalNoticeDays ?: return renewalBoundary
            // Notice periods are relative to expiry (last day of the term = day before next renewal boundary).
            val expiry = sched.currentCycleExpiry ?: renewalBoundary.minusDays(1)
            return expiry.minusDays(notice.toLong())
        }
}

/**
 * Payment schedule computed strictly in integer paise using running-total tax allocation
 * so individual payments always sum exactly to Finance.commitmentCost(terms).total.
 */
class CommitmentSchedule private constructor(
    val terms: OfferTerms,
    val start: LocalDate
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

    val endDate: LocalDate?
        get() = if (period == BillingPeriod.ONE_TIME) null else dateOf(paymentCount)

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

    val cancelBy: LocalDate?
        get() {
            if (terms.autoRenews != true) return null
            val baseEnd = endDate ?: return null
            val today = LocalDate.now()
            if (!baseEnd.isBefore(today)) return baseEnd
            // Advance auto-renewing deadline by the commitment cadence so expired initial terms still show the current cycle deadline.
            var next = baseEnd
            var guard = 0
            while (next.isBefore(today) && guard < 120) {
                next = when (period) {
                    BillingPeriod.YEARLY -> next.plusYears(1)
                    BillingPeriod.MONTHLY -> next.plusMonths(paymentCount.toLong().coerceAtLeast(1L))
                    BillingPeriod.ONE_TIME -> return null
                }
                guard++
            }
            return if (!next.isBefore(today)) next else null
        }

    /** Last day of the current auto-renewing term (one day before the next renewal billing boundary). */
    val currentCycleExpiry: LocalDate?
        get() = cancelBy?.minusDays(1)

    fun isActive(asOf: LocalDate = LocalDate.now()): Boolean =
        terms.autoRenews == true || (endDate != null && asOf.isBefore(endDate)) || !isFinished(asOf)

    fun monthlyPaise(asOf: LocalDate = LocalDate.now()): Long? {
        if (!isActive(asOf)) return null
        return when (period) {
            BillingPeriod.MONTHLY -> nextPayment(asOf)?.paise ?: amounts.lastOrNull()
            BillingPeriod.YEARLY -> (nextPayment(asOf)?.paise ?: amounts.lastOrNull())?.div(12L)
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
        fun create(terms: OfferTerms, start: LocalDate): CommitmentSchedule? {
            if (start.year !in 1970..2100) return null
            if (Finance.commitmentCost(terms).total == null) return null
            if ((terms.minimumCommitmentMonths ?: 0) > Finance.MAX_COMMITMENT_MONTHS) return null
            return CommitmentSchedule(terms, start)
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
