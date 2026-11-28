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

    @Test
    fun `formatExpenseShareText formats amount in INR with category, note, and date`() {
        val expense = Expense(
            id = "e1",
            amountPaise = 35000L,
            category = ExpenseCategory.GROCERIES,
            dateIso = "2026-11-27",
            note = "Vegetables"
        )
        val text = ExpenseAnalytics.formatExpenseShareText(expense)
        assertTrue(text.contains("₹350"))
        assertTrue(text.contains("Groceries"))
        assertTrue(text.contains("Vegetables"))
        assertTrue(text.contains("27 Nov 2026"))

        val fractionalWithBlankNote = Expense(
            id = "e2",
            amountPaise = 125050L,
            category = ExpenseCategory.EATING_OUT,
            dateIso = "2026-11-27",
            note = "   "
        )
        val fractionalText = ExpenseAnalytics.formatExpenseShareText(fractionalWithBlankNote)
        assertTrue(fractionalText.contains("₹1,250.50"))
        assertTrue(fractionalText.contains("Eating out"))
    }

    @Test
    fun `formatDailySummaryShareText summarizes today and falls back to weekly summary when today is empty`() {
        val today = LocalDate.of(2026, 11, 27)
        val todayExpenses = listOf(
            Expense("e1", 35000L, ExpenseCategory.GROCERIES, "2026-11-27", "Vegetables"),
            Expense("e2", 90000L, ExpenseCategory.EATING_OUT, "2026-11-27", "Dinner"),
            Expense("e3", 50000L, ExpenseCategory.TRANSPORT, "2026-11-25", "Airport cab")
        )
        val daily = ExpenseAnalytics.formatDailySummaryShareText(todayExpenses, today)
        assertTrue(daily.contains("Today's spending summary"))
        assertTrue(daily.contains("₹1,250"))
        assertTrue(daily.contains("2 entries"))
        assertTrue(daily.contains("Vegetables"))
        assertTrue(daily.contains("Dinner"))
        assertTrue(!daily.contains("Airport cab"))

        val weekOnlyExpenses = listOf(
            Expense("e3", 50000L, ExpenseCategory.TRANSPORT, "2026-11-25", "Airport cab"),
            Expense("e4", 145000L, ExpenseCategory.GROCERIES, "2026-11-23", "Weekly market"),
            Expense("e5", 200000L, ExpenseCategory.OTHER, "2026-11-10", "Old bill")
        )
        val fallback = ExpenseAnalytics.formatDailySummaryShareText(weekOnlyExpenses, today)
        assertTrue(fallback.contains("This week's spending summary"))
        assertTrue(fallback.contains("₹1,950"))
        assertTrue(fallback.contains("2 entries"))
        assertTrue(fallback.contains("Weekly market"))
        assertTrue(fallback.contains("Airport cab"))
        assertTrue(!fallback.contains("Old bill"))
        assertTrue(fallback.indexOf("Weekly market") < fallback.indexOf("Airport cab"))

        val emptyFallback = ExpenseAnalytics.formatDailySummaryShareText(emptyList(), today)
        assertTrue(emptyFallback.contains("This week's spending summary"))
        assertTrue(emptyFallback.contains("₹0"))
    }
}
