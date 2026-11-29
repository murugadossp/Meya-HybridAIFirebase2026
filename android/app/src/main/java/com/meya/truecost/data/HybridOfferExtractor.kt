package com.meya.truecost.data

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.InferenceMode
import com.google.firebase.ai.InferenceSource
import com.google.firebase.ai.OnDeviceConfig
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.PublicPreviewAPI
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.CancellationException
import com.meya.truecost.domain.BillingPeriod
import com.meya.truecost.domain.Currency
import com.meya.truecost.domain.ExpenseCategory
import com.meya.truecost.domain.ExpenseDraft
import com.meya.truecost.domain.InferenceSourceKind
import com.meya.truecost.domain.OfferTerms
import com.meya.truecost.domain.PromptInjectionFilter
import com.meya.truecost.domain.ScanMode
import com.meya.truecost.domain.TermEvidence
import com.meya.truecost.domain.TermsSanitizer
import kotlinx.coroutines.delay
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.LocalDate
import kotlin.math.roundToLong

data class ExtractionOutcome(
    val terms: OfferTerms,
    val source: InferenceSourceKind,
    val seconds: Double,
    val removedInjections: List<String> = emptyList()
)

sealed class ExtractionException(message: String) : Exception(message) {
    class EmptyText : ExtractionException("Paste or scan some offer text first.")
    class OnDeviceUnavailable(detail: String = "This device can't run Gemini Nano on-device.") : ExtractionException(detail)
    class CloudNotConfigured : ExtractionException("Cloud AI isn't configured yet. Add google-services.json to android/app/.")
    class NeedsCloudConsent(val cleanedText: String) : ExtractionException("User approval is required before sending to Cloud AI.")
    class Failed(detail: String) : ExtractionException(detail)
}

/**
 * Firebase AI Logic hybrid inference engine for Android.
 *
 * - Private (`ONLY_ON_DEVICE`): Runs strictly on-device via Gemini Nano / AICore (`firebase-ai-ondevice`).
 * - Smart (`PREFER_ON_DEVICE`): Tries on-device first; throws [ExtractionException.NeedsCloudConsent] if cloud is needed
 *   so the UI always shows the masked-text consent sheet before any byte leaves the device.
 * - Cloud (`ONLY_IN_CLOUD`): Runs against Agent Platform (Vertex AI) with limited-use App Check tokens and
 *   the same model fallback chain as iOS and Web.
 */
@OptIn(PublicPreviewAPI::class)
class HybridOfferExtractor(private val context: Context) {

    companion object {
        private const val TAG = "HybridOfferExtractor"
        private const val ATTEMPTS_PER_MODEL = 2

        private val json = Json {
            ignoreUnknownKeys = true
            isLenient = true
            coerceInputValues = true
        }
    }

    private val instructions: String by lazy {
        runCatching {
            context.assets.open("extraction-prompt.txt").bufferedReader().use { it.readText() }
        }.getOrDefault(
            "You extract financial terms from offers and contracts. Return only one JSON object matching the schema. " +
                "Use null for anything not stated or ambiguous. Never guess. Quote exact substrings in evidence."
        )
    }

