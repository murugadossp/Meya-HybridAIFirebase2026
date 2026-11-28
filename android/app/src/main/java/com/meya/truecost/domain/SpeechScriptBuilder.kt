package com.meya.truecost.domain

import kotlinx.serialization.Serializable

@Serializable
enum class MeyaVoice(val voiceName: String, val tagline: String) {
    AOEDE("Aoede", "Warm & calm"),
    PUCK("Puck", "Upbeat & friendly"),
    KORE("Kore", "Clear & balanced"),
    FENRIR("Fenrir", "Deep & steady"),
    CHARON("Charon", "Composed & formal")
}

@Serializable
enum class MeyaLanguage(
    val bcp47: String,
    val isoLang: String,
    val displayName: String,
    val nativeLabel: String
) {
    ENGLISH("en-IN", "en", "English", "English"),
    TAMIL("ta-IN", "ta", "Tamil", "தமிழ்"),
    TELUGU("te-IN", "te", "Telugu", "తెలుగు"),
    HINDI("hi-IN", "hi", "Hindi", "हिन्दी"),
    KANNADA("kn-IN", "kn", "Kannada", "ಕನ್ನಡ")
}

/**
 * Builds deterministic spoken scripts strictly from Kotlin-calculated totals and confirmed terms.
 * The TTS model never performs arithmetic and never receives raw personal info.
 */
object SpeechScriptBuilder {

    fun withDirectorCue(plainScript: String, language: MeyaLanguage = MeyaLanguage.ENGLISH): String = buildString {
        appendLine("[Audio Profile: Warm, calm, clear financial companion]")
        if (language == MeyaLanguage.ENGLISH) {
            appendLine("[Director's Note: Speak clearly at a natural pace, pausing slightly before rupee amounts.]")
        } else {
            appendLine("[Director's Note: Speak naturally in ${language.displayName} (${language.bcp47}) at a calm pace. Translate the phrasing naturally into ${language.displayName}, while keeping every rupee amount, percentage, and page number exact without recalculating.]")
        }
        appendLine()
        append(plainScript.trim())
    }

    fun forReveal(offerName: String, terms: OfferTerms, cost: CommitmentCost): String {
        val label = offerName.ifBlank { "This offer" }
        val total = cost.total
        if (total == null) {
            val missing = cost.missing.joinToString(", ").ifBlank { "required terms" }
            return "$label needs your input before Meya can calculate the real cost. Missing: $missing."
        }

        return buildString {
            append("$label ")
            terms.advertisedPrice?.let { adv ->
                val period = terms.billingPeriod?.wireName?.replace('_', ' ') ?: "period"
                append("is advertised at ${Finance.plain(adv)} rupees $period. ")
            }
            val totalStr = Finance.formatINR(total)
            if (cost.months > 0 && terms.billingPeriod != BillingPeriod.ONE_TIME) {
                append("Over the ${cost.months}-month commitment, the real cost is $totalStr")
            } else {
                append("The real cost is $totalStr")
            }
            if (cost.taxUnknown) {
                append(" before tax, because tax is not stated in the offer. ")
            } else if (cost.tax > 0L && terms.taxExcludedPercent != null) {
                append(", including ${Finance.plain(terms.taxExcludedPercent)}% tax. ")
            } else {
                append(". ")
            }

            terms.cancellationFee?.takeIf { it > 0.0 }?.let { fee ->
                append("Watch out: cancelling early adds a ${Finance.plain(fee)} rupee cancellation fee, which is not included in that total. ")
            }
            if (terms.autoRenews == true) {
                append("This plan renews automatically unless cancelled in time.")
            }
        }.trim()
    }

    fun forAskMeya(answer: AskMeyaAnswer): String {
        val totalStr = Finance.formatINR(answer.totalPaise, alwaysShowPaise = false)
        val shareClause = answer.sharePercent?.let { ", which is $it percent of your spending" }.orEmpty()
        return "Over the last four weeks, your total is $totalStr across ${answer.matchingCount} confirmed entries$shareClause."
    }

    fun forAuditResults(result: AuditResult): String = buildString {
        // Use a generic document label so customer names embedded in a PDF filename never leave the phone for TTS.
        val isStandalone = result.linkedOfferSummary == null
        if (isStandalone) {
            val count = result.findings.size
            if (count == 0) {
                append("Meya finished auditing this contract and found no structured financial terms. ")
            } else {
                append("In this contract, Meya found $count contract term${if (count == 1) "" else "s"}. ")
                result.findings.take(3).forEach { f ->
                    val pg = f.page?.let { " on page $it" }.orEmpty()
                    append("${f.title}$pg. ")
                }
            }
        } else {
            val newCount = result.newCount
            if (newCount == 0) {
                append("Meya finished auditing this contract and found no extra terms beyond the scanned ad. ")
            } else {
                append("In this contract, Meya found $newCount term${if (newCount == 1) "" else "s"} not in the ad. ")
                result.findings.filter { it.isNewInformation }.take(3).forEach { f ->
                    val pg = f.page?.let { " on page $it" }.orEmpty()
                    append("${f.title}$pg. ")
                }
            }
        }
        if (result.isIncomplete) {
            append("Note that ${result.failedChunks} section${if (result.failedChunks == 1) "" else "s"} could not be audited. ")
        }
        if (result.conflicts.isNotEmpty()) {
            append("Some clauses contradicted each other, so please review the original PDF.")
        }
    }.trim()
}
