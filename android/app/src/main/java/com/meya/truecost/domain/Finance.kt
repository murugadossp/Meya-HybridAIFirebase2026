package com.meya.truecost.domain

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong

data class CommitmentCost(
    val total: Long? = null,
    val base: Long = 0L,
    val tax: Long = 0L,
    val months: Int = 0,
    val years: Int = 0,
    val introMonths: Int = 0,
    val taxUnknown: Boolean = false,
    val conditionalFee: Long? = null,
    val missing: List<String> = emptyList()
)

data class EvidenceMatch(
    val evidence: TermEvidence,
    val matched: Boolean
)

/**
 * Port of ios/TrueCost/Services/Finance.swift & web/src/finance.js.
 * Money is calculated strictly in integer paise so totals never pick up floating-point rounding drift.
 */
object Finance {
    private const val MAX_SAFE: Double = 9_007_199_254_740_991.0
    const val MAX_COMMITMENT_MONTHS: Int = 600 // 50-year ceiling prevents runaway schedules

    internal fun roundHalfUp(x: Double): Double =
        if (x >= 0.0) kotlin.math.floor(x + 0.5) else kotlin.math.ceil(x - 0.5)

    private fun paise(rupees: Double): Double = roundHalfUp(rupees * 100.0)

    fun commitmentCost(t: OfferTerms): CommitmentCost {
        val missing = mutableListOf<String>()
        if (t.advertisedPrice == null) missing.add("price")
        val amounts = listOf(t.advertisedPrice, t.introPrice, t.cancellationFee)
        if (amounts.any { it != null && (!it.isFinite() || it < 0.0) }) missing.add("valid amounts")
        if (t.taxExcludedPercent != null && (!t.taxExcludedPercent.isFinite() || t.taxExcludedPercent < 0.0)) {
            missing.add("valid tax rate")
        }
        if (t.billingPeriod == null) missing.add("billing period")
        when (val currency = t.currency) {
            null -> missing.add("currency")
            Currency.INR -> Unit
            else -> missing.add("rupee total (offer is in ${currency.wireName})")
        }
        if (missing.isNotEmpty()) return CommitmentCost(total = null, missing = missing)

        val period = t.billingPeriod!!
        val price = t.advertisedPrice!!

        val months = t.minimumCommitmentMonths ?: 0
        if (period != BillingPeriod.ONE_TIME && months < 1) {
            return CommitmentCost(total = null, missing = listOf("commitment length"))
        }
        if (months > MAX_COMMITMENT_MONTHS) {
            return CommitmentCost(total = null, missing = listOf("realistic commitment length (max $MAX_COMMITMENT_MONTHS months)"))
        }
        if (t.introPrice != null && (t.introMonths == null || t.introMonths < 0)) {
            return CommitmentCost(total = null, missing = listOf("intro period"))
        }
        if (t.introPrice == null && t.introMonths != null && t.introMonths > 0) {
            return CommitmentCost(total = null, missing = listOf("intro price"))
        }

        var years = 0
        var introMonths = 0
        val base: Double = when (period) {
            BillingPeriod.ONE_TIME -> paise(price)
            BillingPeriod.YEARLY -> {
                years = max(1, ceil(months.toDouble() / 12.0).toInt())
                paise(price) * years.toDouble()
            }
            BillingPeriod.MONTHLY -> {
                if (t.introPrice != null && t.introMonths != null) {
                    introMonths = max(0, min(t.introMonths, months))
                    paise(t.introPrice) * introMonths.toDouble() + paise(price) * (months - introMonths).toDouble()
                } else {
                    paise(price) * months.toDouble()
                }
            }
        }

        val taxPercent = t.taxExcludedPercent ?: 0.0
        val tax = roundHalfUp(base * taxPercent / 100.0)
        val fee = t.cancellationFee?.let(::paise)

        val checks = listOf(base, tax, base + tax, fee ?: 0.0)
        if (!checks.all { it.isFinite() && abs(it) <= MAX_SAFE }) {
            return CommitmentCost(total = null, missing = listOf("amount too large"))
        }

        return CommitmentCost(
            total = (base + tax).roundToLong(),
            base = base.roundToLong(),
            tax = tax.roundToLong(),
            months = months,
            years = years,
            introMonths = introMonths,
            taxUnknown = t.taxExcludedPercent == null,
            conditionalFee = fee?.roundToLong(),
            missing = emptyList()
        )
    }

