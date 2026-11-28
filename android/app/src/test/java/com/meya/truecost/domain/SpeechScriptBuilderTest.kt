package com.meya.truecost.domain

import org.junit.Assert.assertTrue
import org.junit.Test

class SpeechScriptBuilderTest {

    @Test
    fun `reveal script includes exact paise total tax and cancellation fee`() {
        val terms = OfferTerms(
            currency = Currency.INR,
            advertisedPrice = 999.0,
            billingPeriod = BillingPeriod.MONTHLY,
            minimumCommitmentMonths = 12,
            taxExcludedPercent = 18.0,
            cancellationFee = 2000.0
        )
        val cost = Finance.commitmentCost(terms)
        val script = SpeechScriptBuilder.forReveal("FitZone Gym", terms, cost)

        assertTrue(script.contains("₹14,145.84"))
        assertTrue(script.contains("18% tax"))
        assertTrue(script.contains("2000 rupee cancellation fee"))
    }

    @Test
    fun `reveal script states before tax caveat when tax is unknown`() {
        val terms = OfferTerms(
            currency = Currency.INR,
            advertisedPrice = 500.0,
            billingPeriod = BillingPeriod.MONTHLY,
            minimumCommitmentMonths = 6,
            taxExcludedPercent = null
        )
        val cost = Finance.commitmentCost(terms)
        val script = SpeechScriptBuilder.forReveal("Club Plan", terms, cost)

        assertTrue(script.contains("₹3,000.00"))
        assertTrue(script.contains("before tax"))
    }

    @Test
    fun `ask meya script speaks exact total and category share`() {
        val answer = AskMeyaAnswer(
            query = "How much on groceries?",
            headline = "GROCERIES · LAST 4 WEEKS",
            totalPaise = 520000L,
            matchingCount = 7,
            sharePercent = 41.8,
            explanation = "Added up by Meya",
            source = InferenceSourceKind.ON_DEVICE
        )
        val script = SpeechScriptBuilder.forAskMeya(answer)
        assertTrue(script.contains("₹5,200"))
        assertTrue(script.contains("41.8 percent"))
    }

    @Test
    fun `director cue includes target Indian language code when non-English selected`() {
        val tamilCue = SpeechScriptBuilder.withDirectorCue("Total is ₹5,200.", MeyaLanguage.TAMIL)
        assertTrue(tamilCue.contains("Tamil"))
        assertTrue(tamilCue.contains("ta-IN"))
        assertTrue(tamilCue.contains("₹5,200"))
    }

    @Test
    fun `native Indian language templates preserve exact rupee totals for offline and cloud TTS`() {
        val answer = AskMeyaAnswer(
            query = "groceries",
            headline = "GROCERIES",
            totalPaise = 520000L,
            matchingCount = 7,
            sharePercent = 41.8,
            explanation = "Added up",
            source = InferenceSourceKind.ON_DEVICE
        )
        for (lang in listOf(MeyaLanguage.TAMIL, MeyaLanguage.TELUGU, MeyaLanguage.HINDI, MeyaLanguage.KANNADA)) {
            val script = SpeechScriptBuilder.forAskMeya(answer, lang)
            assertTrue("Missing total for $lang", script.contains("₹5,200"))
            assertTrue("Missing share for $lang", script.contains("41.8"))
        }
    }
}
