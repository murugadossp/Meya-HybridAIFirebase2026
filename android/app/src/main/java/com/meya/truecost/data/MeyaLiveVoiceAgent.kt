package com.meya.truecost.data

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import androidx.core.content.ContextCompat
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.AudioTranscriptionConfig
import com.google.firebase.ai.type.FunctionCallPart
import com.google.firebase.ai.type.FunctionDeclaration
import com.google.firebase.ai.type.FunctionResponsePart
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.LiveSession
import com.google.firebase.ai.type.PublicPreviewAPI
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.SpeechConfig
import com.google.firebase.ai.type.Tool
import com.google.firebase.ai.type.Voice
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.liveGenerationConfig
import com.meya.truecost.domain.BillingPeriod
import com.meya.truecost.domain.Currency
import com.meya.truecost.domain.Expense
import com.meya.truecost.domain.ExpenseAnalytics
import com.meya.truecost.domain.Finance
import com.meya.truecost.domain.MeyaLanguage
import com.meya.truecost.domain.MeyaVoice
import com.meya.truecost.domain.OfferTerms
import com.meya.truecost.domain.ScanMode
import com.meya.truecost.domain.ScanRecord
import com.meya.truecost.domain.TrackedCommitment
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

enum class LiveVoiceStatus {
    IDLE,
    CONNECTING,
    ACTIVE,
    ERROR
}

data class LiveVoiceState(
    val status: LiveVoiceStatus = LiveVoiceStatus.IDLE,
    val activeModel: String? = null,
    val voiceName: String = MeyaVoice.AOEDE.voiceName,
    val languageLabel: String = MeyaLanguage.ENGLISH.displayName,
    val userTranscript: String = "",
    val meyaTranscript: String = "",
    val lastToolUsed: String? = null,
    val errorMessage: String? = null
)

/**
 * Bidirectional "Talk to Meya" agent powered by Firebase AI Logic Gemini Live API (`liveModel`).
 *
 * All money math stays 100% deterministic in Kotlin via Function Calling:
 * - `get_spending_summary` -> [ExpenseAnalytics]
 * - `get_active_subscriptions` -> [TrackedCommitment.schedule]
 * - `get_recent_offer_scans` -> non-private [ScanRecord]s with [Finance.commitmentCost]
 * - `calculate_offer_cost` -> [Finance.commitmentCost] in integer paise
 *
 * Private scans (`ScanMode.PRIVATE`) are never exposed to the cloud Live session.
 * Sessions automatically end after 3 minutes to keep cloud audio billing predictable.
 */
