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

    fun forReveal(
        offerName: String,
        terms: OfferTerms,
        cost: CommitmentCost,
        language: MeyaLanguage = MeyaLanguage.ENGLISH
    ): String {
        val label = offerName.ifBlank {
            when (language) {
                MeyaLanguage.ENGLISH -> "This offer"
                MeyaLanguage.TAMIL -> "இந்த சலுகை"
                MeyaLanguage.TELUGU -> "ఈ ఆఫర్"
                MeyaLanguage.HINDI -> "यह ऑफ़र"
                MeyaLanguage.KANNADA -> "ಈ ಆಫರ್"
            }
        }
        val total = cost.total
        if (total == null) {
            val missing = cost.missing.joinToString(", ").ifBlank { "required terms" }
            return when (language) {
                MeyaLanguage.ENGLISH -> "$label needs your input before Meya can calculate the real cost. Missing: $missing."
                MeyaLanguage.TAMIL -> "$label உண்மையான செலவை கணக்கிட உங்கள் விவரம் தேவை. விடுபட்டவை: $missing."
                MeyaLanguage.TELUGU -> "$label అసలు ఖర్చు లెక్కించడానికి మీ వివరాలు కావాలి. లోపించినవి: $missing."
                MeyaLanguage.HINDI -> "$label की असली कीमत निकालने के लिए आपकी जानकारी चाहिए। बाकी विवरण: $missing।"
                MeyaLanguage.KANNADA -> "$label ನಿಜವಾದ ವೆಚ್ಚ ಲೆಕ್ಕಹಾಕಲು ನಿಮ್ಮ ವಿವರ ಬೇಕು. ಕೊರತೆಯಿರುವುದು: $missing."
            }
        }

        val totalStr = Finance.formatINR(total)
        val taxPct = terms.taxExcludedPercent?.let(Finance::plain)
        val feeStr = terms.cancellationFee?.takeIf { it > 0.0 }?.let(Finance::plain)
        val isMultiMonth = cost.months > 0 && terms.billingPeriod != BillingPeriod.ONE_TIME

        return when (language) {
            MeyaLanguage.ENGLISH -> buildString {
                append("$label ")
                terms.advertisedPrice?.let { adv ->
                    val period = terms.billingPeriod?.wireName?.replace('_', ' ') ?: "period"
                    append("is advertised at ${Finance.plain(adv)} rupees $period. ")
                }
                if (isMultiMonth) {
                    append("Over the ${cost.months}-month commitment, the real cost is $totalStr")
                } else {
                    append("The real cost is $totalStr")
                }
                if (cost.taxUnknown) {
                    append(" before tax, because tax is not stated in the offer. ")
                } else if (cost.tax > 0L && taxPct != null) {
                    append(", including $taxPct% tax. ")
                } else {
                    append(". ")
                }
                feeStr?.let { fee ->
                    append("Watch out: cancelling early adds a $fee rupee cancellation fee, which is not included in that total. ")
                }
                if (terms.autoRenews == true) {
                    append("This plan renews automatically unless cancelled in time.")
                }
            }.trim()

            MeyaLanguage.TAMIL -> buildString {
                if (isMultiMonth) {
                    append("$label: ${cost.months} மாத ஒப்பந்தத்தின் மொத்த உண்மையான செலவு $totalStr")
                } else {
                    append("$label மொத்த உண்மையான செலவு $totalStr")
                }
                if (cost.taxUnknown) {
                    append(" (வரி குறிப்பிடப்படவில்லை, வரிக்கு முன்). ")
                } else if (cost.tax > 0L && taxPct != null) {
                    append(", இதில் $taxPct% வரி அடங்கும். ")
                } else {
                    append(". ")
                }
                feeStr?.let { fee ->
                    append("கவனிக்கவும்: முன்கூட்டியே ரத்து செய்தால் கூடுதலாக ₹$fee ரத்து கட்டணம் உண்டு. ")
                }
                if (terms.autoRenews == true) {
                    append("நேரத்திற்குள் ரத்து செய்யாவிட்டால் இந்தத் திட்டம் தானாக புதுப்பிக்கப்படும்.")
                }
            }.trim()

            MeyaLanguage.TELUGU -> buildString {
                if (isMultiMonth) {
                    append("$label: ${cost.months} నెలల ఒప్పందానికి అసలు మొత్తం ఖర్చు $totalStr")
                } else {
                    append("$label అసలు మొత్తం ఖర్చు $totalStr")
                }
                if (cost.taxUnknown) {
                    append(" (పన్ను పేర్కొనబడలేదు, పన్నుకు ముందు). ")
                } else if (cost.tax > 0L && taxPct != null) {
                    append(", ఇందులో $taxPct% పన్ను కలిపి ఉంది. ")
                } else {
                    append(". ")
                }
                feeStr?.let { fee ->
                    append("గమనిక: ముందుగా రద్దు చేస్తే అదనంగా ₹$fee రద్దు రుసుము ఉంటుంది. ")
                }
                if (terms.autoRenews == true) {
                    append("సమయానికి రద్దు చేయకపోతే ఈ ప్లాన్ ఆటోమేటిక్‌గా రెన్యూ అవుతుంది.")
                }
            }.trim()

            MeyaLanguage.HINDI -> buildString {
                if (isMultiMonth) {
                    append("$label: ${cost.months} महीने की अवधि के लिए असली कुल खर्च $totalStr है")
                } else {
                    append("$label का असली कुल खर्च $totalStr है")
                }
                if (cost.taxUnknown) {
                    append(" (टैक्स से पहले, क्योंकि टैक्स नहीं बताया गया है)। ")
                } else if (cost.tax > 0L && taxPct != null) {
                    append(", जिसमें $taxPct% टैक्स शामिल है। ")
                } else {
                    append("। ")
                }
                feeStr?.let { fee ->
                    append("ध्यान दें: समय से पहले रद्द करने पर ₹$fee का अलग कैंसलेशन शुल्क लगेगा। ")
                }
                if (terms.autoRenews == true) {
                    append("समय पर रद्द न करने पर यह प्लान अपने-आप रिन्यू हो जाएगा।")
                }
            }.trim()

            MeyaLanguage.KANNADA -> buildString {
                if (isMultiMonth) {
                    append("$label: ${cost.months} ತಿಂಗಳ ಒಪ್ಪಂದದ ನಿಜವಾದ ಒಟ್ಟು ವೆಚ್ಚ $totalStr")
                } else {
                    append("$label ನಿಜವಾದ ಒಟ್ಟು ವೆಚ್ಚ $totalStr")
                }
                if (cost.taxUnknown) {
                    append(" (ತೆರಿಗೆ ಉಲ್ಲೇಖಿಸಿಲ್ಲ, ತೆರಿಗೆಗಿಂತ ಮೊದಲು). ")
                } else if (cost.tax > 0L && taxPct != null) {
                    append(", ಇದರಲ್ಲಿ $taxPct% ತೆರಿಗೆ ಸೇರಿದೆ. ")
                } else {
                    append(". ")
                }
                feeStr?.let { fee ->
                    append("ಗಮನಿಸಿ: ಮುಂಚಿತವಾಗಿ ರದ್ದುಗೊಳಿಸಿದರೆ ಹೆಚ್ಚುವರಿ ₹$fee ರದ್ದತಿ ಶುಲ್ಕವಿರುತ್ತದೆ. ")
                }
                if (terms.autoRenews == true) {
                    append("ಸಮಯಕ್ಕೆ ರದ್ದುಗೊಳಿಸದಿದ್ದರೆ ಈ ಯೋಜನೆ ಸ್ವಯಂಚಾಲಿತವಾಗಿ ನವೀಕರಣಗೊಳ್ಳುತ್ತದೆ.")
                }
            }.trim()
        }
    }

    fun forAskMeya(answer: AskMeyaAnswer, language: MeyaLanguage = MeyaLanguage.ENGLISH): String {
        val totalStr = Finance.formatINR(answer.totalPaise, alwaysShowPaise = false)
        return when (language) {
            MeyaLanguage.ENGLISH -> {
                val shareClause = answer.sharePercent?.let { ", which is $it percent of your spending" }.orEmpty()
                "Over the last four weeks, your total is $totalStr across ${answer.matchingCount} confirmed entries$shareClause."
            }
            MeyaLanguage.TAMIL -> {
                val shareClause = answer.sharePercent?.let { ", இது உங்கள் மொத்த செலவில் $it சதவீதம்" }.orEmpty()
                "கடந்த நான்கு வாரங்களில், ${answer.matchingCount} பதிவுகளில் உங்கள் மொத்த செலவு $totalStr$shareClause."
            }
            MeyaLanguage.TELUGU -> {
                val shareClause = answer.sharePercent?.let { ", ఇది మీ మొత్తం ఖర్చులో $it శాతం" }.orEmpty()
                "గత నాలుగు వారాలలో, ${answer.matchingCount} నమోదులలో మీ మొత్తం ఖర్చు $totalStr$shareClause."
            }
            MeyaLanguage.HINDI -> {
                val shareClause = answer.sharePercent?.let { ", जो आपके कुल खर्च का $it प्रतिशत है" }.orEmpty()
                "पिछले चार हफ्तों में ${answer.matchingCount} दर्ज खर्चों का कुल योग $totalStr है$shareClause।"
            }
            MeyaLanguage.KANNADA -> {
                val shareClause = answer.sharePercent?.let { ", ಇದು ನಿಮ್ಮ ಒಟ್ಟು ವೆಚ್ಚದ $it ಶೇಕಡಾ" }.orEmpty()
                "ಕಳೆದ ನಾಲ್ಕು ವಾರಗಳಲ್ಲಿ, ${answer.matchingCount} ದಾಖಲೆಗಳಲ್ಲಿ ನಿಮ್ಮ ಒಟ್ಟು ವೆಚ್ಚ $totalStr$shareClause."
            }
        }
    }

    fun forAuditResults(result: AuditResult, language: MeyaLanguage = MeyaLanguage.ENGLISH): String = buildString {
        // Use a generic document label so customer names embedded in a PDF filename never leave the phone for TTS.
        val isStandalone = result.linkedOfferSummary == null
        val count = if (isStandalone) result.findings.size else result.newCount
        val topFindings = if (isStandalone) result.findings.take(3) else result.findings.filter { it.isNewInformation }.take(3)

        when (language) {
            MeyaLanguage.ENGLISH -> {
                if (count == 0) {
                    append(
                        if (isStandalone) "Meya finished auditing this contract and found no structured financial terms. "
                        else "Meya finished auditing this contract and found no extra terms beyond the scanned ad. "
                    )
                } else {
                    append(
                        if (isStandalone) "In this contract, Meya found $count contract term${if (count == 1) "" else "s"}. "
                        else "In this contract, Meya found $count term${if (count == 1) "" else "s"} not in the ad. "
                    )
                    topFindings.forEach { f ->
                        val pg = f.page?.let { " on page $it" }.orEmpty()
                        append("${f.title}$pg. ")
                    }
                }
                if (result.isIncomplete) {
                    append("Note that ${result.failedChunks} section${if (result.failedChunks == 1) "" else "s"} could not be audited. ")
                }
                if (result.conflicts.isNotEmpty()) {
                    append("Some clauses contradicted each other, so please review the original PDF.")
                }
            }
            MeyaLanguage.TAMIL -> {
                if (count == 0) {
                    append("இந்த ஒப்பந்தத்தில் கூடுதல் கட்டண விதிகள் எதுவும் இல்லை. ")
                } else {
                    append("இந்த ஒப்பந்தத்தில் மேயா $count முக்கிய நிபந்தனைகளைக் கண்டறிந்துள்ளது. ")
                    topFindings.forEach { f ->
                        val pg = f.page?.let { " (பக்கம் $it)" }.orEmpty()
                        append("${f.title}$pg. ")
                    }
                }
                if (result.isIncomplete) append("${result.failedChunks} பகுதிகள் ஆய்வு செய்யப்படவில்லை. ")
                if (result.conflicts.isNotEmpty()) append("சில விதிகள் முரண்படுகின்றன; அசல் பிடிஎஃப்பை சரிபார்க்கவும்.")
            }
            MeyaLanguage.TELUGU -> {
                if (count == 0) {
                    append("ఈ ఒప్పందంలో అదనపు ఆర్థిక నిబంధనలు ఏవీ కనిపించలేదు. ")
                } else {
                    append("ఈ ఒప్పందంలో మేయా $count ముఖ్యమైన నిబంధనలను గుర్తించింది. ")
                    topFindings.forEach { f ->
                        val pg = f.page?.let { " (పేజీ $it)" }.orEmpty()
                        append("${f.title}$pg. ")
                    }
                }
                if (result.isIncomplete) append("${result.failedChunks} విభాగాలు తనిఖీ కాలేదు. ")
                if (result.conflicts.isNotEmpty()) append("కొన్ని నిబంధనలు విరుద్ధంగా ఉన్నాయి; అసలు పీడీఎఫ్‌ను పరిశీలించండి.")
            }
            MeyaLanguage.HINDI -> {
                if (count == 0) {
                    append("इस अनुबंध में कोई अतिरिक्त वित्तीय शर्त नहीं मिली। ")
                } else {
                    append("इस अनुबंध में मेया को $count महत्वपूर्ण शर्तें मिलीं। ")
                    topFindings.forEach { f ->
                        val pg = f.page?.let { " (पेज $it)" }.orEmpty()
                        append("${f.title}$pg। ")
                    }
                }
                if (result.isIncomplete) append("${result.failedChunks} भागों की जांच नहीं हो सकी। ")
                if (result.conflicts.isNotEmpty()) append("कुछ शर्तें आपस में टकराती हैं; कृपया मूल पीडीएफ जांचें।")
            }
            MeyaLanguage.KANNADA -> {
                if (count == 0) {
                    append("ಈ ಒಪ್ಪಂದದಲ್ಲಿ ಯಾವುದೇ ಹೆಚ್ಚುವರಿ ಹಣಕಾಸು ಷರತ್ತುಗಳು ಕಂಡುಬಂದಿಲ್ಲ. ")
                } else {
                    append("ಈ ಒಪ್ಪಂದದಲ್ಲಿ ಮೇಯಾ $count ಪ್ರಮುಖ ಷರತ್ತುಗಳನ್ನು ಗುರುತಿಸಿದೆ. ")
                    topFindings.forEach { f ->
                        val pg = f.page?.let { " (ಪುಟ $it)" }.orEmpty()
                        append("${f.title}$pg. ")
                    }
                }
                if (result.isIncomplete) append("${result.failedChunks} ವಿಭಾಗಗಳನ್ನು ಪರಿಶೀಲಿಸಲು ಸಾಧ್ಯವಾಗಲಿಲ್ಲ. ")
                if (result.conflicts.isNotEmpty()) append("ಕೆಲವು ಷರತ್ತುಗಳು ಪರಸ್ಪರ ವಿರುದ್ಧವಾಗಿವೆ; ಮೂಲ ಪಿಡಿಎಫ್ ಪರಿಶೀಲಿಸಿ.")
            }
        }
    }.trim()
}
