package com.meya.truecost.data

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.os.SystemClock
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
import com.meya.truecost.domain.CommitmentCost
import com.meya.truecost.domain.Currency
import com.meya.truecost.domain.Expense
import com.meya.truecost.domain.ExpenseAnalytics
import com.meya.truecost.domain.ExpenseCategory
import com.meya.truecost.domain.Finance
import com.meya.truecost.domain.MeyaLanguage
import com.meya.truecost.domain.MeyaVoice
import com.meya.truecost.domain.OfferTerms
import com.meya.truecost.domain.PromptInjectionFilter
import com.meya.truecost.domain.ScanMode
import com.meya.truecost.domain.ScanRecord
import com.meya.truecost.domain.TermEvidence
import com.meya.truecost.domain.TermsSanitizer
import com.meya.truecost.domain.TrackedCommitment
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import java.time.LocalDate
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.roundToLong

enum class LiveVoiceStatus {
    IDLE,
    CONSENT_REQUIRED,
    CONNECTING,
    ACTIVE,
    ERROR
}

data class PendingLiveOffer(
    val id: String = java.util.UUID.randomUUID().toString(),
    val offerName: String,
    val rawText: String,
    val terms: OfferTerms,
    val cost: CommitmentCost,
    val category: String = "Subscriptions",
    val startDateIso: String? = null,
    val saved: Boolean = false
)

data class PendingLiveExpense(
    val id: String = java.util.UUID.randomUUID().toString(),
    val amountPaise: Long,
    val category: ExpenseCategory,
    val note: String,
    val saved: Boolean = false
)