    fun earlyCancelCost(t: OfferTerms, afterMonths: Int): Long? {
        val price = t.advertisedPrice ?: return null
        val fee = t.cancellationFee ?: return null
        if (t.billingPeriod != BillingPeriod.MONTHLY || t.currency != Currency.INR ||
            afterMonths < 1 || price < 0.0 || fee < 0.0
        ) return null

        val introMonths = if (t.introPrice != null) max(0, min(t.introMonths ?: 0, afterMonths)) else 0
        val introPaise = (t.introPrice?.let(::paise) ?: 0.0) * introMonths.toDouble()
        val base = introPaise + paise(price) * (afterMonths - introMonths).toDouble()
        val tax = roundHalfUp(base * (t.taxExcludedPercent ?: 0.0) / 100.0)
        val total = base + tax + paise(fee)
        return if (total.isFinite() && total <= MAX_SAFE) total.roundToLong() else null
    }

    fun earlyCancelText(t: OfferTerms, afterMonths: Int): String {
        val price = "₹${plain(t.advertisedPrice ?: 0.0)}"
        val introMonths = if (t.introPrice != null) max(0, min(t.introMonths ?: 0, afterMonths)) else 0
        val sum = buildString {
            if (introMonths > 0 && t.introPrice != null) {
                append("$introMonths × ₹${plain(t.introPrice)} intro")
                if (afterMonths > introMonths) append(" + ${afterMonths - introMonths} × $price")
            } else {
                append("$afterMonths × $price")
            }
            when (val tax = t.taxExcludedPercent) {
                null -> append(" (tax not stated)")
                else -> if (tax > 0.0) append(" + ${plain(tax)}% tax")
            }
            if ((t.cancellationFee ?: 0.0) > 0.0) append(" + the cancellation fee")
        }
        val hasFee = (t.cancellationFee ?: 0.0) > 0.0
        return buildString {
            append("Illustrative: $sum.")
            if (!hasFee) append(" The offer says there is no cancellation fee.")
            append(
                if (hasFee) " Assumes no remaining payments are owed and no tax on the fee."
                else " Assumes no remaining payments are owed."
            )
        }
    }

    /** Formats integer paise in Indian numbering format, e.g. 1414584 -> "₹14,145.84" or 35000 -> "₹350". */
    fun formatINR(paise: Long, alwaysShowPaise: Boolean = true): String {
        val negative = paise < 0
        val absPaise = abs(paise)
        val rupees = absPaise / 100L
        val remPaise = absPaise % 100L
        val grouped = formatIndianInteger(rupees)
        val prefix = if (negative) "-₹" else "₹"
        return if (!alwaysShowPaise && remPaise == 0L) {
            "$prefix$grouped"
        } else {
            "$prefix$grouped.${remPaise.toString().padStart(2, '0')}"
        }
    }

    private fun formatIndianInteger(value: Long): String {
        val s = value.toString()
        if (s.length <= 3) return s
        val lastThree = s.takeLast(3)
        val rest = s.dropLast(3)
        val sb = StringBuilder()
        var count = 0
        for (i in rest.length - 1 downTo 0) {
            if (count > 0 && count % 2 == 0) sb.append(',')
            sb.append(rest[i])
            count++
        }
        return "${sb.reverse()},$lastThree"
    }

    fun breakdownText(t: OfferTerms, c: CommitmentCost): String {
        if (c.total == null || t.advertisedPrice == null) return ""
        val price = "₹${plain(t.advertisedPrice)}"
        val equation = when (t.billingPeriod) {
            BillingPeriod.ONE_TIME -> "$price one-time = ${formatINR(c.base)}"
            BillingPeriod.YEARLY -> "${c.years} × $price per year = ${formatINR(c.base)}"
            else -> {
                if (c.introMonths > 0 && t.introPrice != null) {
                    "${c.introMonths} × ₹${plain(t.introPrice)} intro + ${c.months - c.introMonths} × $price = ${formatINR(c.base)}"
                } else {
                    "${c.months} × $price = ${formatINR(c.base)}"
                }
            }
        }
        if (c.taxUnknown) return equation
        return "$equation + ${plain(t.taxExcludedPercent ?: 0.0)}% tax (${formatINR(c.tax)})"
    }

    fun plain(value: Double): String {
        return if (value == kotlin.math.round(value) && abs(value) < 1e15) {
            value.roundToLong().toString()
        } else {
            value.toString()
        }
    }

    fun matchEvidence(sourceText: String, evidence: List<TermEvidence>): List<EvidenceMatch> {
        val source = normalise(sourceText)
        return evidence.map { item ->
            val quote = normalise(item.quote)
            EvidenceMatch(item, quote.isNotEmpty() && source.contains(quote))
        }
    }

    fun normalise(text: String): String =
        text.lowercase()
            .trim()
            .split(Regex("\\s+"))
            .filter { it.isNotEmpty() }
            .joinToString(" ")
}
