package com.meya.truecost.domain

import com.meya.truecost.data.SampleData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class ContractAuditorAndAnalyticsTest {

    @Test
    fun `text chunker tracks 1-based page numbers and merges conflicts`() {
        val chunks = TextChunker.chunks(SampleData.fitZoneSampleContract.pages, maxWords = 40)
        assertTrue(chunks.isNotEmpty())
        assertEquals(1, chunks.first().firstPage)

        val conflicts = mutableListOf<TermField>()
        val first = OfferTerms(advertisedPrice = 999.0, evidence = listOf(TermEvidence("advertised_price", "₹999")))
        val second = OfferTerms(advertisedPrice = 1299.0, evidence = listOf(TermEvidence("advertised_price", "₹1299")))
        val merged = ContractAuditor.merge(second, first, conflicts)
        assertEquals(999.0, merged.advertisedPrice)
        assertTrue(conflicts.contains(TermField.ADVERTISED_PRICE))
    }

    @Test
    fun `sample expense dataset matches product blueprint totals exactly`() {
        val today = LocalDate.of(2026, 11, 27)
        val expenses = SampleData.initialExpenses(today)
        val insights = ExpenseAnalytics.buildInsights(expenses, today)

        assertEquals(1245000L, insights.totalLast4WeeksPaise) // ₹12,450
        assertEquals(18, insights.entryCount)
        assertEquals(380000L, ExpenseAnalytics.thisWeekTotalPaise(expenses, today)) // ₹3,800

        val groceries = insights.categories.first { it.category == ExpenseCategory.GROCERIES }
        assertEquals(520000L, groceries.totalPaise) // ₹5,200
        assertEquals(41.8, groceries.sharePercent, 0.05)

        val ask = ExpenseAnalytics.answerQuery("How much did I spend on groceries?", expenses, today)
        assertEquals(520000L, ask.totalPaise)
    }
}