    private fun offerSchema(): Schema = Schema.obj(
        properties = mapOf(
            "currency" to Schema.enumeration(
                values = listOf("INR", "USD", "AUD", "OTHER"),
                description = "Currency shown in the offer. Null if none.",
                nullable = true
            ),
            "advertised_price" to Schema.double(nullable = true),
            "billing_period" to Schema.enumeration(
                values = listOf("monthly", "yearly", "one_time"),
                description = "From the price wording. Null for other periods.",
                nullable = true
            ),
            "minimum_commitment_months" to Schema.integer(nullable = true),
            "intro_price" to Schema.double(
                description = "Only if the offer states a discounted price for a first period.",
                nullable = true
            ),
            "intro_months" to Schema.integer(nullable = true),
            "tax_excluded_percent" to Schema.double(
                description = "Tax rate only if tax is extra. 0 if prices include all taxes. Null if not mentioned.",
                nullable = true
            ),
            "cancellation_fee" to Schema.double(
                description = "0 only if no cancellation fee is stated. Null if not mentioned.",
                nullable = true
            ),
            "auto_renews" to Schema.boolean(
                description = "True only if automatic renewal is explicitly stated.",
                nullable = true
            ),
            "evidence" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "field" to Schema.string(),
                        "quote" to Schema.string()
                    )
                ),
                description = "One item per non-null field quoting exact words from the offer."
            )
        )
    )

    private fun expenseSchema(): Schema = Schema.obj(
        properties = mapOf(
            "amount_rupees" to Schema.double(nullable = true),
            "category" to Schema.enumeration(
                values = listOf("Groceries", "Transport", "Eating out", "Other"),
                nullable = true
            ),
            "note" to Schema.string(nullable = true)
        )
    )

    /**
     * Extracts offer terms according to [mode].
     * When [cloudApproved] is false and cloud inference is needed, throws [ExtractionException.NeedsCloudConsent].
     */
    suspend fun extractOffer(
        rawText: String,
        mode: ScanMode,
        cloudApproved: Boolean,
        allowCloudSetting: Boolean,
        bitmap: Bitmap? = null,
        useSampleFallbackWhenUnconfigured: Boolean = true
    ): ExtractionOutcome {
        val trimmed = rawText.trim()
        if (trimmed.isEmpty() && bitmap == null) throw ExtractionException.EmptyText()

        val filtered = PromptInjectionFilter.clean(trimmed)
        val cleanText = filtered.cleaned
        if (cleanText.isBlank() && bitmap == null) throw ExtractionException.EmptyText()
        val startedNs = System.nanoTime()

        // 1. Try On-Device first for PRIVATE and SMART (for text scans)
        if (mode == ScanMode.PRIVATE || (mode == ScanMode.SMART && bitmap == null)) {
            if (CloudConfig.isConfigured) {
                try {
                    val outcome = runFirebaseHybrid(
                        text = cleanText,
                        bitmap = bitmap,
                        inferenceMode = InferenceMode.ONLY_ON_DEVICE,
                        modelName = CloudConfig.cloudModels.first()
                    )
                    val elapsed = (System.nanoTime() - startedNs) / 1_000_000_000.0
                    return ExtractionOutcome(
                        terms = TermsSanitizer.sanitize(outcome.first, cleanText),
                        source = outcome.second,
                        seconds = elapsed,
                        removedInjections = filtered.removed
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.i(TAG, "On-device Gemini Nano unavailable or failed: ${e.message}")
                    if (mode == ScanMode.PRIVATE) {
                        throw ExtractionException.OnDeviceUnavailable(e.message ?: "Gemini Nano unavailable on this device.")
                    }
                    // For SMART mode, fall through to consent check before cloud
                }
            } else if (useSampleFallbackWhenUnconfigured) {
                // Emulator / unconfigured build: deterministic local parser clearly badged as LOCAL_DEMO.
                return fallbackLocalDemoExtraction(cleanText, startedNs, filtered.removed, source = InferenceSourceKind.LOCAL_DEMO)
            } else if (mode == ScanMode.PRIVATE) {
                throw ExtractionException.OnDeviceUnavailable()
            }
        }

        // 2. Cloud path (CLOUD mode, or SMART fallback / screenshot)
        if (!allowCloudSetting) {
            throw ExtractionException.OnDeviceUnavailable("Cloud AI is turned off in Settings.")
        }
        if (!cloudApproved) {
            throw ExtractionException.NeedsCloudConsent(cleanText)
        }
        if (!CloudConfig.isConfigured) {
            if (useSampleFallbackWhenUnconfigured) {
                // Never mislabel local regex fallback as Cloud AI when google-services.json is absent.
                return fallbackLocalDemoExtraction(
                    cleanText = cleanText,
                    startedNs = startedNs,
                    removedInjections = filtered.removed,
                    source = InferenceSourceKind.LOCAL_DEMO
                )
            }
            throw ExtractionException.CloudNotConfigured()
        }

        val (terms, source) = runCloudWithFallback(cleanText, bitmap)
        val elapsed = (System.nanoTime() - startedNs) / 1_000_000_000.0
        return ExtractionOutcome(
            terms = TermsSanitizer.sanitize(terms, cleanText),
            source = source,
            seconds = elapsed,
            removedInjections = filtered.removed
        )
    }

    private suspend fun runCloudWithFallback(
        cleanText: String,
        bitmap: Bitmap?
    ): Pair<OfferTerms, InferenceSourceKind> {
        val failures = linkedMapOf<String, String>()
        for (modelName in CloudConfig.cloudModels) {
            for (attempt in 1..ATTEMPTS_PER_MODEL) {
                try {
                    return runFirebaseHybrid(
                        text = cleanText,
                        bitmap = bitmap,
                        inferenceMode = InferenceMode.ONLY_IN_CLOUD,
                        modelName = modelName
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    val msg = e.message.orEmpty()
                    failures[modelName] = msg
                    when (classifyError(msg)) {
                        RetryAction.SKIP_MODEL -> break
                        RetryAction.RETRY -> {
                            if (attempt < ATTEMPTS_PER_MODEL) delay(1500L * attempt)
                        }
                        RetryAction.STOP -> throw describeCloudError(msg)
                    }
                }
            }
        }
        val detail = CloudConfig.cloudModels.joinToString("\n") { "$it: ${failures[it] ?: "no response"}" }
        throw ExtractionException.Failed("Cloud AI failed for every model. ${detail.take(260)}")
    }

    private suspend fun runFirebaseHybrid(
        text: String,
        bitmap: Bitmap?,
        inferenceMode: InferenceMode,
        modelName: String
    ): Pair<OfferTerms, InferenceSourceKind> {
        val ai = Firebase.ai(
            backend = GenerativeBackend.agentPlatform(),
            useLimitedUseAppCheckTokens = true
        )
        val model = ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = offerSchema()
            },
            onDeviceConfig = OnDeviceConfig(mode = inferenceMode)
        )
        val schemaHint = if (inferenceMode == InferenceMode.ONLY_ON_DEVICE) {
            "\nReturn ONLY valid JSON with exact keys: " +
                """{"currency":"INR|USD|AUD|OTHER|null","advertised_price":number|null,"billing_period":"monthly|yearly|one_time|null","minimum_commitment_months":int|null,"intro_price":number|null,"intro_months":int|null,"tax_excluded_percent":number|null,"cancellation_fee":number|null,"auto_renews":boolean|null,"evidence":[{"field":"...","quote":"exact substring"}]}"""
        } else {
            ""
        }
        val prompt = "$instructions$schemaHint\n\nOffer text:\n$text"
        val response = if (bitmap != null) {
            model.generateContent(
                content {
                    image(bitmap)
                    text(prompt)
                }
            )
        } else {
            model.generateContent(prompt)
        }
        val raw = response.text ?: throw ExtractionException.Failed("The model returned no text.")
        val terms = decodeOfferTerms(raw)
        val sourceKind = when (response.inferenceSource) {
            InferenceSource.ON_DEVICE -> InferenceSourceKind.ON_DEVICE
            else -> InferenceSourceKind.CLOUD
        }
        return terms to sourceKind
    }

    @Serializable
    private data class ExpenseAiJson(
        val amount_rupees: Double? = null,
        val category: String? = null,
        val note: String? = null
    )

    suspend fun extractExpenseDraft(naturalLanguage: String): ExpenseDraft {
        val trimmed = naturalLanguage.trim()
        if (CloudConfig.isConfigured && trimmed.isNotEmpty()) {
            runCatching {
                val ai = Firebase.ai(
                    backend = GenerativeBackend.agentPlatform(),
                    useLimitedUseAppCheckTokens = true
                )
                val model = ai.generativeModel(
                    modelName = CloudConfig.cloudModels.first(),
                    generationConfig = generationConfig {
                        responseMimeType = "application/json"
                        responseSchema = expenseSchema()
                    },
                    // Strictly on-device so raw expense notes never silently leave the phone without consent.
                    onDeviceConfig = OnDeviceConfig(mode = InferenceMode.ONLY_ON_DEVICE)
                )
                val prompt = "Extract amount_rupees (number), category (Groceries|Transport|Eating out|Other), " +
                    "and a short note from this expense sentence. Return JSON only.\nSentence: $trimmed"
                val resp = model.generateContent(prompt)
                val parsed = resp.text?.let { json.decodeFromString<ExpenseAiJson>(stripCodeFence(it)) }
                if (parsed != null) {
                    val src = if (resp.inferenceSource == InferenceSource.ON_DEVICE) {
                        InferenceSourceKind.ON_DEVICE
                    } else {
                        InferenceSourceKind.CLOUD
                    }
                    return ExpenseDraft(
                        rawInput = trimmed,
                        amountPaise = parsed.amount_rupees?.let { (it * 100.0).roundToLong() },
                        suggestedCategory = ExpenseCategory.fromString(parsed.category ?: trimmed),
                        note = parsed.note?.takeIf { it.isNotBlank() } ?: inferNote(trimmed),
                        date = LocalDate.now(),
                        source = src
                    )
                }
            }
        }
        // Deterministic local fallback parser: prefer explicitly currency-marked amounts ("Bought 2 coffees for ₹350" -> ₹350).
        val currencyMarked = Regex("(?:₹|rs\\.?|inr)\\s*([\\d,]+(?:\\.\\d{1,2})?)|([\\d,]+(?:\\.\\d{1,2})?)\\s*rupees?\\b", RegexOption.IGNORE_CASE).find(trimmed)
        val bareAmount = Regex("\\b([\\d,]+(?:\\.\\d{1,2})?)\\b").find(trimmed)
        val rawNum = currencyMarked?.let { it.groupValues[1].ifEmpty { it.groupValues[2] } } ?: bareAmount?.groupValues?.getOrNull(1)
        val rupees = rawNum?.replace(",", "")?.toDoubleOrNull()
        return ExpenseDraft(
            rawInput = trimmed,
            amountPaise = rupees?.let { (it * 100.0).roundToLong() },
            suggestedCategory = ExpenseCategory.fromString(trimmed),
            note = inferNote(trimmed),
            date = LocalDate.now(),
            source = InferenceSourceKind.ON_DEVICE
        )
    }

    private fun inferNote(input: String): String {
        val onMatch = Regex("\\b(?:on|for)\\s+([A-Za-z][A-Za-z\\s]{1,28}?)(?:\\s+today|\\s+yesterday|$)", RegexOption.IGNORE_CASE).find(input)
        val raw = onMatch?.groupValues?.getOrNull(1)?.trim().orEmpty()
        return if (raw.isNotBlank()) raw.replaceFirstChar { it.uppercase() } else "Expense"
    }

    private fun decodeOfferTerms(raw: String): OfferTerms {
        val clean = stripCodeFence(raw)
        return runCatching { json.decodeFromString<OfferTerms>(clean) }
            .getOrElse { throw ExtractionException.Failed("The model's answer wasn't in the expected JSON format.") }
    }

    private fun stripCodeFence(raw: String): String =
        raw.trim().replace(Regex("^```(?:json)?\\s*|\\s*```$"), "").trim()

    private enum class RetryAction { RETRY, SKIP_MODEL, STOP }

    private fun classifyError(msg: String): RetryAction {
        if (Regex("(?:\\[|status code:? ?|code:? ?|http )(500|503)\\b|unavailable|overloaded|high demand", RegexOption.IGNORE_CASE).containsMatchIn(msg)) {
            return RetryAction.RETRY
        }
        if (Regex("(?:\\[|status code:? ?|code:? ?|http )404\\b|not found|NOT_FOUND", RegexOption.IGNORE_CASE).containsMatchIn(msg)) {
            return RetryAction.SKIP_MODEL
        }
        return RetryAction.STOP
    }

    private fun describeCloudError(msg: String): ExtractionException {
        if (Regex("app ?check|unauthenticated|401|403|invalid.*token", RegexOption.IGNORE_CASE).containsMatchIn(msg)) {
            return ExtractionException.Failed("Cloud AI refused this app. App Check isn't set up for this build yet.")
        }
        if (Regex("429|quota|resource.?exhausted|billing", RegexOption.IGNORE_CASE).containsMatchIn(msg)) {
            return ExtractionException.Failed("Cloud AI is out of quota or billing isn't enabled for the project.")
        }
        return ExtractionException.Failed("Cloud AI failed: ${msg.take(240)}")
    }

    /**
     * Local deterministic extractor used only when Firebase isn't configured yet (no google-services.json),
     * so all 19 screens remain fully interactive in emulator demos.
     */
    private fun fallbackLocalDemoExtraction(
        cleanText: String,
        startedNs: Long,
        removedInjections: List<String>,
        source: InferenceSourceKind = InferenceSourceKind.ON_DEVICE
    ): ExtractionOutcome {
        val evidence = mutableListOf<TermEvidence>()
        val currency = when {
            Regex("₹|rs\\.?\\s?\\d|rupee|inr", RegexOption.IGNORE_CASE).containsMatchIn(cleanText) -> Currency.INR
            Regex("us\\$|usd", RegexOption.IGNORE_CASE).containsMatchIn(cleanText) -> Currency.USD
            Regex("a\\$|aud", RegexOption.IGNORE_CASE).containsMatchIn(cleanText) -> Currency.AUD
            else -> null
        }
        if (currency != null) {
            Regex("(?:₹|rs\\.?|inr|us\\$|usd|a\\$|aud)\\s?[\\d,]+(?:\\.\\d+)?(?:/\\w+|\\s+per\\s+\\w+)?", RegexOption.IGNORE_CASE)
                .find(cleanText)?.value?.let { evidence.add(TermEvidence("currency", it)) }
        }

        val firstMonthIntro = Regex(
            "(?:first\\s+month\\s*(?:₹|rs\\.?\\s?)|(?:₹|rs\\.?\\s?)\\s*([\\d,]+(?:\\.\\d+)?)\\s*(?:/\\s*(?:month|mo)|per month|a month|monthly)\\s*for\\s+the\\s+first\\s+(\\d+)\\s+months?)([\\d,]+(?:\\.\\d+)?)?",
            RegexOption.IGNORE_CASE
        ).find(cleanText)
        val thenPriceMatch = Regex("then\\s*(?:₹|rs\\.?\\s?)\\s*([\\d,]+(?:\\.\\d+)?)(?:\\s*/\\s*(?:month|year)|\\s+(?:per|a)\\s+(?:month|year))?", RegexOption.IGNORE_CASE)
            .find(cleanText)
        val isFirstMonthOnly = Regex("first\\s+month", RegexOption.IGNORE_CASE).containsMatchIn(cleanText)

        var introPrice: Double? = null
        var introMonths: Int? = null
        if (firstMonthIntro != null) {
            val amountStr = firstMonthIntro.groupValues[1].ifEmpty { firstMonthIntro.groupValues[3] }
            introPrice = amountStr.replace(",", "").toDoubleOrNull()
            introMonths = firstMonthIntro.groupValues[2].toIntOrNull() ?: 1
            if (introPrice != null) {
                evidence.add(TermEvidence("intro_price", firstMonthIntro.value))
                evidence.add(TermEvidence("intro_months", firstMonthIntro.value))
            }
        }

        val priceSearchText = (if (firstMonthIntro != null && thenPriceMatch == null) {
            cleanText.removeRange(firstMonthIntro.range)
        } else {
            cleanText
        }).replace(
            // Strip cancellation / termination / exit / joining / maintenance fee clauses so they are never mistaken for the recurring price.
            Regex("[^.\\n]*(?:cancel(?:lation)?|termination|exit|penalty|joining|registration|maintenance|deposit)\\s+(?:fee|charge|penalty|cost)[^.\\n]*", RegexOption.IGNORE_CASE),
            " "
        ).replace(
            // Strip introductory / promotional / trial price clauses when no explicit "then ₹X" post-intro price exists.
            Regex("[^.\\n]*\\b(?:intro(?:ductory)?|promo(?:tional)?|trial|first\\s+(?:month|\\d+\\s+months?))\\b[^.\\n]*", RegexOption.IGNORE_CASE),
            " "
        )
        val periodBoundPriceMatch = Regex(
            "(?:₹|rs\\.?\\s?|inr\\s?)\\s*([\\d,]+(?:\\.\\d+)?)\\s*(?:/\\s*(month|year|mo|yr)|(?:per|a)\\s+(month|year)|\\b(monthly|yearly|annually|one[- ]?time|single payment)\\b)",
            RegexOption.IGNORE_CASE
        ).find(priceSearchText)
        val labelledPriceMatch = Regex(
            "(?:price|cost|plan|membership|subscription|billed|billing|pay|total)\\s+(?:is\\s+|of\\s+|at\\s+)?(?:₹|rs\\.?\\s?|inr\\s?)\\s*([\\d,]+(?:\\.\\d+)?)",
            RegexOption.IGNORE_CASE
        ).find(priceSearchText)
        val priceMatch = thenPriceMatch ?: periodBoundPriceMatch ?: labelledPriceMatch
        val priceVal = priceMatch?.groupValues?.getOrNull(1)?.replace(",", "")?.toDoubleOrNull()
        val advertisedPrice = if (isFirstMonthOnly && thenPriceMatch == null) null else priceVal
        if (advertisedPrice != null && priceMatch != null) {
            evidence.add(TermEvidence("advertised_price", priceMatch.value))
        }

        val periodSource = priceMatch?.value ?: ""
        val hasUnsupportedPeriod = Regex("/\\s*(?:week|wk|day)|per (?:week|day)|a (?:week|day)|weekly|daily", RegexOption.IGNORE_CASE)
            .containsMatchIn(periodSource)
        val billingPeriod = if (hasUnsupportedPeriod) {
            null
        } else {
            when {
                Regex("/\\s*(?:month|mo)|per month|a month|monthly", RegexOption.IGNORE_CASE).containsMatchIn(periodSource) -> BillingPeriod.MONTHLY
                Regex("/\\s*(?:year|yr)|per year|a year|yearly|annually", RegexOption.IGNORE_CASE).containsMatchIn(periodSource) -> BillingPeriod.YEARLY
                Regex("one[- ]time|single payment", RegexOption.IGNORE_CASE).containsMatchIn(periodSource) -> BillingPeriod.ONE_TIME
                else -> null
            }
        }
        if (billingPeriod != null) {
            val periodEvidence = Regex("/\\s*(?:month|mo|year|yr)|per (?:month|year)|a (?:month|year)|monthly|yearly|annually|one[- ]time", RegexOption.IGNORE_CASE)
                .find(periodSource)?.value
            periodEvidence?.let { evidence.add(TermEvidence("billing_period", it)) }
        }

        val commitClauseRegex = Regex(
            "[^.\\n]*?(?:(?:minimum\\s+commitment\\s+of\\s+|minimum\\s+term\\s+of\\s+)(?<!\\d)(\\d+)\\s+months?|(?<!\\d)(\\d+)[- ]months?\\s+(?:minimum|commitment|contract|term))[^.\\n]*",
            RegexOption.IGNORE_CASE
        )
        val negatedCommitRegex = Regex("\\b(?:no|not|without|zero|none|waived|free\\s+of)\\b", RegexOption.IGNORE_CASE)
        val commitMatch = commitClauseRegex.findAll(cleanText).firstOrNull { !negatedCommitRegex.containsMatchIn(it.value) }
        val months = commitMatch?.let { (it.groupValues[1].ifEmpty { it.groupValues[2] }).toIntOrNull() }
        if (months != null) {
            evidence.add(TermEvidence("minimum_commitment_months", commitMatch.value.trim()))
        }

        val feeTaxClauseRegex = Regex(
            "\\b(?:cancel(?:lation)?|termination|exit|penalty|joining|registration|maintenance|facility|deposit)\\s+(?:fee|charge|penalty|cost)\\b",
            RegexOption.IGNORE_CASE
        )
        val taxMatch = Regex("[^.\\n]*(?:exclusive of|excluding|plus|\\+|excl\\.)\\s*(\\d+(?:\\.\\d+)?)\\s*%\\s*(?:GST|taxes?|vat)[^.\\n]*", RegexOption.IGNORE_CASE)
            .findAll(cleanText)
            .firstOrNull { !feeTaxClauseRegex.containsMatchIn(it.value) }
        val tax = taxMatch?.groupValues?.getOrNull(1)?.toDoubleOrNull()
        if (tax != null && taxMatch != null) {
            evidence.add(TermEvidence("tax_excluded_percent", taxMatch.value.trim()))
        }

        val waivedFeeRegex = Regex(
            "\\b(?:waived|not\\s+charged|no\\s+(?:early[- ]?)?cancel(?:lation)?\\s+fee|zero\\s+(?:cancel(?:lation)?\\s+)?fee|exempt)\\b",
            RegexOption.IGNORE_CASE
        )
        val feeMatch = (Regex(
            "[^.\\n]*(?:cancel(?:lation)?|termination|exit)[^.\\n]{0,30}?(?:fee|charge|penalty)[^.\\n]{0,24}?(?:₹|rs\\.?\\s?)\\s*([\\d,]+)[^.\\n]*",
            RegexOption.IGNORE_CASE
        ).findAll(cleanText) + Regex(
            "[^.\\n]*(?:cancel(?:lation)?|termination|exit)[^.\\n]{0,65}?(?:₹|rs\\.?\\s?)\\s*([\\d,]+)\\s*(?:fee|charge|penalty)[^.\\n]*",
            RegexOption.IGNORE_CASE
        ).findAll(cleanText) + Regex(
            "(?:₹|rs\\.?\\s?)\\s*([\\d,]+)\\s*(?:early[- ]?)?(?:cancel(?:lation)?|termination|exit)\\s+(?:fee|charge|penalty)",
            RegexOption.IGNORE_CASE
        ).findAll(cleanText)).firstOrNull { !waivedFeeRegex.containsMatchIn(it.value) }
        val fee = feeMatch?.groupValues?.getOrNull(1)?.replace(",", "")?.toDoubleOrNull()
        feeMatch?.let { match ->
            if (fee != null) {
                evidence.add(TermEvidence("cancellation_fee", match.value.trim()))
            }
        }

        val autoRenewMatch = Regex("[^.\\n]*(?:renews?\\s+automatically|automatically\\s+renews?|auto[- ]?renew)[^.\\n]*", RegexOption.IGNORE_CASE)
            .find(cleanText)
        val autoCheckStr = autoRenewMatch?.value?.replace(
            Regex("\\bunless\\s+(?:cancelled?|turned\\s+off|disabled|opted\\s+out|you\\s+(?:cancel|turn\\s+(?:it\\s+)?off|opt\\s+out|disable))\\b.*$", RegexOption.IGNORE_CASE),
            ""
        )
        val isNegatedAutoRenew = autoCheckStr?.let {
            Regex("\\b(?:does not|doesn't|do not|don't|will not|won't|never|no|not|non[- ]?|without|disable[ds]?|turn(?:ed)?\\s+off|may|might|could|can|optional(?:ly)?|if\\s+you\\s+(?:choose|opt\\s+in|enable)|if\\s+enabled|upon\\s+request)\\b", RegexOption.IGNORE_CASE)
                .containsMatchIn(it) ||
                Regex("(?:auto[- ]?renew(?:al|s|ing)?|automatic(?:ally)?\\s+renew(?:al|s|ing)?)\\b[^.\\n]{0,35}\\b(?:disabled|off|inactive|not\\s+enabled|not\\s+active|not\\s+applicable|unavailable|excluded)", RegexOption.IGNORE_CASE)
                    .containsMatchIn(it)
        } == true
        val autoRenews = if (autoRenewMatch != null && !isNegatedAutoRenew) true else null
        autoRenewMatch?.let { match ->
            if (autoRenews == true) {
                evidence.add(TermEvidence("auto_renews", match.value.trim()))
            }
        }

        val rawTerms = OfferTerms(
            currency = currency,
            advertisedPrice = advertisedPrice,
            billingPeriod = billingPeriod,
            minimumCommitmentMonths = months,
            introPrice = introPrice,
            introMonths = introMonths,
            taxExcludedPercent = tax,
            cancellationFee = fee,
            autoRenews = autoRenews,
            evidence = evidence
        )
        val elapsed = (System.nanoTime() - startedNs) / 1_000_000_000.0
        return ExtractionOutcome(
            terms = TermsSanitizer.sanitize(rawTerms, cleanText),
            source = source,
            seconds = elapsed,
            removedInjections = removedInjections
        )
    }
}