@OptIn(PublicPreviewAPI::class)
class MeyaLiveVoiceAgent(
    private val context: Context,
    private val scope: CoroutineScope
) {
    companion object {
        private const val TAG = "MeyaLiveVoiceAgent"
        private const val MAX_SESSION_MS = 180_000L
        val liveModels: List<String> = listOf(
            "gemini-live-2.5-flash-native-audio",
            "gemini-live-2.5-flash-preview-native-audio",
            "gemini-2.0-flash-live-preview-04-09"
        )
    }

    private val _state = MutableStateFlow(LiveVoiceState())
    val state: StateFlow<LiveVoiceState> = _state.asStateFlow()

    @Volatile
    private var activeSession: LiveSession? = null
    private var sessionJob: Job? = null
    private var timeoutJob: Job? = null

    fun hasMicPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    fun start(
        voice: MeyaVoice,
        language: MeyaLanguage,
        allowCloudAi: Boolean,
        allowCloudVoice: Boolean,
        dataProvider: () -> PersistedAppData
    ) {
        stop()
        if (!allowCloudAi || !allowCloudVoice) {
            _state.value = LiveVoiceState(
                status = LiveVoiceStatus.ERROR,
                voiceName = voice.voiceName,
                languageLabel = language.displayName,
                errorMessage = "Turn on Allow cloud AI and Allow Cloud Voice in Settings to use Talk to Meya (Live)."
            )
            return
        }
        if (!CloudConfig.isConfigured) {
            _state.value = LiveVoiceState(
                status = LiveVoiceStatus.ERROR,
                voiceName = voice.voiceName,
                languageLabel = language.displayName,
                errorMessage = "Firebase is not configured yet. Add google-services.json to enable Gemini Live."
            )
            return
        }
        if (!hasMicPermission()) {
            _state.value = LiveVoiceState(
                status = LiveVoiceStatus.ERROR,
                voiceName = voice.voiceName,
                languageLabel = language.displayName,
                errorMessage = "Microphone permission is required for Talk to Meya (Live)."
            )
            return
        }

        _state.value = LiveVoiceState(
            status = LiveVoiceStatus.CONNECTING,
            voiceName = voice.voiceName,
            languageLabel = language.displayName
        )

        sessionJob = scope.launch(Dispatchers.IO) {
            val ai = Firebase.ai(
                backend = GenerativeBackend.agentPlatform(),
                useLimitedUseAppCheckTokens = true
            )
            val config = liveGenerationConfig {
                responseModality = ResponseModality.AUDIO
                speechConfig = SpeechConfig(
                    voice = Voice(voice.voiceName),
                    languageCode = language.bcp47
                )
                inputAudioTranscription = AudioTranscriptionConfig()
                outputAudioTranscription = AudioTranscriptionConfig()
            }
            val tools = listOf(Tool.functionDeclarations(buildToolDeclarations()))
            val systemPrompt = content {
                text(
                    "You are Meya, a calm, trustworthy personal money companion in India. " +
                        "Speak naturally in ${language.displayName} (${language.bcp47}) unless the user switches languages. " +
                        "Keep replies concise (2-3 sentences). " +
                        "NEVER invent or estimate rupee totals, taxes, or renewal dates: ALWAYS call the provided Kotlin tools " +
                        "(get_spending_summary, get_active_subscriptions, get_recent_offer_scans, calculate_offer_cost) and read back the exact numbers they return."
                )
            }

            var lastError: Throwable? = null
            for (modelName in liveModels) {
                try {
                    val liveModel = ai.liveModel(
                        modelName = modelName,
                        generationConfig = config,
                        tools = tools,
                        systemInstruction = systemPrompt
                    )
                    val session = liveModel.connect()
                    activeSession = session
                    _state.update {
                        it.copy(
                            status = LiveVoiceStatus.ACTIVE,
                            activeModel = modelName,
                            errorMessage = null
                        )
                    }
                    Log.i(TAG, "Connected Gemini Live session on $modelName (${voice.voiceName} · ${language.bcp47})")

                    // Auto-stop after 3 minutes so live audio context billing never runs unattended.
                    timeoutJob?.cancel()
                    timeoutJob = scope.launch {
                        delay(MAX_SESSION_MS)
                        stop()
                    }

                    session.startAudioConversation(
                        functionCallHandler = { call ->
                            handleToolCall(call, dataProvider())
                        },
                        transcriptHandler = { userTx, modelTx ->
                            val uText = userTx?.text?.trim().orEmpty()
                            val mText = modelTx?.text?.trim().orEmpty()
                            if (uText.isNotEmpty() || mText.isNotEmpty()) {
                                _state.update { cur ->
                                    cur.copy(
                                        userTranscript = if (uText.isNotEmpty()) uText else cur.userTranscript,
                                        meyaTranscript = if (mText.isNotEmpty()) mText else cur.meyaTranscript
                                    )
                                }
                            }
                        }
                    )
                    return@launch
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    lastError = e
                    Log.w(TAG, "Gemini Live ($modelName) failed: ${e.message}")
                    runCatching { activeSession?.close() }
                    activeSession = null
                }
            }

            _state.update {
                it.copy(
                    status = LiveVoiceStatus.ERROR,
                    errorMessage = lastError?.message ?: "Could not connect to Gemini Live right now."
                )
            }
        }
    }

    fun stop() {
        timeoutJob?.cancel()
        timeoutJob = null
        val sess = activeSession
        activeSession = null
        sessionJob?.cancel()
        sessionJob = null
        if (sess != null) {
            scope.launch(Dispatchers.IO) {
                runCatching { sess.stopAudioConversation() }
                runCatching { sess.close() }
            }
        }
        _state.update { it.copy(status = LiveVoiceStatus.IDLE) }
    }

    fun dismissError() {
        _state.update { it.copy(status = LiveVoiceStatus.IDLE, errorMessage = null) }
    }

    private fun buildToolDeclarations(): List<FunctionDeclaration> = listOf(
        FunctionDeclaration(
            name = "get_spending_summary",
            description = "Get exact 4-week spending totals and category share calculated in Kotlin integer paise.",
            parameters = mapOf(
                "query" to Schema.string("Optional category or question such as 'groceries', 'transport', 'eating out', or 'total'.")
            ),
            optionalParameters = listOf("query")
        ),
        FunctionDeclaration(
            name = "get_active_subscriptions",
            description = "List active recurring subscriptions with exact monthly INR cost, next payment date, and cancel-by deadline.",
            parameters = emptyMap()
        ),
        FunctionDeclaration(
            name = "get_recent_offer_scans",
            description = "List recent non-private TrueCost offer scans with exact calculated commitment totals, GST, and cancellation fees.",
            parameters = emptyMap()
        ),
        FunctionDeclaration(
            name = "calculate_offer_cost",
            description = "Calculate exact integer-paise total commitment cost for a monthly offer in Kotlin.",
            parameters = mapOf(
                "price_rupees" to Schema.double("Monthly price in rupees."),
                "months" to Schema.integer("Minimum commitment length in months."),
                "tax_percent" to Schema.double("Excluded GST/tax percentage, e.g. 18. Omit if unknown."),
                "cancellation_fee" to Schema.double("Early cancellation fee in rupees, if stated.")
            ),
            optionalParameters = listOf("tax_percent", "cancellation_fee")
        )
    )

    private fun handleToolCall(call: FunctionCallPart, data: PersistedAppData): FunctionResponsePart {
        Log.i(TAG, "Executing Kotlin tool: ${call.name}(${call.args})")
        _state.update { it.copy(lastToolUsed = call.name) }

        val responseJson: JsonObject = when (call.name) {
            "get_spending_summary" -> buildSpendingJson(call, data.expenses)
            "get_active_subscriptions" -> buildSubscriptionsJson(data.commitments)
            "get_recent_offer_scans" -> buildScansJson(data.scans)
            "calculate_offer_cost" -> buildCalculatedOfferJson(call)
            else -> buildJsonObject { put("error", "Unknown tool: ${call.name}") }
        }
        return FunctionResponsePart(name = call.name, response = responseJson, id = call.id)
    }

    private fun buildSpendingJson(call: FunctionCallPart, expenses: List<Expense>): JsonObject {
        val q = call.args["query"]?.jsonPrimitive?.contentOrNull?.ifBlank { "total" } ?: "total"
        val answer = ExpenseAnalytics.answerQuery(q, expenses)
        val weekPaise = ExpenseAnalytics.thisWeekTotalPaise(expenses)
        return buildJsonObject {
            put("headline", answer.headline)
            put("four_week_total_inr", Finance.formatINR(answer.totalPaise, alwaysShowPaise = false))
            put("matching_entries", answer.matchingCount)
            answer.sharePercent?.let { put("share_percent", it) }
            put("this_week_total_inr", Finance.formatINR(weekPaise, alwaysShowPaise = false))
        }
    }

    private fun buildSubscriptionsJson(commitments: List<TrackedCommitment>): JsonObject {
        val active = commitments.filter { it.schedule?.isActive() == true }
        val totalMonthly = active.mapNotNull { it.schedule?.monthlyPaise() }.sum()
        val items: JsonArray = buildJsonArray {
            active.take(6).forEach { c ->
                val sched = c.schedule
                val next = sched?.nextPayment()
                add(
                    buildJsonObject {
                        put("name", c.name)
                        put("category", c.category)
                        sched?.monthlyPaise()?.let { put("monthly_inr", Finance.formatINR(it, alwaysShowPaise = false)) }
                        next?.let {
                            put("next_payment_date", it.date.toString())
                            put("next_payment_inr", Finance.formatINR(it.paise))
                        }
                        c.effectiveCancelBy?.let { put("cancel_by_date", it.toString()) }
                    }
                )
            }
        }
        return buildJsonObject {
            put("active_count", active.size)
            put("total_monthly_inr", Finance.formatINR(totalMonthly, alwaysShowPaise = false))
            put("subscriptions", items)
        }
    }

    private fun buildScansJson(scans: List<ScanRecord>): JsonObject {
        // Strictly exclude ScanMode.PRIVATE scans so private offers never leave the phone.
        val shareable = scans.filter { it.mode != ScanMode.PRIVATE }
        val items = buildJsonArray {
            shareable.take(5).forEach { s ->
                val cost = Finance.commitmentCost(s.terms)
                add(
                    buildJsonObject {
                        put("name", s.name)
                        put("real_cost_inr", cost.total?.let { Finance.formatINR(it) } ?: "Needs user input")
                        put("tax_unknown", cost.taxUnknown)
                        s.terms.cancellationFee?.let { put("cancellation_fee_inr", Finance.plain(it)) }
                        put("auto_renews", s.terms.autoRenews?.toString() ?: "not stated")
                    }
                )
            }
        }
        return buildJsonObject {
            put("count", shareable.size)
            put("note", JsonPrimitive("Private scans are excluded for privacy."))
            put("scans", items)
        }
    }

    private fun buildCalculatedOfferJson(call: FunctionCallPart): JsonObject {
        val price = call.args["price_rupees"]?.jsonPrimitive?.doubleOrNull
        val months = call.args["months"]?.jsonPrimitive?.intOrNull
        val tax = call.args["tax_percent"]?.jsonPrimitive?.doubleOrNull
        val fee = call.args["cancellation_fee"]?.jsonPrimitive?.doubleOrNull
        if (price == null || months == null || !price.isFinite() || price <= 0.0 || months <= 0) {
            return buildJsonObject { put("error", "Need positive price_rupees and months.") }
        }
        val terms = OfferTerms(
            currency = Currency.INR,
            advertisedPrice = price,
            billingPeriod = BillingPeriod.MONTHLY,
            minimumCommitmentMonths = months,
            taxExcludedPercent = tax?.takeIf { it.isFinite() && it >= 0.0 },
            cancellationFee = fee?.takeIf { it.isFinite() && it >= 0.0 }
        )
        val cost = Finance.commitmentCost(terms)
        return buildJsonObject {
            put("real_cost_inr", cost.total?.let { Finance.formatINR(it) } ?: "unknown")
            put("tax_unknown", cost.taxUnknown)
            put("breakdown", Finance.breakdownText(terms, cost))
            if (cost.tax > 0L) put("tax_inr", Finance.formatINR(cost.tax))
            Finance.earlyCancelCost(terms, months)?.let { put("early_cancel_total_inr", Finance.formatINR(it)) }
        }
    }
}
