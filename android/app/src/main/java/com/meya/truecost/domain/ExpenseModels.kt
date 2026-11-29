package com.meya.truecost.domain

import kotlinx.serialization.Serializable
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

@Serializable
enum class ExpenseCategory(val label: String) {
    GROCERIES("Groceries"),
    TRANSPORT("Transport"),
    EATING_OUT("Eating out"),
    OTHER("Other");

    companion object {
        fun fromString(raw: String?): ExpenseCategory {
            val norm = raw?.trim()?.lowercase().orEmpty()
            return when {
                norm.contains("grocer") || norm.contains("veg") || norm.contains("mart") || norm.contains("milk") -> GROCERIES
                norm.contains("trans") || norm.contains("taxi") || norm.contains("uber") || norm.contains("cab") || norm.contains("metro") || norm.contains("fuel") -> TRANSPORT
                norm.contains("eat") || norm.contains("food") || norm.contains("dinner") || norm.contains("lunch") || norm.contains("coffee") || norm.contains("cafe") -> EATING_OUT
                else -> OTHER
            }
        }
    }
}

@Serializable
data class Expense(
    val id: String,
    val amountPaise: Long,
    val category: ExpenseCategory,
    val dateIso: String, // YYYY-MM-DD set by app code
    val note: String,
    val confirmed: Boolean = true
) {
    val date: LocalDate
        get() = runCatching { LocalDate.parse(dateIso) }.getOrDefault(LocalDate.now())
}

data class ExpenseDraft(
    val rawInput: String,
    val amountPaise: Long?,
    val suggestedCategory: ExpenseCategory,
    val note: String,
    val date: LocalDate = LocalDate.now(),
    val source: InferenceSourceKind = InferenceSourceKind.ON_DEVICE
)

data class WeeklySpend(
    val label: String,
    val totalPaise: Long
)

data class CategorySpend(
    val category: ExpenseCategory,
    val totalPaise: Long,
    val sharePercent: Double
)

data class InsightsSummary(
    val totalLast4WeeksPaise: Long,
    val entryCount: Int,
    val deltaPercentVsPrior4Weeks: Double?,
    val weekly: List<WeeklySpend>,
    val categories: List<CategorySpend>,
    val highestWeek: WeeklySpend?,
    val topCategory: CategorySpend?
)

data class AskMeyaAnswer(
    val query: String,
    val headline: String,
    val totalPaise: Long,
    val matchingCount: Int,
    val sharePercent: Double?,
    val explanation: String,
    val source: InferenceSourceKind
)

/**
 * Deterministic expense aggregation in integer paise.
 * AI never sums or averages spending; Kotlin calculates every figure from confirmed records.
 */
object ExpenseAnalytics {

    fun thisWeekTotalPaise(expenses: List<Expense>, today: LocalDate = LocalDate.now()): Long {
        val cutoff = today.minusDays(6)
        return expenses.filter { !it.date.isBefore(cutoff) && !it.date.isAfter(today) }
            .sumOf { it.amountPaise }
    }

    fun buildInsights(expenses: List<Expense>, today: LocalDate = LocalDate.now()): InsightsSummary {
        val fourWeeksStart = today.minusDays(27)
        val priorStart = today.minusDays(55)
        val priorEnd = today.minusDays(28)

        val recent = expenses.filter { !it.date.isBefore(fourWeeksStart) && !it.date.isAfter(today) }
        val prior = expenses.filter { !it.date.isBefore(priorStart) && !it.date.isAfter(priorEnd) }

        val totalRecent = recent.sumOf { it.amountPaise }
        val totalPrior = prior.sumOf { it.amountPaise }

        val deltaPercent = if (totalPrior > 0L) {
            ((totalRecent - totalPrior).toDouble() / totalPrior.toDouble()) * 100.0
        } else {
            null
        }

        val weekly = (0..3).map { weekIdx ->
            val start = fourWeeksStart.plusDays(weekIdx * 7L)
            val end = start.plusDays(6)
            val sum = recent.filter { !it.date.isBefore(start) && !it.date.isAfter(end) }
                .sumOf { it.amountPaise }
            WeeklySpend(label = "Week ${weekIdx + 1}", totalPaise = sum)
        }

        val categories = ExpenseCategory.entries.map { cat ->
            val sum = recent.filter { it.category == cat }.sumOf { it.amountPaise }
            val share = if (totalRecent > 0L) (sum.toDouble() / totalRecent.toDouble()) * 100.0 else 0.0
            CategorySpend(cat, sum, (share * 10.0).roundToInt() / 10.0)
        }.sortedByDescending { it.totalPaise }

        return InsightsSummary(
            totalLast4WeeksPaise = totalRecent,
            entryCount = recent.size,
            deltaPercentVsPrior4Weeks = deltaPercent?.let { (it * 10.0).roundToInt() / 10.0 },
            weekly = weekly,
            categories = categories,
            highestWeek = weekly.maxByOrNull { it.totalPaise },
            topCategory = categories.firstOrNull { it.totalPaise > 0L }
        )
    }