data class LiveVoiceState(
    val status: LiveVoiceStatus = LiveVoiceStatus.IDLE,
    val activeModel: String? = null,
    val voiceName: String = MeyaVoice.AOEDE.voiceName,
    val languageLabel: String = MeyaLanguage.ENGLISH.displayName,
    val remainingSeconds: Int = 180,
    val userTranscript: String = "",
    val meyaTranscript: String = "",
    val lastToolUsed: String? = null,
    val pendingLiveOffer: PendingLiveOffer? = null,
    val pendingLiveExpense: PendingLiveExpense? = null,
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
 * - `analyze_spoken_offer` -> local extraction + [TermsSanitizer.sanitize] + [Finance.commitmentCost]
 * - `confirm_save_subscription` -> confirmed [TrackedCommitment] persistence + reminders
 * - `log_spoken_expense` -> confirmed [Expense] persistence in integer paise
 *
 * Private scans (`ScanMode.PRIVATE`) are never exposed to the cloud Live session.
 * Sessions automatically end after 3 minutes to keep cloud audio billing predictable.
 */
@OptIn(PublicPreviewAPI::class)
class MeyaLiveVoiceAgent(
    private val context: Context,
    private val scope: CoroutineScope,
    private val extractor: HybridOfferExtractor = HybridOfferExtractor(context)
) {
    private data class LiveModelCandidate(
        val label: String,
        val backend: GenerativeBackend,
        val modelName: String
    )

    companion object {
        private const val TAG = "MeyaLiveVoiceAgent"
        private const val MAX_SESSION_MS = 180_000L
        private const val AGENT_PLATFORM_LIVE_REGION = "us-central1"

        private val liveCandidates: List<LiveModelCandidate> = listOf(
            // Keep Live Talk strictly on Vertex AI / Agent Platform (paid Blaze data-handling terms,
            // never falling back to unpaid Gemini Developer API) using a supported regional endpoint.
            LiveModelCandidate(
                label = "agentPlatform($AGENT_PLATFORM_LIVE_REGION)/gemini-live-2.5-flash-native-audio",
                backend = GenerativeBackend.agentPlatform(location = AGENT_PLATFORM_LIVE_REGION),
                modelName = "gemini-live-2.5-flash-native-audio"
            ),
            LiveModelCandidate(
                label = "agentPlatform($AGENT_PLATFORM_LIVE_REGION)/gemini-live-2.5-flash-preview-native-audio-09-2025",
                backend = GenerativeBackend.agentPlatform(location = AGENT_PLATFORM_LIVE_REGION),
                modelName = "gemini-live-2.5-flash-preview-native-audio-09-2025"
            ),
            LiveModelCandidate(
                label = "agentPlatform($AGENT_PLATFORM_LIVE_REGION)/gemini-live-2.5-flash-preview-native-audio",
                backend = GenerativeBackend.agentPlatform(location = AGENT_PLATFORM_LIVE_REGION),
                modelName = "gemini-live-2.5-flash-preview-native-audio"
            )
        )
    }

    private val _state = MutableStateFlow(LiveVoiceState())
    val state: StateFlow<LiveVoiceState> = _state.asStateFlow()

    private val sessionLock = Any()

    @Volatile
    private var activeSession: LiveSession? = null
    private var sessionJob: Job? = null
    private var timeoutJob: Job? = null
    private val cleanupScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val sessionToken = AtomicLong(0L)

    fun hasMicPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    fun start(
        voice: MeyaVoice,
        language: MeyaLanguage,
        allowCloudAi: Boolean,
        allowCloudVoice: Boolean,
        dataProvider: () -> PersistedAppData,
        onSaveLiveCommitment: (name: String, startDate: LocalDate, category: String, pending: PendingLiveOffer) -> Unit = { _, _, _, _ -> },
        onSaveLiveExpense: (amountPaise: Long, category: ExpenseCategory, note: String) -> Unit = { _, _, _ -> }
    ) {
        stop()
        if (!allowCloudAi || !allowCloudVoice) {
            _state.value = LiveVoiceState(
                status = LiveVoiceStatus.CONSENT_REQUIRED,
                voiceName = voice.voiceName,
                languageLabel = language.displayName,
                errorMessage = "Talk to Meya (Live) streams your microphone audio to Gemini Live and shares non-private spending totals & non-private subscriptions via Kotlin tools (private scans & private subscriptions are always excluded). Approve below to start."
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

        val token = sessionToken.incrementAndGet()
        _state.value = LiveVoiceState(
            status = LiveVoiceStatus.CONNECTING,
            voiceName = voice.voiceName,
            languageLabel = language.displayName
        )

        sessionJob = scope.launch(Dispatchers.IO) {
            val config = liveGenerationConfig {
                responseModality = ResponseModality.AUDIO
                // Live API models automatically follow the language requested in systemInstruction
                // and do not support an explicit languageCode in SpeechConfig.
                speechConfig = SpeechConfig(voice = Voice(voice.voiceName))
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
                        "(get_spending_summary, get_active_subscriptions, get_recent_offer_scans, calculate_offer_cost, " +
                        "analyze_spoken_offer, confirm_save_subscription, log_spoken_expense) and read back the exact numbers they return. " +
                        "When a user describes an offer, call analyze_spoken_offer with the offer name and full spoken offer text, " +
                        "read the exact Kotlin-calculated real cost, breakdown, tax/fee/auto-renew status aloud, and ask them to tap 'Confirm & Save to Subscriptions' on screen if they want to save it. " +
                        "If the user wants to adjust name, category, or start date before saving, call confirm_save_subscription to update the on-screen confirmation card, then ask them to tap Confirm on screen. " +
                        "When the user wants to log an expense, call log_spoken_expense to stage the confirmation card on screen and ask them to tap 'Confirm & Log Expense' on screen."
                )
            }

            var connectedSession: LiveSession? = null
            var connectedModel: String? = null
            var firstError: Throwable? = null
            var lastError: Throwable? = null
            for (candidate in liveCandidates) {
                if (!coroutineContext.isActive || sessionToken.get() != token) return@launch
                try {
                    val ai = Firebase.ai(
                        backend = candidate.backend,
                        useLimitedUseAppCheckTokens = true
                    )
                    val liveModel = ai.liveModel(
                        modelName = candidate.modelName,
                        generationConfig = config,
                        tools = tools,
                        systemInstruction = systemPrompt
                    )
                    val session = liveModel.connect()
                    if (!coroutineContext.isActive || sessionToken.get() != token) {
                        runCatching { session.close() }
                        return@launch
                    }
                    connectedSession = session
                    connectedModel = candidate.modelName
                    break
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    if (firstError == null) firstError = e
                    lastError = e
                    Log.w(TAG, "Gemini Live connect (${candidate.label}) failed: ${e.message}")
                }
            }

            val session = connectedSession
            val modelName = connectedModel
            if (session == null || modelName == null) {
                if (sessionToken.get() == token) {
                    _state.update {
                        it.copy(
                            status = LiveVoiceStatus.ERROR,
                            errorMessage = firstError?.message
                                ?: lastError?.message
                                ?: "Could not connect to Gemini Live right now."
                        )
                    }
                }
                return@launch
            }

            val published = synchronized(sessionLock) {
                if (sessionToken.get() != token) {
                    false
                } else {
                    activeSession = session
                    true
                }
            }
            if (!published) {
                cleanupScope.launch { runCatching { session.close() } }
                return@launch
            }
            val totalSecs = (MAX_SESSION_MS / 1_000L).toInt()
            _state.update {
                it.copy(
                    status = LiveVoiceStatus.ACTIVE,
                    activeModel = modelName,
                    remainingSeconds = totalSecs,
                    errorMessage = null
                )
            }
            Log.i(TAG, "Connected Gemini Live session on $modelName (${voice.voiceName} · ${language.bcp47})")

            // Auto-stop after 3 minutes using monotonic elapsedRealtime(), update countdown every second, or stop on server close.
            timeoutJob?.cancel()
            val localTimeoutJob = scope.launch(Dispatchers.IO) {
                val startMs = SystemClock.elapsedRealtime()
                val deadlineMs = startMs + MAX_SESSION_MS
                while (coroutineContext.isActive && sessionToken.get() == token) {
                    val nowMs = SystemClock.elapsedRealtime()
                    val remainingMs = (deadlineMs - nowMs).coerceAtLeast(0L)
                    val remainingSec = ((remainingMs + 999L) / 1_000L).toInt().coerceIn(0, totalSecs)
                    if (remainingMs <= 0L) {
                        stop()
                        return@launch
                    }
                    _state.update { cur ->
                        if (sessionToken.get() == token && cur.status == LiveVoiceStatus.ACTIVE && cur.remainingSeconds != remainingSec) {
                            cur.copy(remainingSeconds = remainingSec)
                        } else cur
                    }
                    // Give startAudioConversation a brief 1.5s grace window before checking audio loop liveness.
                    if (nowMs - startMs >= 1_500L) {
                        val closed = runCatching { session.isClosed() || !session.isAudioConversationActive() }.getOrDefault(false)
                        if (closed) {
                            synchronized(sessionLock) {
                                if (activeSession === session) activeSession = null
                            }
                            runCatching { session.stopAudioConversation() }
                            runCatching { session.close() }
                            if (sessionToken.get() == token) {
                                _state.update {
                                    it.copy(
                                        status = LiveVoiceStatus.ERROR,
                                        errorMessage = "Live voice connection ended. Tap Talk live to reconnect."
                                    )
                                }
                            }
                            return@launch
                        }
                    }
                    delay(1_000L)
                }
            }
            timeoutJob = localTimeoutJob

            try {
                // Note: In firebase-ai 18.2.0, startAudioConversation() launches internal audio/network
                // coroutines asynchronously and returns immediately. Keep activeSession open until
                // stop(), timeoutJob, or an exception tears it down.
                session.startAudioConversation(
                    functionCallHandler = { call ->
                        handleToolCall(
                            call = call,
                            token = token,
                            data = dataProvider()
                        )
                    },
                    transcriptHandler = { userTx, modelTx ->
                        if (sessionToken.get() == token) {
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
                    }
                )
                // If stop() raced while startAudioConversation() was starting internal jobs, tear down immediately.
                val cancelledDuringStart = synchronized(sessionLock) {
                    if (sessionToken.get() != token) {
                        if (activeSession === session) activeSession = null
                        true
                    } else {
                        false
                    }
                }
                if (cancelledDuringStart) {
                    localTimeoutJob.cancel()
                    synchronized(sessionLock) {
                        if (timeoutJob === localTimeoutJob) timeoutJob = null
                    }
                    cleanupScope.launch {
                        runCatching { session.stopAudioConversation() }
                        runCatching { session.close() }
                    }
                }
            } catch (e: CancellationException) {
                localTimeoutJob.cancel()
                synchronized(sessionLock) {
                    if (timeoutJob === localTimeoutJob) timeoutJob = null
                    if (activeSession === session) {
                        activeSession = null
                    }
                }
                cleanupScope.launch {
                    runCatching { session.stopAudioConversation() }
                    runCatching { session.close() }
                }
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Gemini Live ($modelName) failed to start audio conversation: ${e.message}")
                localTimeoutJob.cancel()
                synchronized(sessionLock) {
                    if (timeoutJob === localTimeoutJob) timeoutJob = null
                    if (activeSession === session) {
                        activeSession = null
                    }
                }
                cleanupScope.launch {
                    runCatching { session.stopAudioConversation() }
                    runCatching { session.close() }
                }
                if (sessionToken.get() == token) {
                    _state.update {
                        it.copy(
                            status = LiveVoiceStatus.ERROR,
                            errorMessage = e.message ?: "Live voice session ended unexpectedly."
                        )
                    }
                }
            }
        }
    }

    fun stop() {
        val sess = synchronized(sessionLock) {
            sessionToken.incrementAndGet()
            val current = activeSession
            activeSession = null
            current
        }
        timeoutJob?.cancel()
        timeoutJob = null
        sessionJob?.cancel()
        sessionJob = null
        if (sess != null) {
            cleanupScope.launch {
                runCatching { sess.stopAudioConversation() }
                runCatching { sess.close() }
            }
        }
        _state.update {
            it.copy(
                status = LiveVoiceStatus.IDLE,
                activeModel = null,
                userTranscript = "",
                meyaTranscript = "",
                lastToolUsed = null,
                pendingLiveOffer = null,
                pendingLiveExpense = null,
                errorMessage = null
            )
        }
    }

    fun dismissError() {
        _state.update { it.copy(status = LiveVoiceStatus.IDLE, errorMessage = null) }
    }

    fun claimPendingExpenseForSave(expectedId: String? = null): PendingLiveExpense? {
        while (true) {
            val current = _state.value
            val pending = current.pendingLiveExpense ?: return null
            if (expectedId != null && pending.id != expectedId) return null
            if (pending.saved) return null
            val claimed = pending.copy(saved = true)
            if (_state.compareAndSet(current, current.copy(pendingLiveExpense = claimed))) {
                return claimed
            }
        }
    }

    fun claimPendingOfferForSave(
        expectedId: String? = null,
        nameOverride: String? = null,
        categoryOverride: String? = null,
        startDateOverride: String? = null
    ): PendingLiveOffer? {
        while (true) {
            val current = _state.value
            val pending = current.pendingLiveOffer ?: return null
            if (expectedId != null && pending.id != expectedId) return null
            if (pending.saved) return null
            if (Finance.commitmentCost(pending.terms).total == null) return null
            val claimed = pending.copy(
                offerName = nameOverride?.takeIf { it.isNotBlank() } ?: pending.offerName,
                category = categoryOverride?.takeIf { it.isNotBlank() } ?: pending.category,
                startDateIso = startDateOverride?.takeIf { it.isNotBlank() } ?: pending.startDateIso,
                saved = true
            )
            if (_state.compareAndSet(current, current.copy(pendingLiveOffer = claimed))) {
                return claimed
            }
        }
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
            description = "Calculate exact integer-paise total commitment cost for a monthly offer in Kotlin and update the live offer card on screen.",
            parameters = mapOf(
                "offer_name" to Schema.string("Optional short name of the offer or service, e.g. 'FitZone Gym'."),
                "price_rupees" to Schema.double("Monthly price in rupees."),
                "months" to Schema.integer("Minimum commitment length in months."),
                "tax_percent" to Schema.double("Excluded GST/tax percentage, e.g. 18. Omit if unknown."),
                "cancellation_fee" to Schema.double("Early cancellation fee in rupees, if stated."),
                "cancel_after_months" to Schema.integer("Optional early-cancel month strictly less than months.")
            ),
            optionalParameters = listOf("offer_name", "tax_percent", "cancellation_fee", "cancel_after_months")
        ),
        FunctionDeclaration(
            name = "analyze_spoken_offer",
            description = "Locally extract and sanitize offer terms from a user's spoken offer description, compute exact integer-paise real cost in Kotlin, and update the live offer card on screen.",
            parameters = mapOf(
                "offer_name" to Schema.string("Short name of the offer or service, e.g. 'FitZone Gym'."),
                "offer_text" to Schema.string("Spoken offer details including price, billing period, minimum commitment, GST/tax, cancellation fee, and auto-renewal."),
                "price_rupees" to Schema.double("Optional numeric advertised price in rupees if spoken by the user."),
                "months" to Schema.integer("Optional numeric commitment length in months if spoken by the user."),
                "tax_percent" to Schema.double("Optional excluded GST/tax percentage if spoken by the user, e.g. 18."),
                "cancellation_fee" to Schema.double("Optional early-cancellation fee in rupees if spoken by the user.")
            ),
            optionalParameters = listOf("price_rupees", "months", "tax_percent", "cancellation_fee")
        ),
        FunctionDeclaration(
            name = "confirm_save_subscription",
            description = "Stage or update the pending subscription confirmation card on screen (name, category, start date). The user must tap 'Confirm & Save to Subscriptions' on screen to persist.",
            parameters = mapOf(
                "name" to Schema.string("Subscription name to display on the confirmation card."),
                "category" to Schema.string("Optional category such as Fitness, Streaming, Software, Telecom, or Subscriptions."),
                "start_date_iso" to Schema.string("Optional start date in YYYY-MM-DD format; defaults to today.")
            ),
            optionalParameters = listOf("category", "start_date_iso")
        ),
        FunctionDeclaration(
            name = "log_spoken_expense",
            description = "Stage a spoken expense confirmation card in integer paise on screen. The user must tap 'Confirm & Log Expense' on screen to persist.",
            parameters = mapOf(
                "amount_rupees" to Schema.double("Expense amount in rupees, positive and at most 1,000,000,000."),
                "category" to Schema.string("Expense category: Groceries, Transport, Eating out, or Other."),
                "note" to Schema.string("Short note describing the expense.")
            )
        )
    )

    private fun handleToolCall(
        call: FunctionCallPart,
        token: Long,
        data: PersistedAppData
    ): FunctionResponsePart {
        // Log tool name only (never raw financial amounts, notes, or spoken offer text).
        Log.i(TAG, "Executing Kotlin tool: ${call.name}")
        if (sessionToken.get() == token) {
            _state.update { it.copy(lastToolUsed = call.name) }
        }

        val responseJson: JsonObject = runCatching {
            when (call.name) {
                "get_spending_summary" -> buildSpendingJson(call, data.expenses)
                "get_active_subscriptions" -> buildSubscriptionsJson(data.commitments)
                "get_recent_offer_scans" -> buildScansJson(data.scans)
                "calculate_offer_cost" -> buildCalculatedOfferJson(call, token)
                "analyze_spoken_offer" -> buildAnalyzeSpokenOfferJson(call, token)
                "confirm_save_subscription" -> buildConfirmSaveSubscriptionJson(call, token)
                "log_spoken_expense" -> buildLogSpokenExpenseJson(call, token)
                else -> buildJsonObject { put("error", "Unknown tool: ${call.name}") }
            }
        }.getOrElse { err ->
            if (err is CancellationException) throw err
            Log.w(TAG, "Tool ${call.name} failed: ${err.message}", err)
            buildJsonObject {
                put("error", err.message ?: "Tool execution failed.")
            }
        }
        return FunctionResponsePart(name = call.name, response = responseJson, id = call.id)
    }

    private fun buildSpendingJson(call: FunctionCallPart, expenses: List<Expense>): JsonObject {
        val q = (call.args["query"] as? JsonPrimitive)?.contentOrNull?.ifBlank { "total" } ?: "total"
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
        // Strictly exclude commitments saved from Private scans or Live voice privacy boundaries.
        val active = commitments.filter { !it.isPrivate && it.schedule?.isActive() == true }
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

    private fun formatCurrencyAmount(currency: Currency?, amount: Double): String? {
        val prefix = when (currency) {
            Currency.INR -> "₹"
            Currency.USD -> "US$"
            Currency.AUD -> "A$"
            Currency.OTHER, null -> return null
        }
        return "$prefix${Finance.plain(amount)}"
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
                        s.terms.currency?.let { put("currency", it.wireName) }
                        put("real_cost_inr", cost.total?.let { Finance.formatINR(it) } ?: "Needs user input")
                        put("tax_unknown", cost.taxUnknown || s.terms.taxExcludedPercent == null)
                        s.terms.cancellationFee?.let { fee ->
                            formatCurrencyAmount(s.terms.currency, fee)?.let { put("cancellation_fee", it) }
                        }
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

    private fun buildCalculatedOfferJson(call: FunctionCallPart, token: Long): JsonObject {
        val price = (call.args["price_rupees"] as? JsonPrimitive)?.doubleOrNull
        val months = (call.args["months"] as? JsonPrimitive)?.intOrNull
        val tax = (call.args["tax_percent"] as? JsonPrimitive)?.doubleOrNull
        val fee = (call.args["cancellation_fee"] as? JsonPrimitive)?.doubleOrNull
        val cancelAfterMonths = (call.args["cancel_after_months"] as? JsonPrimitive)?.intOrNull
        val explicitName = (call.args["offer_name"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
        if (price == null || months == null || !price.isFinite() || price <= 0.0 || months <= 0) {
            return buildJsonObject { put("error", "Need positive price_rupees and months.") }
        }
        val validTax = tax?.takeIf { it.isFinite() && it >= 0.0 }
        val validFee = fee?.takeIf { it.isFinite() && it >= 0.0 }
        val rawText = buildString {
            append("₹${Finance.plain(price)}/month for $months months")
            validTax?.let { append(" plus ${Finance.plain(it)}% GST") }
            validFee?.let { append(". Cancellation fee ₹${Finance.plain(it)}") }
        }
        val terms = OfferTerms(
            currency = Currency.INR,
            advertisedPrice = price,
            billingPeriod = BillingPeriod.MONTHLY,
            minimumCommitmentMonths = months,
            taxExcludedPercent = validTax,
            cancellationFee = validFee
        )
        val cost = Finance.commitmentCost(terms)
        val existing = _state.value.pendingLiveOffer
        val offerName = explicitName.ifBlank { existing?.offerName?.takeIf { it.isNotBlank() } ?: "Spoken offer" }
        val pending = PendingLiveOffer(
            offerName = offerName,
            rawText = existing?.rawText?.takeIf { it.isNotBlank() } ?: rawText,
            terms = terms,
            cost = cost,
            category = existing?.category ?: "Subscriptions",
            saved = false
        )
        if (sessionToken.get() == token) {
            _state.update { it.copy(pendingLiveOffer = pending) }
        }
        return buildJsonObject {
            put("offer_name", offerName)
            put("real_cost_inr", cost.total?.let { Finance.formatINR(it) } ?: "unknown")
            put("tax_unknown", cost.taxUnknown || terms.taxExcludedPercent == null)
            put("breakdown", Finance.breakdownText(terms, cost))
            if (cost.tax > 0L) put("tax_inr", Finance.formatINR(cost.tax))
            if (cancelAfterMonths != null && cancelAfterMonths in 1 until months) {
                Finance.earlyCancelCost(terms, cancelAfterMonths)?.let {
                    put("early_cancel_after_months", cancelAfterMonths)
                    put("early_cancel_total_inr", Finance.formatINR(it))
                }
            }
            put("card_updated", true)
        }
    }

    private fun buildAnalyzeSpokenOfferJson(call: FunctionCallPart, token: Long): JsonObject {
        val offerName = (call.args["offer_name"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
            .ifBlank { "Spoken offer" }
        val offerText = (call.args["offer_text"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
        if (offerText.isBlank()) {
            return buildJsonObject { put("error", "Need offer_text describing the offer price and terms.") }
        }

        val cleanText = PromptInjectionFilter.clean(offerText).cleaned.ifBlank { offerText }
        // Run strictly local extraction (on-device Gemini Nano if available, else local deterministic regex)
        // so spoken private text never triggers a second cloud call.
        val onDeviceOutcome = runBlocking {
            withTimeoutOrNull(4_000L) {
                runCatching {
                    extractor.extractOffer(
                        rawText = cleanText,
                        mode = ScanMode.PRIVATE,
                        cloudApproved = false,
                        allowCloudSetting = false
                    )
                }.onFailure { err ->
                    if (err is CancellationException) throw err
                }.getOrNull()
            }
        }
        val extracted = onDeviceOutcome?.terms ?: TermsSanitizer.sanitize(extractSpokenOfferLocally(cleanText), cleanText)
        // Merge any explicit structured numeric arguments passed by Gemini Live when spoken text omitted currency/symbols.
        val argPrice = (call.args["price_rupees"] as? JsonPrimitive)?.doubleOrNull?.takeIf { it.isFinite() && it > 0.0 }
        val argMonths = (call.args["months"] as? JsonPrimitive)?.intOrNull?.takeIf { it > 0 }
        val argTax = (call.args["tax_percent"] as? JsonPrimitive)?.doubleOrNull?.takeIf { it.isFinite() && it >= 0.0 }
        val argFee = (call.args["cancellation_fee"] as? JsonPrimitive)?.doubleOrNull?.takeIf { it.isFinite() && it >= 0.0 }
        val terms = extracted.copy(
            currency = extracted.currency ?: if (argPrice != null) Currency.INR else null,
            advertisedPrice = extracted.advertisedPrice ?: argPrice,
            billingPeriod = extracted.billingPeriod ?: if (argPrice != null) BillingPeriod.MONTHLY else null,
            minimumCommitmentMonths = extracted.minimumCommitmentMonths ?: argMonths,
            taxExcludedPercent = extracted.taxExcludedPercent ?: argTax,
            cancellationFee = extracted.cancellationFee ?: argFee
        )
        val cost = Finance.commitmentCost(terms)

        val pending = PendingLiveOffer(
            offerName = offerName,
            rawText = offerText,
            terms = terms,
            cost = cost,
            saved = false
        )
        if (sessionToken.get() == token) {
            _state.update { it.copy(pendingLiveOffer = pending) }
        }

        val breakdown = Finance.breakdownText(terms, cost)
        return buildJsonObject {
            put("offer_name", offerName)
            put("real_cost_inr", cost.total?.let { Finance.formatINR(it) } ?: "Needs user input")
            put("breakdown", breakdown)
            put("tax_unknown", cost.taxUnknown || terms.taxExcludedPercent == null)
            put(
                "cancellation_fee",
                cost.conditionalFee?.let { Finance.formatINR(it, alwaysShowPaise = false) }
                    ?: terms.cancellationFee?.let { formatCurrencyAmount(terms.currency, it) }
                    ?: "not stated"
            )
            put("auto_renews", terms.autoRenews?.toString() ?: "not stated")
            put(
                "missing_fields",
                buildJsonArray {
                    cost.missing.forEach { add(JsonPrimitive(it)) }
                }
            )
            put("prompt_for_user", "Read this back and ask if the user wants to confirm and save to Subscriptions.")
        }
    }

    private fun parseValidStartDate(raw: String?): LocalDate? {
        val parsed = raw?.takeIf { it.isNotBlank() }
            ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            ?: return null
        val today = LocalDate.now()
        return parsed.takeIf { !it.isBefore(today.minusYears(5)) && !it.isAfter(today.plusYears(5)) }
    }

    private fun buildConfirmSaveSubscriptionJson(
        call: FunctionCallPart,
        token: Long
    ): JsonObject {
        val pending = _state.value.pendingLiveOffer
            ?: return buildJsonObject {
                put("status", "error")
                put("message", "No analyzed offer is pending. Call analyze_spoken_offer first.")
            }

        val nameArg = (call.args["name"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
        val categoryArg = (call.args["category"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
        val startDateRaw = (call.args["start_date_iso"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()

        val effectiveName = nameArg.ifBlank { pending.offerName }
        val effectiveCategory = categoryArg.ifBlank { pending.category }
        val startDate = parseValidStartDate(startDateRaw)
            ?: parseValidStartDate(pending.startDateIso)
            ?: LocalDate.now()

        val cost = Finance.commitmentCost(pending.terms)
        if (cost.total == null) {
            return buildJsonObject {
                put("status", "incomplete")
                put(
                    "missing_fields",
                    buildJsonArray { cost.missing.forEach { add(JsonPrimitive(it)) } }
                )
                put("message", "Cannot save yet because required cost fields are missing. Ask the user to tap Open full Reveal.")
            }
        }

        if (pending.saved) {
            return buildJsonObject {
                put("status", "saved")
                put("name", effectiveName)
                put("start_date", startDate.toString())
                put("note", "Already saved to Subscriptions.")
            }
        }

        // Security invariant: never persist subscriptions autonomously from voice tool calls;
        // always stage the on-screen card and require the user's explicit tap on Confirm.
        if (sessionToken.get() == token) {
            _state.update { cur ->
                cur.copy(
                    pendingLiveOffer = cur.pendingLiveOffer?.copy(
                        offerName = effectiveName,
                        category = effectiveCategory,
                        startDateIso = startDate.toString()
                    )
                )
            }
        }

        return buildJsonObject {
            put("status", "awaiting_user_tap")
            put("name", effectiveName)
            put("category", effectiveCategory)
            put("start_date", startDate.toString())
            put("real_cost_inr", Finance.formatINR(cost.total))
            put("message", "Card updated on screen. Ask the user to tap 'Confirm & Save to Subscriptions' to save it.")
        }
    }

    private fun buildLogSpokenExpenseJson(
        call: FunctionCallPart,
        token: Long
    ): JsonObject {
        val amountRupees = (call.args["amount_rupees"] as? JsonPrimitive)?.doubleOrNull
        val categoryRaw = (call.args["category"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
        val noteRaw = (call.args["note"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()

        if (amountRupees == null || !amountRupees.isFinite() || amountRupees <= 0.0 || amountRupees > 1_000_000_000.0) {
            return buildJsonObject {
                put("status", "error")
                put("message", "Need a valid positive amount_rupees up to 1,000,000,000.")
            }
        }

        val amountPaise = Finance.roundHalfUp(amountRupees * 100.0).roundToLong()
        if (amountPaise <= 0L) {
            return buildJsonObject {
                put("status", "error")
                put("message", "Expense amount must be at least ₹0.01.")
            }
        }
        val expenseCategory = ExpenseCategory.fromString(categoryRaw.ifBlank { noteRaw })
        val effectiveNote = noteRaw.ifBlank { expenseCategory.label }
        val formattedAmount = Finance.formatINR(amountPaise, alwaysShowPaise = false)

        // Security invariant: never persist expenses autonomously from voice tool calls;
        // always stage the confirmation card and require an explicit tap on Confirm.
        if (sessionToken.get() == token) {
            _state.update {
                it.copy(
                    pendingLiveExpense = PendingLiveExpense(
                        amountPaise = amountPaise,
                        category = expenseCategory,
                        note = effectiveNote,
                        saved = false
                    )
                )
            }
        }

        return buildJsonObject {
            put("status", "awaiting_user_tap")
            put("amount_inr", formattedAmount)
            put("category", expenseCategory.label)
            put("note", effectiveNote)
            put("message", "Expense card staged on screen. Ask the user to tap 'Confirm & Log Expense' to save it.")
        }
    }

    /**
     * Deterministic local offer extractor for spoken/written offers when on-device Gemini Nano
     * isn't available. Every extracted field carries a verbatim substring quote from [cleanText]
     * so [TermsSanitizer.sanitize] grounds and verifies all fields identically to normal scans.
     */
    private fun extractSpokenOfferLocally(cleanText: String): OfferTerms {
        val evidence = mutableListOf<TermEvidence>()
        val currency = when {
            Regex("₹|rs\\.?\\s?\\d|rupees?|inr", RegexOption.IGNORE_CASE).containsMatchIn(cleanText) -> Currency.INR
            Regex("us\\$|usd", RegexOption.IGNORE_CASE).containsMatchIn(cleanText) -> Currency.USD
            Regex("a\\$|aud", RegexOption.IGNORE_CASE).containsMatchIn(cleanText) -> Currency.AUD
            // Spoken Indian offers often omit "rupees" when mentioning GST (e.g. "1,999 per month plus 18% GST")
            Regex("\\bgst\\b", RegexOption.IGNORE_CASE).containsMatchIn(cleanText) -> Currency.INR
            else -> null
        }
        if (currency != null) {
            val curEvidence = Regex(
                "(?:₹|rs\\.?|inr|us\\$|usd|a\\$|aud)\\s?[\\d,]+(?:\\.\\d+)?(?:/\\w+|\\s+per\\s+\\w+)?|[\\d,]+(?:\\.\\d+)?\\s*rupees?",
                RegexOption.IGNORE_CASE
            ).find(cleanText)?.value
                ?: Regex("₹|rs\\.?\\s?\\d|rupees?|inr|us\\$|usd|a\\$|aud|\\bgst\\b", RegexOption.IGNORE_CASE).find(cleanText)?.value
            curEvidence?.let { evidence.add(TermEvidence("currency", it)) }
        }

        val firstMonthIntro = Regex(
            "(?:first\\s+month\\s*(?:₹|rs\\.?\\s?)?([\\d,]+(?:\\.\\d+)?)(?:\\s*rupees?)?|(?:₹|rs\\.?\\s?)?([\\d,]+(?:\\.\\d+)?)\\s*(?:rupees?\\s*)?(?:/\\s*(?:month|mo)|per month|a month|monthly)\\s*for\\s+the\\s+first\\s+(\\d+)\\s+months?)",
            RegexOption.IGNORE_CASE
        ).find(cleanText)
        val thenPriceMatch = Regex(
            "then\\s*(?:₹|rs\\.?\\s?)?\\s*([\\d,]+(?:\\.\\d+)?)(?:\\s*rupees?)?(?:\\s*/\\s*(?:month|year)|\\s+(?:per|a)\\s+(?:month|year))?",
            RegexOption.IGNORE_CASE
        ).find(cleanText)
        val isFirstMonthOnly = Regex("first\\s+month", RegexOption.IGNORE_CASE).containsMatchIn(cleanText)

        var introPrice: Double? = null
        var introMonths: Int? = null
        if (firstMonthIntro != null) {
            val amountStr = firstMonthIntro.groupValues[1].ifEmpty { firstMonthIntro.groupValues[2] }
            introPrice = amountStr.replace(",", "").toDoubleOrNull()
            introMonths = firstMonthIntro.groupValues[3].toIntOrNull() ?: 1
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
            Regex("[^.\\n]*(?:cancel(?:lation)?|termination|exit|penalty|joining|registration|maintenance|deposit)\\s+(?:fee|charge|penalty|cost)[^.\\n]*", RegexOption.IGNORE_CASE),
            " "
        )

        val periodBoundPriceMatch = Regex(
            "(?:₹|rs\\.?\\s?|inr\\s?)\\s*([\\d,]+(?:\\.\\d+)?)\\s*(?:/\\s*(month|year|mo|yr)|(?:per|a)\\s+(month|year)|\\b(monthly|yearly|annually)\\b)",
            RegexOption.IGNORE_CASE
        ).find(priceSearchText) ?: Regex(
            "([\\d,]+(?:\\.\\d+)?)\\s*(?:rupees?|inr)\\s*(?:/\\s*(?:month|year|mo|yr)|(?:per|a)\\s+(?:month|year)|\\b(?:monthly|yearly|annually)\\b)",
            RegexOption.IGNORE_CASE
        ).find(priceSearchText) ?: Regex(
            "(?<!\\d)([\\d,]+(?:\\.\\d+)?)\\s*(?:/\\s*(?:month|year|mo|yr)|(?:per|a)\\s+(?:month|year)|\\b(?:monthly|yearly|annually)\\b)",
            RegexOption.IGNORE_CASE
        ).find(priceSearchText)
        val labelledPriceMatch = Regex(
            "(?:price|cost|plan|membership|subscription|billed|billing|pay|total)\\s+(?:is\\s+|of\\s+|at\\s+)?(?:₹|rs\\.?\\s?|inr\\s?)?\\s*([\\d,]+(?:\\.\\d+)?)(?:\\s*rupees?)?",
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
            "[^.\\n]*?(?:(?:minimum\\s+commitment\\s+of\\s+|minimum\\s+term\\s+of\\s+|lock[- ]?in\\s+of\\s+|for\\s+(?:a\\s+)?)(?<!\\d)(\\d+)\\s+months?|(?<!\\d)(\\d+)[- ]months?\\s+(?:minimum|commitment|contract|term|lock[- ]?in|plan|membership))[^.\\n]*",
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
        val taxMatch = Regex(
            "[^.\\n]*(?:exclusive of|excluding|plus|\\+|excl\\.)\\s*(\\d+(?:\\.\\d+)?)\\s*(?:%|per ?cent)\\s*(?:GST|taxes?|vat)[^.\\n]*",
            RegexOption.IGNORE_CASE
        ).findAll(cleanText).firstOrNull { !feeTaxClauseRegex.containsMatchIn(it.value) }
        val tax = taxMatch?.groupValues?.getOrNull(1)?.toDoubleOrNull()
        if (tax != null && taxMatch != null) {
            evidence.add(TermEvidence("tax_excluded_percent", taxMatch.value.trim()))
        }

        val feeMatch = Regex(
            "[^.\\n]*(?:cancel(?:lation)?|termination|exit)[^.\\n]*?(?:fee|charge|penalty)[^.\\n]*?(?:₹|rs\\.?\\s?)\\s*([\\d,]+)[^.\\n]*",
            RegexOption.IGNORE_CASE
        ).find(cleanText) ?: Regex(
            "[^.\\n]*(?:cancel(?:lation)?|termination|exit)[^.\\n]*?(?:fee|charge|penalty)[^.\\n]*?([\\d,]+)\\s*rupees?[^.\\n]*",
            RegexOption.IGNORE_CASE
        ).find(cleanText) ?: Regex(
            "[^.\\n]*(?:₹|rs\\.?\\s?)\\s*([\\d,]+)[^.\\n]*?(?:cancel(?:lation)?|termination|exit)[^.\\n]*?(?:fee|charge|penalty)[^.\\n]*",
            RegexOption.IGNORE_CASE
        ).find(cleanText)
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

        return OfferTerms(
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
    }
}