    /**
     * Answers natural-language questions ("How much did I spend on groceries?") using exact integer paise sums.
     */
    fun answerQuery(
        query: String,
        expenses: List<Expense>,
        today: LocalDate = LocalDate.now()
    ): AskMeyaAnswer {
        val norm = query.lowercase()
        val matchedCategory = ExpenseCategory.entries.firstOrNull { cat ->
            norm.contains(cat.label.lowercase()) ||
                (cat == ExpenseCategory.GROCERIES && (norm.contains("veg") || norm.contains("grocer"))) ||
                (cat == ExpenseCategory.TRANSPORT && (norm.contains("taxi") || norm.contains("cab") || norm.contains("travel"))) ||
                (cat == ExpenseCategory.EATING_OUT && (norm.contains("food") || norm.contains("dining") || norm.contains("eat")))
        }
        val fourWeeksStart = today.minusDays(27)
        val recent = expenses.filter { !it.date.isBefore(fourWeeksStart) && !it.date.isAfter(today) }
        val totalRecent = recent.sumOf { it.amountPaise }

        val subset = if (matchedCategory != null) {
            recent.filter { it.category == matchedCategory }
        } else {
            recent
        }
        val sum = subset.sumOf { it.amountPaise }
        val share = if (totalRecent > 0L) ((sum.toDouble() / totalRecent.toDouble()) * 1000.0).roundToInt() / 10.0 else null
        val scopeLabel = matchedCategory?.label?.uppercase() ?: "ALL SPENDING"

        return AskMeyaAnswer(
            query = query,
            headline = "$scopeLabel · LAST 4 WEEKS",
            totalPaise = sum,
            matchingCount = subset.size,
            sharePercent = share,
            explanation = "Added up by Meya in integer paise from ${subset.size} confirmed entries. The AI never does the maths.",
            source = InferenceSourceKind.ON_DEVICE
        )
    }

    private val shareDateFmt: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)

    /**
     * Deterministic plain-text summary for sharing a single expense via Android's share sheet.
     */
    fun formatExpenseShareText(expense: Expense): String {
        val amount = Finance.formatINR(expense.amountPaise, alwaysShowPaise = false)
        val note = expense.note.trim().ifEmpty { expense.category.label }
        val dateLabel = expense.date.format(shareDateFmt)
        return buildString {
            append("Expense: $amount · ${expense.category.label}\n")
            append("$note\n")
            append("Date: $dateLabel\n")
            append("Tracked with Meya")
        }
    }

    /**
     * Deterministic plain-text summary of today's spending in integer paise.
     * Falls back to "This week's spending summary" (exact weekly total + top entries) if no expenses exist on [date].
     */
    fun formatDailySummaryShareText(
        expenses: List<Expense>,
        date: LocalDate = LocalDate.now()
    ): String {
        val dateLabel = date.format(shareDateFmt)
        val todayEntries = expenses.filter { it.date == date }
        if (todayEntries.isNotEmpty()) {
            val totalPaise = todayEntries.sumOf { it.amountPaise }
            val countWord = if (todayEntries.size == 1) "entry" else "entries"
            return buildString {
                append("Today's spending summary ($dateLabel)\n")
                append("Total: ${Finance.formatINR(totalPaise, alwaysShowPaise = false)} (${todayEntries.size} $countWord)\n")
                todayEntries.forEach { exp ->
                    val note = exp.note.trim().ifEmpty { exp.category.label }
                    append("• ${Finance.formatINR(exp.amountPaise, alwaysShowPaise = false)} · ${exp.category.label} — $note\n")
                }
                append("Tracked with Meya")
            }
        }

        val cutoff = date.minusDays(6)
        val weekEntries = expenses.filter { !it.date.isBefore(cutoff) && !it.date.isAfter(date) }
        val weekTotalPaise = weekEntries.sumOf { it.amountPaise }
        val countWord = if (weekEntries.size == 1) "entry" else "entries"
        return buildString {
            append("This week's spending summary (ending $dateLabel)\n")
            append("Total: ${Finance.formatINR(weekTotalPaise, alwaysShowPaise = false)} (${weekEntries.size} $countWord)\n")
            if (weekEntries.isEmpty()) {
                append("No expenses logged yet.\n")
            } else {
                append("Top entries:\n")
                weekEntries
                    .sortedWith(compareByDescending<Expense> { it.amountPaise }.thenByDescending { it.date })
                    .take(5)
                    .forEach { exp ->
                        val note = exp.note.trim().ifEmpty { exp.category.label }
                        append("• ${Finance.formatINR(exp.amountPaise, alwaysShowPaise = false)} · ${exp.category.label} — $note\n")
                    }
            }
            append("Tracked with Meya")
        }
    }
}
