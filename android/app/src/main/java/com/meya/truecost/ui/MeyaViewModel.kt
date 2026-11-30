package com.meya.truecost.ui

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.meya.truecost.data.CloudConfig
import com.meya.truecost.data.DocumentScanner
import com.meya.truecost.data.ExtractionException
import com.meya.truecost.data.HybridOfferExtractor
import com.meya.truecost.data.LocalStore
import com.meya.truecost.data.LiveVoiceState
import com.meya.truecost.data.MeyaLiveVoiceAgent
import com.meya.truecost.data.MeyaSpeechPlayer
import com.meya.truecost.data.PendingLiveOffer
import com.meya.truecost.data.PersistedAppData
import com.meya.truecost.data.ReminderScheduler
import com.meya.truecost.data.SampleData
import com.meya.truecost.domain.AdComparison
import com.meya.truecost.domain.AskMeyaAnswer
import com.meya.truecost.domain.AuditFinding
import com.meya.truecost.domain.AuditResult
import com.meya.truecost.domain.ContractAuditor
import com.meya.truecost.domain.Expense
import com.meya.truecost.domain.ExpenseAnalytics
import com.meya.truecost.domain.ExpenseCategory
import com.meya.truecost.domain.ExpenseDraft
import com.meya.truecost.domain.Finance
import com.meya.truecost.domain.InferenceSourceKind
import com.meya.truecost.domain.LoadedDocument
import com.meya.truecost.domain.MeyaVoice
import com.meya.truecost.domain.OfferTerms
import com.meya.truecost.domain.PersonalInfoRedactor
import com.meya.truecost.domain.ScanMode
import com.meya.truecost.domain.ScanRecord
import com.meya.truecost.domain.SpeechScriptBuilder
import com.meya.truecost.domain.TermField
import com.meya.truecost.domain.TextChunker
import com.meya.truecost.domain.TrackedCommitment
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate
import java.util.UUID

enum class ConsentPurpose {
    OFFER_SCAN,
    DEEP_AUDIT
}

/**
 * Only redacted text (never raw unredacted Bitmaps) is staged for user approval before Cloud AI.
 */
data class PendingCloudConsent(
    val purpose: ConsentPurpose,
    val title: String,
    val subtitle: String,
    val originalText: String,
    val redaction: PersonalInfoRedactor.Result,
    val editedText: String,
    val mode: ScanMode,
    val offerName: String,
    val fromScreenshot: Boolean = false,
    val document: LoadedDocument? = null,
    val isSampleContract: Boolean = false
)

data class ActiveScanSession(
    val id: String = "scan-fitzone",
    val offerName: String = "FitZone Gym",
    val category: String = "Gym",
    val rawText: String = SampleData.FITZONE_OFFER_TEXT,
    val mode: ScanMode = ScanMode.PRIVATE,
    val fromScreenshot: Boolean = false,
    val terms: OfferTerms = SampleData.fitZoneTerms,
    val source: InferenceSourceKind = InferenceSourceKind.ON_DEVICE,
    val seconds: Double = 0.0,
    val readingStep: Int = 1,
    val removedInjections: List<String> = emptyList(),
    val errorMessage: String? = null
)

data class NavEvent(
    val id: String = UUID.randomUUID().toString(),
    val route: String? = null,
    val popReading: Boolean = false,
    val popConsent: Boolean = false,
    val popReadingOnly: Boolean = false
)

data class MeyaUiState(
    val activeScan: ActiveScanSession = ActiveScanSession(),
    val readingPreview: ActiveScanSession? = null,
    val hasRetryableFailedScan: Boolean = false,
    val pendingConsent: PendingCloudConsent? = null,
    val selectedPdf: LoadedDocument? = null,
    val selectedPdfOfferId: String? = null,
    val isSamplePdf: Boolean = false,
    val isPdfLoading: Boolean = false,
    val linkedAuditOffer: ScanRecord? = SampleData.initialScans.first(),
    val auditResult: AuditResult? = null,
    val expenseDraft: ExpenseDraft = ExpenseDraft(
        rawInput = "Spent ₹350 on vegetables today",
        amountPaise = 35000,
        suggestedCategory = ExpenseCategory.GROCERIES,
        note = "Vegetables"
    ),
    val askMeyaAnswer: AskMeyaAnswer? = null,
    val statusBanner: String? = null,
    val pendingNavEvent: NavEvent? = null
)

class MeyaViewModel(
    application: Application,
    private val savedStateHandle: SavedStateHandle
) : AndroidViewModel(application) {

    companion object {
        private const val KEY_ACTIVE_SCAN_ID = "active_scan_id"
        private val PAGE_HEADER_REGEX = Regex("(?m)^--- Page (\\d+) ---\\s*$")
    }

    private val store = LocalStore(application)
    private val extractor = HybridOfferExtractor(application)
    private val scanner = DocumentScanner(application)
    private val speechPlayer = MeyaSpeechPlayer(application, viewModelScope)
    private val liveVoiceAgent = MeyaLiveVoiceAgent(application, viewModelScope, extractor)
    private var activeWorkJob: Job? = null
    private var intakeImportJob: Job? = null
    private var pdfLoadJob: Job? = null
    private var pendingLiveStartJob: Job? = null
    private var pdfLoadSeq: Long = 0L
    private var expenseParseSeq: Long = 0L
    private var orphansReconciled: Boolean = false
    private val pdfStorageMutex = kotlinx.coroutines.sync.Mutex()

    /** Nullable until DataStore emits its first persisted snapshot, preventing NavHost startDestination flips. */
    val persisted: StateFlow<PersistedAppData?> = store.data.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = null
    )

    private val currentData: PersistedAppData
        get() = persisted.value ?: PersistedAppData()

    private val _ui = MutableStateFlow(MeyaUiState())
    val ui: StateFlow<MeyaUiState> = _ui.asStateFlow()

    init {
        // Restore activeScan by SavedStateHandle scan/commitment ID after process death so result & evidence screens never fall back to FitZone sample.
        viewModelScope.launch {
            persisted.collect { data ->
                if (data == null) return@collect
                if (!orphansReconciled) {
                    orphansReconciled = true
                    viewModelScope.launch {
                        pdfStorageMutex.withLock {
                            val latest = currentData
                            val referenced = buildSet {
                                latest.savedPdfs.forEach { add(it.localFilePath) }
                                latest.commitments.mapNotNull { it.contractPdfPath }.forEach { add(it) }
                            }
                            runCatching { scanner.reconcileOrphanedPdfs(referenced) }
                        }
                    }
                }
                val savedId = savedStateHandle.get<String>(KEY_ACTIVE_SCAN_ID) ?: return@collect
                if (_ui.value.activeScan.id != savedId) {
                    val rec = data.scans.firstOrNull { it.id == savedId }
                    if (rec != null) {
                        _ui.update {
                            it.copy(
                                activeScan = sessionFromScan(rec),
                                linkedAuditOffer = rec
                            )
                        }
                    } else {
                        data.commitments.firstOrNull { it.id == savedId }?.let { c ->
                            _ui.update {
                                it.copy(activeScan = sessionFromCommitment(c))
                            }
                        }
                    }
                }
            }
        }
    }

    private fun sessionFromScan(rec: ScanRecord) = ActiveScanSession(
        id = rec.id,
        offerName = rec.name,
        category = rec.category,
        rawText = rec.text,
        mode = rec.mode,
        terms = rec.terms,
        source = rec.source,
        seconds = rec.seconds,
        fromScreenshot = rec.fromScreenshot
    )

    private fun sessionFromCommitment(c: TrackedCommitment) = ActiveScanSession(
        id = c.id,
        offerName = c.name,
        category = c.category,
        rawText = c.text,
        mode = if (c.source == InferenceSourceKind.CLOUD) ScanMode.CLOUD else ScanMode.PRIVATE,
        terms = c.terms,
        source = c.source
    )

    /** Resolves a scan-bound destination's session by its route scanId (falling back to activeScan if omitted). */
    fun resolveSession(scanId: String?): ActiveScanSession {
        if (scanId.isNullOrBlank() || _ui.value.activeScan.id == scanId) return _ui.value.activeScan
        currentData.scans.firstOrNull { it.id == scanId }?.let { return sessionFromScan(it) }
        currentData.commitments.firstOrNull { it.id == scanId }?.let { return sessionFromCommitment(it) }
        return _ui.value.activeScan
    }

    val isSpeaking: StateFlow<Boolean> = speechPlayer.isSpeaking
    val speechSourceLabel: StateFlow<String?> = speechPlayer.activeSourceLabel
    val liveVoiceState: StateFlow<LiveVoiceState> = liveVoiceAgent.state
    val isCloudConfigured: Boolean get() = CloudConfig.isConfigured

    override fun onCleared() {
        speechPlayer.release()
        liveVoiceAgent.stop()
        super.onCleared()
    }

    fun startLiveVoice() {
        pendingLiveStartJob?.cancel()
        pendingLiveStartJob = null
        speechPlayer.stop()
        liveVoiceAgent.start(
            voice = currentData.selectedVoice,
            language = currentData.selectedLanguage,
            allowCloudAi = currentData.allowCloudAi,
            allowCloudVoice = currentData.allowLiveTalk,
            dataProvider = { currentData }
        )
    }

    fun enableCloudVoiceAndStartLive() {
        pendingLiveStartJob?.cancel()
        pendingLiveStartJob = viewModelScope.launch {
            if (!currentData.allowCloudAi) store.setAllowCloudAi(true)
            store.setAllowLiveTalk(true)
            speechPlayer.stop()
            liveVoiceAgent.start(
                voice = currentData.selectedVoice,
                language = currentData.selectedLanguage,
                allowCloudAi = true,
                allowCloudVoice = true,
                dataProvider = { currentData }
            )
        }
    }

    fun stopLiveVoice() {
        pendingLiveStartJob?.cancel()
        pendingLiveStartJob = null
        liveVoiceAgent.stop()
    }

    fun dismissLiveVoiceError() {
        liveVoiceAgent.dismissError()
    }

    fun saveLiveOfferAsCommitment(
        name: String,
        startDate: LocalDate,
        category: String,
        pending: PendingLiveOffer
    ) {
        if (Finance.commitmentCost(pending.terms).total == null) return
        val canRemind = currentData.remindersEnabled && hasNotificationPermission()
        val commitment = TrackedCommitment(
            id = "sub-${UUID.randomUUID().toString().take(8)}",
            name = name.ifBlank { pending.offerName },
            category = category.ifBlank { "Subscriptions" },
            text = pending.rawText,
            terms = pending.terms,
            source = InferenceSourceKind.ON_DEVICE,
            startDateIso = startDate.toString(),
            remindersOn = canRemind,
            isPrivate = true
        )
        viewModelScope.launch {
            store.updateCommitments { listOf(commitment) + it }
            if (canRemind) scheduleForCommitment(commitment)
            _ui.update { it.copy(statusBanner = "Saved ${commitment.name} to Subscriptions.") }
        }
    }

    fun confirmSavePendingLiveOffer(expectedId: String) {
        val claimed = liveVoiceAgent.claimPendingOfferForSave(expectedId = expectedId) ?: return
        val today = LocalDate.now()
        val startDate = claimed.startDateIso
            ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            ?.takeIf { !it.isBefore(today.minusYears(5)) && !it.isAfter(today.plusYears(5)) }
            ?: today
        saveLiveOfferAsCommitment(
            name = claimed.offerName,
            startDate = startDate,
            category = claimed.category,
            pending = claimed
        )
    }

    fun confirmSavePendingLiveExpense(expectedId: String) {
        val claimed = liveVoiceAgent.claimPendingExpenseForSave(expectedId = expectedId) ?: return
        confirmAndSaveExpense(claimed.amountPaise, claimed.category, claimed.note)
    }

    fun openPendingLiveOfferInReveal(): String? {
        val pending = liveVoiceAgent.state.value.pendingLiveOffer ?: return null
        liveVoiceAgent.stop()
        speechPlayer.stop()
        val scanId = "scan-${UUID.randomUUID().toString().take(8)}"
        val record = ScanRecord(
            id = scanId,
            name = pending.offerName,
            category = pending.category,
            text = pending.rawText,
            terms = pending.terms,
            source = InferenceSourceKind.ON_DEVICE,
            mode = ScanMode.PRIVATE
        )
        savedStateHandle[KEY_ACTIVE_SCAN_ID] = scanId
        _ui.update {
            it.copy(
                activeScan = sessionFromScan(record),
                linkedAuditOffer = record
            )
        }
        viewModelScope.launch {
            store.updateScans { listOf(record) + it }
        }
        val cost = Finance.commitmentCost(pending.terms)
        return if (cost.total == null) Routes.truecostNeedsInput(scanId) else Routes.truecostReveal(scanId)
    }

    fun hasNotificationPermission(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            getApplication(),
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun showBanner(message: String) {
        _ui.update { it.copy(statusBanner = message) }
    }

    fun stopSpeaking() {
        speechPlayer.stop()
    }

    fun setSelectedVoice(voice: MeyaVoice) {
        viewModelScope.launch { store.setSelectedVoice(voice) }
    }

    fun setSelectedLanguage(language: com.meya.truecost.domain.MeyaLanguage) {
        viewModelScope.launch { store.setSelectedLanguage(language) }
    }

    fun setAllowCloudVoice(allowed: Boolean) {
        viewModelScope.launch { store.setAllowCloudVoice(allowed) }
    }

    fun consumeNavEvent(eventId: String) {
        _ui.update { if (it.pendingNavEvent?.id == eventId) it.copy(pendingNavEvent = null) else it }
    }

    private fun emitNav(route: String? = null, popReading: Boolean = false, popConsent: Boolean = false, popReadingOnly: Boolean = false) {
        _ui.update { it.copy(pendingNavEvent = NavEvent(route = route, popReading = popReading, popConsent = popConsent, popReadingOnly = popReadingOnly)) }
    }

    /**
     * Product decision (documented in docs/Meya_Android_Design.md):
     * Settings -> "Allow Cloud Voice (Gemini TTS)" grants one-time standing consent for streaming
     * spoken summaries via Firebase AI Logic Gemini TTS in the user's chosen voice & language,
     * while Private scans ALWAYS stay strictly on-device.
     */
    fun toggleSpeakReveal(scanId: String? = null) {
        if (speechPlayer.isSpeaking.value) {
            speechPlayer.stop()
            return
        }
        val scan = resolveSession(scanId)
        val cost = Finance.commitmentCost(scan.terms)
        val lang = currentData.selectedLanguage
        val script = SpeechScriptBuilder.forReveal(scan.offerName, scan.terms, cost, lang)
        val englishScript = SpeechScriptBuilder.forReveal(scan.offerName, scan.terms, cost, com.meya.truecost.domain.MeyaLanguage.ENGLISH)
        val allowCloudSpeech = currentData.allowCloudAi && currentData.allowCloudVoice && scan.mode != ScanMode.PRIVATE
        speechPlayer.speak(
            plainScript = script,
            voice = currentData.selectedVoice,
            allowCloudAi = allowCloudSpeech,
            language = lang,
            englishFallbackScript = englishScript
        )
    }

    fun toggleSpeakAskMeya() {
        if (speechPlayer.isSpeaking.value) {
            speechPlayer.stop()
            return
        }
        val answer = _ui.value.askMeyaAnswer ?: return
        val lang = currentData.selectedLanguage
        val script = SpeechScriptBuilder.forAskMeya(answer, lang)
        val englishScript = SpeechScriptBuilder.forAskMeya(answer, com.meya.truecost.domain.MeyaLanguage.ENGLISH)
        val allowCloudSpeech = currentData.allowCloudAi && currentData.allowCloudVoice
        speechPlayer.speak(
            plainScript = script,
            voice = currentData.selectedVoice,
            allowCloudAi = allowCloudSpeech,
            language = lang,
            englishFallbackScript = englishScript
        )
    }

    fun toggleSpeakAuditResults() {
        if (speechPlayer.isSpeaking.value) {
            speechPlayer.stop()
            return
        }
        val result = _ui.value.auditResult ?: return
        val lang = currentData.selectedLanguage
        val script = SpeechScriptBuilder.forAuditResults(result, lang)
        val englishScript = SpeechScriptBuilder.forAuditResults(result, com.meya.truecost.domain.MeyaLanguage.ENGLISH)
        val allowCloudSpeech = currentData.allowCloudAi && currentData.allowCloudVoice
        speechPlayer.speak(
            plainScript = script,
            voice = currentData.selectedVoice,
            allowCloudAi = allowCloudSpeech,
            language = lang,
            englishFallbackScript = englishScript
        )
    }

    fun cancelIntakeImport() {
        intakeImportJob?.cancel()
        intakeImportJob = null
    }

    fun cancelActiveWork() {
        cancelIntakeImport()
        activeWorkJob?.cancel()
        activeWorkJob = null
        _ui.update { it.copy(readingPreview = null) }
    }

    fun cancelCloudConsent() {
        _ui.update { it.copy(pendingConsent = null) }
    }

    fun completeOnboarding() {
        viewModelScope.launch { store.setOnboardingComplete(true) }
    }

    fun setAllowCloudAi(allowed: Boolean) {
        viewModelScope.launch { store.setAllowCloudAi(allowed) }
    }

    fun setDefaultScanMode(mode: ScanMode) {
        viewModelScope.launch { store.setDefaultScanMode(mode) }
    }

    fun setRemindersEnabled(enabled: Boolean) {
        viewModelScope.launch {
            if (enabled && !hasNotificationPermission()) {
                _ui.update { it.copy(statusBanner = "Notification permission is blocked. Enable notifications in Android Settings.") }
                store.setRemindersEnabled(false)
                return@launch
            }
            store.setRemindersEnabled(enabled)
            val app = getApplication<Application>()
            if (!enabled) {
                currentData.commitments.forEach { ReminderScheduler.cancelReminder(app, it.id) }
            } else {
                currentData.commitments.filter { it.remindersOn }.forEach { scheduleForCommitment(it) }
            }
        }
    }

    fun clearBanner() {
        _ui.update { it.copy(statusBanner = null) }
    }

    fun openExistingScan(record: ScanRecord): String {
        speechPlayer.stop()
        savedStateHandle[KEY_ACTIVE_SCAN_ID] = record.id
        _ui.update {
            it.copy(
                activeScan = ActiveScanSession(
                    id = record.id,
                    offerName = record.name,
                    category = record.category,
                    rawText = record.text,
                    mode = record.mode,
                    terms = record.terms,
                    source = record.source,
                    seconds = record.seconds,
                    fromScreenshot = record.fromScreenshot
                ),
                linkedAuditOffer = record
            )
        }
        val cost = Finance.commitmentCost(record.terms)
        return if (cost.total == null) Routes.truecostNeedsInput(record.id) else Routes.truecostReveal(record.id)
    }

    fun startOfferScan(
        text: String,
        mode: ScanMode,
        offerName: String = "Scanned offer",
        fromScreenshot: Boolean = false,
        cloudApproved: Boolean = false,
        onNavigate: (route: String, popReading: Boolean) -> Unit,
        onErrorPop: () -> Unit
    ) {
        cancelActiveWork()
        speechPlayer.stop()
        if (text.isBlank()) {
            _ui.update { it.copy(statusBanner = "Paste or scan some offer text first.") }
            return
        }
        val scanId = "scan-${UUID.randomUUID().toString().take(8)}"
        savedStateHandle[KEY_ACTIVE_SCAN_ID] = scanId
        val initialSession = ActiveScanSession(
            id = scanId,
            offerName = offerName,
            rawText = text,
            mode = mode,
            fromScreenshot = fromScreenshot,
            readingStep = 1,
            errorMessage = null
        )
        _ui.update { it.copy(activeScan = initialSession, readingPreview = initialSession, hasRetryableFailedScan = false) }
        emitNav(route = Routes.TRUECOST_READING, popConsent = cloudApproved)

        activeWorkJob = viewModelScope.launch {
            _ui.update {
                it.copy(
                    activeScan = it.activeScan.copy(readingStep = 2),
                    readingPreview = it.readingPreview?.copy(readingStep = 2)
                )
            }
            try {
                val outcome = extractor.extractOffer(
                    rawText = text,
                    mode = mode,
                    cloudApproved = cloudApproved,
                    allowCloudSetting = currentData.allowCloudAi,
                    bitmap = null
                )
                val completed = _ui.value.activeScan.copy(
                    terms = outcome.terms,
                    source = outcome.source,
                    seconds = outcome.seconds,
                    readingStep = 3,
                    removedInjections = outcome.removedInjections
                )
                val record = ScanRecord(
                    id = scanId,
                    name = offerName,
                    text = text,
                    terms = outcome.terms,
                    source = outcome.source,
                    mode = mode,
                    seconds = outcome.seconds,
                    fromScreenshot = fromScreenshot
                )
                store.updateScans { listOf(record) + it }
                _ui.update { it.copy(activeScan = completed, readingPreview = null, linkedAuditOffer = record) }
                emitNav(route = Routes.truecostConfirm(scanId), popReading = true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: ExtractionException.NeedsCloudConsent) {
                val redaction = PersonalInfoRedactor.redact(e.cleanedText)
                _ui.update {
                    it.copy(
                        readingPreview = null,
                        pendingConsent = PendingCloudConsent(
                            purpose = ConsentPurpose.OFFER_SCAN,
                            title = offerName,
                            subtitle = "Cloud scan · ${e.cleanedText.split(Regex("\\s+")).size} words",
                            originalText = e.cleanedText,
                            redaction = redaction,
                            editedText = redaction.clean,
                            mode = mode,
                            offerName = offerName,
                            fromScreenshot = fromScreenshot
                        )
                    )
                }
                emitNav(route = Routes.CLOUD_CONSENT, popReading = true)
            } catch (e: ExtractionException.OnDeviceUnavailable) {
                _ui.update {
                    it.copy(
                        readingPreview = null,
                        hasRetryableFailedScan = true,
                        activeScan = it.activeScan.copy(errorMessage = e.message)
                    )
                }
                emitNav(route = Routes.TRUECOST_FALLBACK, popReading = true)
            } catch (e: Exception) {
                _ui.update {
                    it.copy(
                        readingPreview = null,
                        activeScan = it.activeScan.copy(errorMessage = e.message ?: "Scan failed"),
                        statusBanner = e.message ?: "Scan failed"
                    )
                }
                emitNav(popReadingOnly = true)
            }
        }
    }

    fun scanFromImageUri(
        uri: Uri,
        mode: ScanMode,
        onNavigate: (String, Boolean) -> Unit,
        onErrorPop: () -> Unit
    ) {
        cancelIntakeImport()
        intakeImportJob = viewModelScope.launch {
            try {
                runCatching { scanner.recognizeUri(uri) }
                    .onSuccess { text ->
                        if (text.isBlank()) {
                            _ui.update { it.copy(statusBanner = "No readable text found in that image.") }
                        } else {
                            startOfferScan(
                                text = text,
                                mode = mode,
                                offerName = "Screenshot offer",
                                fromScreenshot = true,
                                onNavigate = onNavigate,
                                onErrorPop = onErrorPop
                            )
                        }
                    }
                    .onFailure { err ->
                        if (err is CancellationException) throw err
                        _ui.update { it.copy(statusBanner = "OCR failed: ${err.message}") }
                    }
            } finally {
                deleteTempCameraScanIfOwned(uri)
            }
        }
    }

    private fun deleteTempCameraScanIfOwned(uri: Uri) {
        val app = getApplication<Application>()
        if (uri.authority != "${app.packageName}.fileprovider") return
        val name = uri.lastPathSegment ?: return
        val dir = java.io.File(app.cacheDir, "camera_scans")
        val target = java.io.File(dir, name)
        if (target.exists() && target.canonicalPath.startsWith(dir.canonicalPath)) {
            runCatching { target.delete() }
        }
    }

    fun scanFromCameraBitmap(
        bitmap: Bitmap,
        mode: ScanMode,
        onNavigate: (String, Boolean) -> Unit,
        onErrorPop: () -> Unit
    ) {
        cancelIntakeImport()
        intakeImportJob = viewModelScope.launch {
            runCatching { scanner.recognizeBitmap(bitmap) }
                .onSuccess { text ->
                    if (text.isBlank()) {
                        _ui.update { it.copy(statusBanner = "No readable text detected by camera OCR.") }
                    } else {
                        startOfferScan(
                            text = text,
                            mode = mode,
                            offerName = "Camera scan",
                            fromScreenshot = true,
                            onNavigate = onNavigate,
                            onErrorPop = onErrorPop
                        )
                    }
                }
                .onFailure { err ->
                    if (err is CancellationException) throw err
                    _ui.update { it.copy(statusBanner = "Camera OCR failed: ${err.message}") }
                }
        }
    }

    fun scanFromTextUri(
        uri: Uri,
        mode: ScanMode,
        onNavigate: (String, Boolean) -> Unit,
        onErrorPop: () -> Unit
    ) {
        cancelIntakeImport()
        intakeImportJob = viewModelScope.launch {
            runCatching { scanner.readPlainText(uri) }
                .onSuccess { text ->
                    startOfferScan(
                        text = text,
                        mode = mode,
                        offerName = "Imported offer",
                        onNavigate = onNavigate,
                        onErrorPop = onErrorPop
                    )
                }
                .onFailure { err ->
                    if (err is CancellationException) throw err
                    _ui.update { it.copy(statusBanner = err.message ?: "Could not read file") }
                }
        }
    }

    /**
     * Persists user edits on Confirm / Needs Input, rejecting non-finite Doubles before JSON serialization,
     * and clearing stale source evidence for any changed field.
     */
    fun updateActiveTerms(updated: OfferTerms, scanId: String? = null) {
        val safeUpdated = updated.copy(
            advertisedPrice = updated.advertisedPrice?.takeIf { it.isFinite() && it >= 0.0 },
            introPrice = updated.introPrice?.takeIf { it.isFinite() && it >= 0.0 },
            taxExcludedPercent = updated.taxExcludedPercent?.takeIf { it.isFinite() && it >= 0.0 },
            cancellationFee = updated.cancellationFee?.takeIf { it.isFinite() && it >= 0.0 }
        )
        val current = resolveSession(scanId)
        val old = current.terms
        val changedFields = TermField.entries.filter { field ->
            fieldValue(old, field) != fieldValue(safeUpdated, field)
        }.map { it.rawValue }.toSet()

        val cleanedEvidence = safeUpdated.evidence.filterNot { it.field in changedFields }
        val finalTerms = safeUpdated.copy(evidence = cleanedEvidence)

        _ui.update { state ->
            val nextActive = if (state.activeScan.id == current.id) state.activeScan.copy(terms = finalTerms) else state.activeScan
            val nextLinked = state.linkedAuditOffer?.let {
                if (it.id == current.id) it.copy(terms = finalTerms) else it
            }
            state.copy(
                activeScan = nextActive,
                linkedAuditOffer = nextLinked
            )
        }
        viewModelScope.launch {
            store.updateScans { scans ->
                scans.map { if (it.id == current.id) it.copy(terms = finalTerms) else it }
            }
        }
    }

    private fun fieldValue(t: OfferTerms, field: TermField): Any? = when (field) {
        TermField.CURRENCY -> t.currency
        TermField.ADVERTISED_PRICE -> t.advertisedPrice
        TermField.BILLING_PERIOD -> t.billingPeriod
        TermField.MINIMUM_COMMITMENT_MONTHS -> t.minimumCommitmentMonths
        TermField.INTRO_PRICE -> t.introPrice
        TermField.INTRO_MONTHS -> t.introMonths
        TermField.TAX_EXCLUDED_PERCENT -> t.taxExcludedPercent
        TermField.CANCELLATION_FEE -> t.cancellationFee
        TermField.AUTO_RENEWS -> t.autoRenews
    }

    fun routeAfterConfirm(scanId: String? = null): String {
        val session = resolveSession(scanId)
        val cost = Finance.commitmentCost(session.terms)
        return if (cost.total == null) Routes.truecostNeedsInput(session.id) else Routes.truecostReveal(session.id)
    }

    fun saveActiveScanAsCommitment(name: String, startDate: LocalDate, category: String = "Fitness", scanId: String? = null) {
        val scan = resolveSession(scanId)
        val canRemind = currentData.remindersEnabled && hasNotificationPermission()
        val matchingAudit = _ui.value.auditResult?.takeIf { it.auditedOfferId == scan.id }
        val mergedTerms = if (matchingAudit != null) {
            val resolved = effectiveAuditTerms(matchingAudit)
            if (resolved == null) {
                _ui.update {
                    it.copy(statusBanner = "Contract audit has unresolved pricing differences. Review Audit Results before saving.")
                }
                return
            }
            resolved
        } else {
            scan.terms
        }
        val persistedFindings = matchingAudit?.findings
            ?.filter { it.id.startsWith("extra-maintenance") || it.field == TermField.CANCELLATION_FEE }
            ?.map { f ->
                com.meya.truecost.domain.ContractExtraFinding(
                    title = f.title,
                    quote = f.quote,
                    page = f.page,
                    note = f.detail
                )
            }
            .orEmpty()
        val commitment = TrackedCommitment(
            id = "sub-${UUID.randomUUID().toString().take(8)}",
            name = name.ifBlank { scan.offerName },
            category = category,
            text = scan.rawText,
            terms = mergedTerms,
            source = scan.source,
            startDateIso = startDate.toString(),
            remindersOn = canRemind,
            renewalNoticeDays = matchingAudit?.renewalNoticeDays,
            renewalNoticeFromRenewalDate = matchingAudit?.renewalNoticeFromRenewalDate == true,
            hasRenewalNoticeConflict = matchingAudit?.hasRenewalNoticeConflict == true,
            renewalIntervalMonths = matchingAudit?.renewalIntervalMonths,
            contractFindings = persistedFindings,
            isPrivate = scan.mode == ScanMode.PRIVATE,
            contractPdfPath = validatedSavedPdfPath(matchingAudit?.localFilePath),
            contractPdfName = validatedSavedPdfPath(matchingAudit?.localFilePath)?.let { matchingAudit?.fileName }
        )
        viewModelScope.launch {
            store.updateCommitments { listOf(commitment) + it }
            if (canRemind) scheduleForCommitment(commitment)
            _ui.update { it.copy(statusBanner = "Saved ${commitment.name} to Subscriptions.") }
        }
    }

    fun effectiveAuditTerms(result: AuditResult?): OfferTerms? {
        result ?: return null
        // Block saving when contract sections conflict on ANY schedule-affecting pricing/tracking field.
        val blockingConflictFields = setOf(
            TermField.CURRENCY,
            TermField.ADVERTISED_PRICE,
            TermField.BILLING_PERIOD,
            TermField.MINIMUM_COMMITMENT_MONTHS,
            TermField.INTRO_PRICE,
            TermField.INTRO_MONTHS,
            TermField.TAX_EXCLUDED_PERCENT
        )
        if (result.conflicts.any { it in blockingConflictFields }) return null
        fun stripDisputedNonScheduleFields(t: OfferTerms): OfferTerms {
            var cleaned = t
            val disputedFields = mutableSetOf<String>()
            if (TermField.CANCELLATION_FEE in result.conflicts) {
                cleaned = cleaned.copy(cancellationFee = null)
                disputedFields.add(TermField.CANCELLATION_FEE.rawValue)
            }
            if (TermField.AUTO_RENEWS in result.conflicts) {
                cleaned = cleaned.copy(autoRenews = null)
                disputedFields.add(TermField.AUTO_RENEWS.rawValue)
            }
            return if (disputedFields.isEmpty()) cleaned else cleaned.copy(evidence = cleaned.evidence.filterNot { it.field in disputedFields })
        }
        // Prefer verified contract terms when complete over ad terms so contract overrides conflicting ads.
        if (Finance.commitmentCost(result.terms).total != null) {
            return stripDisputedNonScheduleFields(result.terms)
        }
        val linked = _ui.value.linkedAuditOffer?.takeIf { it.id == result.auditedOfferId } ?: return null
        // Never fall back to the linked ad if the contract verified a contradicting core pricing/schedule term.
        val ad = linked.terms
        val c = result.terms
        val contradictsAd = (c.advertisedPrice != null && ad.advertisedPrice != null && c.advertisedPrice != ad.advertisedPrice) ||
            (c.billingPeriod != null && ad.billingPeriod != null && c.billingPeriod != ad.billingPeriod) ||
            (c.minimumCommitmentMonths != null && ad.minimumCommitmentMonths != null && c.minimumCommitmentMonths != ad.minimumCommitmentMonths) ||
            (c.taxExcludedPercent != null && ad.taxExcludedPercent != null && c.taxExcludedPercent != ad.taxExcludedPercent) ||
            (c.currency != null && ad.currency != null && c.currency != ad.currency) ||
            (c.introPrice != null && ad.introPrice != null && c.introPrice != ad.introPrice) ||
            (c.introMonths != null && ad.introMonths != null && c.introMonths != ad.introMonths)
        if (contradictsAd) return null
        // Fill missing gaps from the linked ad while preserving EVERY verified contract term (e.g. GST, fee, auto-renew).
        val contractFields = c.evidence.map { it.field }.toSet()
        val mergedEvidence = c.evidence + ad.evidence.filter { it.field !in contractFields }
        val filled = OfferTerms(
            currency = c.currency ?: ad.currency,
            advertisedPrice = c.advertisedPrice ?: ad.advertisedPrice,
            billingPeriod = c.billingPeriod ?: ad.billingPeriod,
            minimumCommitmentMonths = c.minimumCommitmentMonths ?: ad.minimumCommitmentMonths,
            introPrice = c.introPrice ?: ad.introPrice,
            introMonths = c.introMonths ?: ad.introMonths,
            taxExcludedPercent = c.taxExcludedPercent ?: ad.taxExcludedPercent,
            cancellationFee = c.cancellationFee ?: ad.cancellationFee,
            autoRenews = c.autoRenews ?: ad.autoRenews,
            evidence = mergedEvidence
        )
        return stripDisputedNonScheduleFields(filled).takeIf { Finance.commitmentCost(it).total != null }
    }

    fun defaultAuditSaveName(result: AuditResult?): String {
        result ?: return ""
        val linked = _ui.value.linkedAuditOffer?.takeIf { it.id == result.auditedOfferId }
        return linked?.name ?: result.fileName.replace(Regex("\\.pdf$", RegexOption.IGNORE_CASE), "").replace('_', ' ')
    }

    fun saveAuditResultAsCommitment(name: String, startDate: LocalDate, category: String = "Fitness") {
        val result = _ui.value.auditResult ?: return
        val mergedTerms = effectiveAuditTerms(result) ?: return
        if (Finance.commitmentCost(mergedTerms).total == null) return
        val canRemind = currentData.remindersEnabled && hasNotificationPermission()
        val linked = _ui.value.linkedAuditOffer?.takeIf { it.id == result.auditedOfferId }
        val persistedFindings = result.findings
            .filter { it.id.startsWith("extra-maintenance") || it.field == TermField.CANCELLATION_FEE }
            .map { f ->
                com.meya.truecost.domain.ContractExtraFinding(
                    title = f.title,
                    quote = f.quote,
                    page = f.page,
                    note = f.detail
                )
            }
        val contractQuotes = (result.terms.evidence.map { it.quote } + result.findings.map { it.quote })
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()
            .joinToString("\n\n")
        val usedContractAlone = Finance.commitmentCost(result.terms).total != null
        val rawQuoteText = when {
            usedContractAlone && contractQuotes.isNotBlank() -> contractQuotes
            linked != null && contractQuotes.isNotBlank() -> "$contractQuotes\n\n${linked.text}"
            linked != null -> linked.text
            else -> contractQuotes
        }
        val commitment = TrackedCommitment(
            id = "sub-${UUID.randomUUID().toString().take(8)}",
            name = name.ifBlank { defaultAuditSaveName(result) },
            category = category,
            text = rawQuoteText,
            terms = mergedTerms,
            source = result.source,
            startDateIso = startDate.toString(),
            remindersOn = canRemind,
            renewalNoticeDays = result.renewalNoticeDays,
            renewalNoticeFromRenewalDate = result.renewalNoticeFromRenewalDate,
            hasRenewalNoticeConflict = result.hasRenewalNoticeConflict,
            renewalIntervalMonths = result.renewalIntervalMonths,
            contractFindings = persistedFindings,
            isPrivate = linked?.mode == ScanMode.PRIVATE,
            contractPdfPath = validatedSavedPdfPath(result.localFilePath),
            contractPdfName = validatedSavedPdfPath(result.localFilePath)?.let { result.fileName }
        )
        viewModelScope.launch {
            store.updateCommitments { listOf(commitment) + it }
            if (canRemind) scheduleForCommitment(commitment)
            _ui.update { it.copy(statusBanner = "Saved ${commitment.name} to Subscriptions.") }
        }
    }

    fun prepareDeepAudit(linkedOffer: ScanRecord?) {
        pdfLoadJob?.cancel()
        pdfLoadSeq++
        _ui.update { state ->
            val targetOfferId = linkedOffer?.id
            val pdfMatchesOffer = state.selectedPdf != null && state.selectedPdfOfferId == targetOfferId
            val defaultSample = linkedOffer == null || linkedOffer.id == "scan-fitzone"
            val nextPdf = when {
                pdfMatchesOffer -> state.selectedPdf
                defaultSample -> SampleData.fitZoneSampleContract
                else -> null
            }
            state.copy(
                linkedAuditOffer = linkedOffer,
                selectedPdf = nextPdf,
                selectedPdfOfferId = if (nextPdf != null) targetOfferId else null,
                isSamplePdf = nextPdf == SampleData.fitZoneSampleContract,
                isPdfLoading = false
            )
        }
    }

    fun selectSamplePdf() {
        pdfLoadJob?.cancel()
        pdfLoadSeq++
        _ui.update {
            it.copy(
                selectedPdf = SampleData.fitZoneSampleContract,
                selectedPdfOfferId = it.linkedAuditOffer?.id,
                isSamplePdf = true,
                isPdfLoading = false
            )
        }
    }

    private fun validatedSavedPdfPath(candidatePath: String?): String? {
        if (candidatePath.isNullOrBlank()) return null
        val candidateName = java.io.File(candidatePath).name
        return currentData.savedPdfs.firstOrNull {
            it.localFilePath == candidatePath || java.io.File(it.localFilePath).name == candidateName
        }?.localFilePath
    }

    fun loadPdfFromUri(uri: Uri) {
        pdfLoadJob?.cancel()
        val seq = ++pdfLoadSeq
        val offerId = _ui.value.linkedAuditOffer?.id
        _ui.update { it.copy(selectedPdf = null, selectedPdfOfferId = null, isSamplePdf = false, isPdfLoading = true) }
        pdfLoadJob = viewModelScope.launch {
            try {
                val doc = pdfStorageMutex.withLock {
                    if (seq != pdfLoadSeq) return@launch
                    scanner.readAndPersistPdf(uri) { savedRecord ->
                        store.updateSavedPdfs { existing ->
                            listOf(savedRecord) + existing.filterNot { it.localFilePath == savedRecord.localFilePath }
                        }
                    }
                }
                if (seq != pdfLoadSeq) return@launch
                _ui.update {
                    it.copy(
                        selectedPdf = doc,
                        selectedPdfOfferId = offerId,
                        isSamplePdf = false,
                        isPdfLoading = false,
                        statusBanner = "Saved ${doc.fileName} (${doc.pageCount} ${if (doc.pageCount == 1) "page" else "pages"})"
                    )
                }
            } catch (err: Throwable) {
                if (err is CancellationException) throw err
                if (seq != pdfLoadSeq) return@launch
                _ui.update {
                    it.copy(
                        selectedPdf = null,
                        selectedPdfOfferId = null,
                        isPdfLoading = false,
                        statusBanner = err.message ?: "Could not read PDF"
                    )
                }
            }
        }
    }

    fun selectSavedPdf(record: com.meya.truecost.domain.SavedPdfRecord) {
        pdfLoadJob?.cancel()
        val seq = ++pdfLoadSeq
        val offerId = _ui.value.linkedAuditOffer?.id
        _ui.update { it.copy(isPdfLoading = true) }
        pdfLoadJob = viewModelScope.launch {
            runCatching {
                pdfStorageMutex.withLock {
                    if (seq != pdfLoadSeq) throw CancellationException("Superseded")
                    if (currentData.savedPdfs.none { it.id == record.id }) {
                        throw IllegalStateException("This saved PDF was removed.")
                    }
                    scanner.readSavedPdf(record.localFilePath, record.fileName)
                }
            }
                .onSuccess { doc ->
                    if (seq != pdfLoadSeq) return@onSuccess
                    _ui.update {
                        it.copy(
                            selectedPdf = doc,
                            selectedPdfOfferId = offerId,
                            isSamplePdf = false,
                            isPdfLoading = false,
                            statusBanner = "Loaded saved PDF: ${doc.fileName}"
                        )
                    }
                }
                .onFailure { err ->
                    if (err is CancellationException) throw err
                    if (seq != pdfLoadSeq) return@onFailure
                    _ui.update {
                        it.copy(
                            isPdfLoading = false,
                            statusBanner = err.message ?: "Could not load saved PDF"
                        )
                    }
                }
        }
    }

    fun openSavedPdf(localFilePath: String) {
        scanner.openSavedPdf(localFilePath).onFailure { err ->
            _ui.update {
                it.copy(statusBanner = err.message ?: "No PDF viewer app found to open this file.")
            }
        }
    }

    fun deleteSavedPdf(record: com.meya.truecost.domain.SavedPdfRecord) {
        // Cancel any in-flight PDF load/select and clear UI references immediately so consent/audit cannot use it.
        pdfLoadJob?.cancel()
        pdfLoadSeq++
        val keysToMatch = setOf(record.localFilePath, java.io.File(record.localFilePath).name)
        _ui.update { state ->
            val selPath = state.selectedPdf?.localFilePath
            val selMatches = selPath != null && (selPath in keysToMatch || java.io.File(selPath).name in keysToMatch)
            val consentPath = state.pendingConsent?.document?.localFilePath
            val consentMatches = consentPath != null && (consentPath in keysToMatch || java.io.File(consentPath).name in keysToMatch)
            val auditPath = state.auditResult?.localFilePath
            val auditMatches = auditPath != null && (auditPath in keysToMatch || java.io.File(auditPath).name in keysToMatch)
            state.copy(
                selectedPdf = if (selMatches) null else state.selectedPdf,
                isPdfLoading = false,
                pendingConsent = if (consentMatches) null else state.pendingConsent,
                auditResult = if (auditMatches) state.auditResult?.copy(localFilePath = null) else state.auditResult
            )
        }
        viewModelScope.launch {
            pdfStorageMutex.withLock {
                // Step 1: Atomically remove metadata + commitment links first (so process death never leaves broken links).
                val removedMeta = runCatching {
                    store.removeSavedPdfAndClearLinks(record.id, keysToMatch)
                }
                if (removedMeta.isFailure) {
                    val err = removedMeta.exceptionOrNull()
                    if (err is CancellationException) throw err
                    _ui.update {
                        it.copy(statusBanner = "Could not update saved PDF list: ${err?.message ?: "storage error"}")
                    }
                    return@withLock
                }
                // Step 2: Unlink physical file on Dispatchers.IO (startup reconciliation cleans up if interrupted).
                val outcome = scanner.deleteSavedPdfFile(record.localFilePath)
                _ui.update {
                    it.copy(
                        statusBanner = if (outcome == com.meya.truecost.data.DeleteOutcome.FAILED) {
                            "Removed ${record.fileName} from list; storage cleanup will retry on next launch."
                        } else {
                            "Removed ${record.fileName}"
                        }
                    )
                }
            }
        }
    }

    fun requestAuditConsent(onNavigate: (String) -> Unit) {
        if (!currentData.allowCloudAi) {
            _ui.update {
                it.copy(statusBanner = "Cloud AI is turned off in Settings. Turn it on to run Deep audit.")
            }
            return
        }
        val doc = _ui.value.selectedPdf ?: return
        // Label each page explicitly so original page numbers survive redaction and user deletions.
        val pageJoined = doc.pages.mapIndexed { idx, p -> "--- Page ${idx + 1} ---\n$p" }.joinToString("\n\n")
        val redaction = PersonalInfoRedactor.redact(pageJoined)
        _ui.update {
            it.copy(
                pendingConsent = PendingCloudConsent(
                    purpose = ConsentPurpose.DEEP_AUDIT,
                    title = doc.fileName,
                    subtitle = "${doc.pageCount} pages · ${doc.wordCount} words · too long for on-device AI",
                    originalText = pageJoined,
                    redaction = redaction,
                    editedText = redaction.clean,
                    mode = ScanMode.CLOUD,
                    offerName = doc.fileName,
                    document = doc,
                    isSampleContract = _ui.value.isSamplePdf
                )
            )
        }
        onNavigate(Routes.CLOUD_CONSENT)
    }

    fun updateConsentEditedText(newText: String) {
        _ui.update { state ->
            state.copy(pendingConsent = state.pendingConsent?.copy(editedText = newText))
        }
    }

    fun approveCloudConsent(
        onNavigate: (String, Boolean) -> Unit,
        onErrorPop: () -> Unit
    ) {
        val consent = _ui.value.pendingConsent ?: return
        if (consent.editedText.isBlank()) {
            _ui.update { it.copy(statusBanner = "Add text before sending to Cloud AI.") }
            return
        }
        if (consent.purpose == ConsentPurpose.DEEP_AUDIT) {
            val doc = consent.document ?: SampleData.fitZoneSampleContract
            if (doc.pageCount > 1) {
                val presentHeaders = PAGE_HEADER_REGEX.findAll(consent.editedText)
                    .mapNotNull { it.groupValues[1].toIntOrNull() }
                    .filter { it in 1..doc.pageCount }
                    .toSet()
                if (presentHeaders.size != doc.pageCount) {
                    _ui.update {
                        it.copy(statusBanner = "Keep all --- Page N --- headers intact (clear text inside a page instead) so page citations stay accurate.")
                    }
                    return
                }
            }
        }
        _ui.update { it.copy(pendingConsent = null) }
        when (consent.purpose) {
            ConsentPurpose.OFFER_SCAN -> {
                startOfferScan(
                    text = consent.editedText,
                    mode = ScanMode.CLOUD,
                    offerName = consent.offerName,
                    fromScreenshot = consent.fromScreenshot,
                    cloudApproved = true,
                    onNavigate = onNavigate,
                    onErrorPop = onErrorPop
                )
            }
            ConsentPurpose.DEEP_AUDIT -> {
                runDeepAudit(
                    doc = consent.document ?: SampleData.fitZoneSampleContract,
                    approvedText = consent.editedText,
                    isSampleContract = consent.isSampleContract,
                    onNavigate = onNavigate,
                    onErrorPop = onErrorPop
                )
            }
        }
    }

    private fun runDeepAudit(
        doc: LoadedDocument,
        approvedText: String,
        isSampleContract: Boolean,
        onNavigate: (String, Boolean) -> Unit,
        onErrorPop: () -> Unit
    ) {
        cancelActiveWork()
        speechPlayer.stop()
        _ui.update {
            it.copy(
                readingPreview = ActiveScanSession(
                    id = "audit-preview",
                    offerName = doc.fileName,
                    rawText = approvedText.take(400),
                    mode = ScanMode.CLOUD,
                    readingStep = 2
                )
            )
        }
        emitNav(route = Routes.TRUECOST_READING, popConsent = true)
        activeWorkJob = viewModelScope.launch {
            try {
                // Parse numbered page headers bounded strictly to 1..doc.pageCount so arbitrary PDF text cannot trigger huge allocations.
                val matches = PAGE_HEADER_REGEX.findAll(approvedText).toList()
                val pageMap = linkedMapOf<Int, String>()
                val boundedPageCount = doc.pageCount.coerceAtLeast(1)
                if (matches.isEmpty()) {
                    pageMap[1] = approvedText.trim()
                } else {
                    matches.forEachIndexed { idx, m ->
                        val parsedPage = m.groupValues[1].toIntOrNull()
                        if (parsedPage != null && parsedPage in 1..boundedPageCount) {
                            val start = m.range.last + 1
                            val end = if (idx + 1 < matches.size) matches[idx + 1].range.first else approvedText.length
                            val body = approvedText.substring(start, end).trim()
                            pageMap[parsedPage] = listOfNotNull(pageMap[parsedPage]?.takeIf { it.isNotBlank() }, body.takeIf { it.isNotBlank() }).joinToString("\n\n")
                        }
                    }
                }
                val approvedPages = (1..boundedPageCount).map { p -> pageMap[p].orEmpty() }
                val approvedDoc = doc.copy(pages = approvedPages)
                val blankPages = approvedPages.mapIndexedNotNull { idx, page ->
                    if (page.isBlank()) idx + 1 else null
                }
                val chunks = TextChunker.chunks(approvedDoc.pages)
                var merged = OfferTerms()
                val conflicts = mutableListOf<TermField>()
                var source = InferenceSourceKind.CLOUD
                var succeededChunks = 0
                var failedChunks = 0
                val unauditedPages = blankPages.toMutableSet()
                var lastError: Throwable? = null

                for (chunk in chunks) {
                    try {
                        val outcome = extractor.extractOffer(
                            rawText = chunk.text,
                            mode = ScanMode.CLOUD,
                            cloudApproved = true,
                            allowCloudSetting = currentData.allowCloudAi
                        )
                        succeededChunks++
                        source = outcome.source
                        merged = ContractAuditor.merge(outcome.terms, merged, conflicts)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        failedChunks++
                        unauditedPages.addAll(chunk.pages)
                        lastError = e
                    }
                }

                if (succeededChunks == 0) {
                    _ui.update {
                        it.copy(
                            readingPreview = null,
                            statusBanner = lastError?.message ?: "Deep audit failed in Cloud AI."
                        )
                    }
                    emitNav(popReadingOnly = true)
                    return@launch
                }

                // Keep sample PDF audits strictly standalone so demo FitZone terms never override a real scan.
                val linked = if (isSampleContract && _ui.value.linkedAuditOffer?.id != "scan-fitzone") {
                    null
                } else {
                    _ui.value.linkedAuditOffer
                }
                val findings = ContractAuditor.findings(merged, approvedDoc, linked?.terms).toMutableList()

                // Extract mandatory renewal/cancellation notice days (require renewal/non-renewal/expiry context).
                val noticeRegex = Regex(
                    "[^.\\n]*(?:unless\\s+cancelled?\\s+(?:in\\s+writing\\s+)?(\\d+)\\s+days?['’]?\\s+before\\s+(?:the\\s+)?(?:expiry|expiration|renewal)(?:\\s+date)?|(?:must|shall|required|requires|needs?\\s+to|at\\s+least|minimum)\\b[^.\\n]{0,35}?(\\d+)\\s+days?['’]?\\s+(?:prior\\s+)?(?:written\\s+)?notice\\s+(?:before\\s+(?:the\\s+)?(?:expiry|expiration|renewal)(?:\\s+date)?|of\\s+non[- ]?renewal)|(\\d+)\\s+days?['’]?\\s+(?:prior\\s+)?(?:written\\s+)?notice\\s+(?:before\\s+(?:the\\s+)?(?:expiry|expiration|renewal)(?:\\s+date)?|of\\s+non[- ]?renewal)[^.\\n]{0,25}\\b(?:is\\s+required|must\\s+be\\s+given|required|mandatory))[^.\\n]*",
                    RegexOption.IGNORE_CASE
                )
                val negatedNoticeRegex = Regex(
                    "\\b(?:do not need|don't need|no notice|not required|without notice|need not|optional|not mandatory|not compulsory|voluntary|courtesy|recommended)\\b",
                    RegexOption.IGNORE_CASE
                )
                val qualifyingNoticeMatches = noticeRegex.findAll(approvedText)
                    .filter { !negatedNoticeRegex.containsMatchIn(it.value) }
                    .mapNotNull { m ->
                        val days = (m.groupValues[1].ifEmpty { m.groupValues[2] }.ifEmpty { m.groupValues[3] }).toIntOrNull()
                        if (days != null) days to m.value.trim() else null
                    }
                    .toList()
                val distinctNoticeDays = qualifyingNoticeMatches.map { it.first }.distinct()
                val extractedNoticeDays = if (distinctNoticeDays.size == 1) distinctNoticeDays.first() else null
                val noticeMeasuredFromRenewal = extractedNoticeDays != null &&
                    Regex("\\bbefore\\s+(?:the\\s+)?renewal(?:\\s+date)?\\b", RegexOption.IGNORE_CASE).containsMatchIn(qualifyingNoticeMatches.first().second) &&
                    !Regex("\\bbefore\\s+(?:the\\s+)?(?:expiry|expiration)(?:\\s+date)?\\b", RegexOption.IGNORE_CASE).containsMatchIn(qualifyingNoticeMatches.first().second)
                if (extractedNoticeDays != null) {
                    val quote = qualifyingNoticeMatches.first().second
                    findings.add(
                        AuditFinding(
                            id = "renewal-notice",
                            field = null,
                            title = "$extractedNoticeDays-day cancellation notice required",
                            detail = "Must give $extractedNoticeDays days notice before renewal/expiry.",
                            quote = quote,
                            page = ContractAuditor.pageOf(quote, approvedDoc),
                            comparison = if (linked != null) AdComparison.NotInAd else AdComparison.NoAd
                        )
                    )
                } else if (distinctNoticeDays.size > 1) {
                    val quote = qualifyingNoticeMatches.first().second
                    findings.add(
                        AuditFinding(
                            id = "renewal-notice-conflict",
                            field = null,
                            title = "Conflicting notice periods (${distinctNoticeDays.joinToString(" vs ")} days)",
                            detail = "Multiple cancellation notice periods appear in this contract. Confirm which applies before relying on reminders.",
                            quote = quote,
                            page = ContractAuditor.pageOf(quote, approvedDoc),
                            comparison = if (linked != null) AdComparison.NotInAd else AdComparison.NoAd
                        )
                    )
                }

                // Extract all distinct affirmative extra fees (maintenance / facility / joining / registration / annual fee) preserving currency symbol.
                val extraFeeRegex = Regex(
                    "[^.\\n]*((?:annual|yearly|facility|maintenance|joining|registration)\\s+(?:facility\\s+)?(?:maintenance\\s+)?fee)\\s+(?:of\\s+)?(₹|rs\\.?\\s?|us\\$|a\\$)\\s*([\\d,]+(?:\\.\\d+)?)[^.\\n]*",
                    RegexOption.IGNORE_CASE
                )
                val waivedFeeRegex = Regex("\\b(?:no|waived|free|₹\\s*0|zero)\\b", RegexOption.IGNORE_CASE)
                val seenExtraFees = mutableSetOf<String>()
                extraFeeRegex.findAll(approvedText)
                    .filter { !waivedFeeRegex.containsMatchIn(it.value) }
                    .forEachIndexed { idx, extraFeeMatch ->
                        val feeLabel = extraFeeMatch.groupValues[1].trim().lowercase()
                        val rawSym = extraFeeMatch.groupValues[2].trim()
                        val sym = if (rawSym.startsWith("rs", ignoreCase = true)) "₹" else rawSym.uppercase()
                        val amt = extraFeeMatch.groupValues[3]
                        val dedupKey = "$feeLabel|$sym|${amt.replace(",", "")}"
                        if (!seenExtraFees.add(dedupKey)) return@forEachIndexed
                        val quote = extraFeeMatch.value.trim()
                        val normalizedAmt = amt.replace(",", "")
                        val feeTypeTokens = setOf("maintenance", "facility", "joining", "registration", "admin", "membership")
                        val contractFeeTypes = feeLabel.split(Regex("\\s+")).filter { it in feeTypeTokens }.toSet()
                        val mentionedInAd = linked?.text?.let { adText ->
                            extraFeeRegex.findAll(adText).any { adMatch ->
                                val adRawSym = adMatch.groupValues[2].trim()
                                val adSym = if (adRawSym.startsWith("rs", ignoreCase = true)) "₹" else adRawSym.uppercase()
                                val adFeeTypes = adMatch.groupValues[1].trim().lowercase().split(Regex("\\s+")).filter { it in feeTypeTokens }.toSet()
                                val typeMatches = if (contractFeeTypes.isNotEmpty() && adFeeTypes.isNotEmpty()) {
                                    contractFeeTypes.any { it in adFeeTypes }
                                } else {
                                    adMatch.groupValues[1].trim().equals(feeLabel, ignoreCase = true)
                                }
                                !waivedFeeRegex.containsMatchIn(adMatch.value) &&
                                    adSym == sym &&
                                    adMatch.groupValues[3].replace(",", "") == normalizedAmt &&
                                    typeMatches
                            }
                        } == true
                        findings.add(
                            AuditFinding(
                                id = if (idx == 0) "extra-maintenance" else "extra-maintenance-$idx",
                                field = null,
                                title = "$sym$amt extra contract fee",
                                detail = if (mentionedInAd) "Also mentioned in the ad." else "Not mentioned in the advertised offer.",
                                quote = quote,
                                page = ContractAuditor.pageOf(quote, approvedDoc),
                                comparison = when {
                                    linked == null -> AdComparison.NoAd
                                    mentionedInAd -> AdComparison.MatchesAd
                                    else -> AdComparison.NotInAd
                                }
                            )
                        )
                    }

                // Extract explicit post-term auto-renewal interval in months (e.g. "renews automatically for a further 12 months" / "another 6-month billing cycle").
                val renewalIntervalRegex = Regex(
                    "renews?\\s+automatically\\s+(?:for\\s+(?:a\\s+further|another|an\\s+additional)\\s+|every\\s+)(\\d+)[- ]?(months?|years?)",
                    RegexOption.IGNORE_CASE
                )
                val distinctRenewalIntervals = renewalIntervalRegex.findAll(approvedText)
                    .mapNotNull { m ->
                        val n = m.groupValues[1].toIntOrNull() ?: return@mapNotNull null
                        val unit = m.groupValues[2].lowercase()
                        if (unit.startsWith("year")) n * 12 else n
                    }
                    .filter { it in 1..60 }
                    .distinct()
                    .toList()
                val extractedRenewalInterval = if (distinctRenewalIntervals.size == 1) distinctRenewalIntervals.first() else null

                val result = AuditResult(
                    fileName = doc.fileName,
                    terms = merged,
                    findings = findings,
                    conflicts = conflicts,
                    pageCount = approvedDoc.pageCount,
                    wordCount = doc.wordCount,
                    chunkCount = chunks.size,
                    source = source,
                    linkedOfferSummary = linked?.let { "Compared against the ${it.name} offer you scanned" },
                    auditedOfferId = linked?.id,
                    failedChunks = failedChunks,
                    unauditedPages = unauditedPages.sorted(),
                    renewalNoticeDays = extractedNoticeDays,
                    renewalNoticeFromRenewalDate = noticeMeasuredFromRenewal,
                    hasRenewalNoticeConflict = distinctNoticeDays.size > 1,
                    renewalIntervalMonths = extractedRenewalInterval,
                    localFilePath = doc.localFilePath
                )
                _ui.update { it.copy(readingPreview = null, auditResult = result) }
                emitNav(route = Routes.AUDIT_RESULTS, popReading = true)
            } catch (e: CancellationException) {
                throw e
            }
        }
    }

    fun toggleCommitmentReminder(commitmentId: String) {
        val target = currentData.commitments.firstOrNull { it.id == commitmentId } ?: return
        val nextOn = !target.remindersOn
        if (nextOn && !currentData.remindersEnabled) {
            _ui.update {
                it.copy(statusBanner = "Reminders are turned off in Settings. Enable them in Settings first.")
            }
            return
        }
        if (nextOn && !hasNotificationPermission()) {
            _ui.update {
                it.copy(statusBanner = "Notifications are blocked. Allow notifications to turn on reminders.")
            }
            return
        }
        viewModelScope.launch {
            store.updateCommitments { list ->
                list.map { if (it.id == commitmentId) it.copy(remindersOn = nextOn) else it }
            }
            val app = getApplication<Application>()
            if (nextOn) {
                scheduleForCommitment(target)
                _ui.update { it.copy(statusBanner = "Reminders scheduled for ${target.name}.") }
            } else {
                ReminderScheduler.cancelReminder(app, target.id)
                _ui.update { it.copy(statusBanner = "Reminders turned off for ${target.name}.") }
            }
        }
    }

    private fun scheduleForCommitment(target: TrackedCommitment) {
        val schedule = target.schedule ?: return
        val today = LocalDate.now()
        val items = mutableListOf<Pair<LocalDate, String>>()

        // 1. Renewal / cancel-by deadline reminders (suppress if notice conflict; self-replenishing when interval is confirmed)
        var recurringIntervalMonths: Int? = null
        var firstRecurringCycle: Pair<Long, Pair<LocalDate, LocalDate>>? = null
        if (!target.hasRenewalNoticeConflict && target.terms.autoRenews == true) {
            val confirmedInterval = target.renewalIntervalMonths?.takeIf { it in 1..60 }
                ?: when (schedule.period) {
                    com.meya.truecost.domain.BillingPeriod.YEARLY -> if (schedule.initialTermMonths == 12L) 12 else null
                    com.meya.truecost.domain.BillingPeriod.MONTHLY -> if (schedule.initialTermMonths == 1L) 1 else null
                    com.meya.truecost.domain.BillingPeriod.ONE_TIME -> null
                }
            val notice = target.renewalNoticeDays
            val fromRenewal = target.renewalNoticeFromRenewalDate
            if (confirmedInterval != null) {
                recurringIntervalMonths = confirmedInterval
                var cycle = 1L
                while (cycle <= 120L) {
                    val boundary = schedule.renewalBoundaryForCycle(cycle) ?: break
                    val refDate = if (fromRenewal) boundary else boundary.minusDays(1)
                    val deadline = if (notice != null) refDate.minusDays(notice.toLong()) else boundary
                    if (!deadline.isBefore(today)) {
                        val alertDate = deadline.minusDays(3).let { if (it.isBefore(today)) today else it }
                        firstRecurringCycle = cycle to (alertDate to deadline)
                        break
                    }
                    cycle++
                }
            } else {
                val boundary = schedule.renewalBoundaryForCycle(1L)
                if (boundary != null) {
                    val refDate = if (fromRenewal) boundary else boundary.minusDays(1)
                    val deadline = if (notice != null) refDate.minusDays(notice.toLong()) else boundary
                    if (!deadline.isBefore(today)) {
                        val alertDate = deadline.minusDays(3).let { if (it.isBefore(today)) today else it }
                        items.add(alertDate to "Cancel by $deadline to avoid renewal of ${target.name}.")
                    }
                }
            }
        }

        // 2. Upcoming payment reminders (up to 60 installments / 5 years; clamp imminent payments due within 2 days to today)
        for (i in 0 until schedule.paymentCount) {
            val payDate = schedule.dateOf(i)
            if (!payDate.isBefore(today)) {
                val remindDate = payDate.minusDays(2).let { if (it.isBefore(today)) today else it }
                items.add(remindDate to "Payment ${i + 1} of ${schedule.paymentCount} (${Finance.formatINR(schedule.amounts[i])}) due on $payDate.")
            }
            if (items.size >= 60) break
        }

        if (items.isNotEmpty()) {
            ReminderScheduler.scheduleReminders(
                context = getApplication(),
                commitmentId = target.id,
                title = "${target.name} reminder",
                items = items
            )
        }
        val interval = recurringIntervalMonths
        val firstCycle = firstRecurringCycle
        if (interval != null && firstCycle != null) {
            ReminderScheduler.scheduleRecurringRenewalAlert(
                context = getApplication(),
                commitmentId = target.id,
                subName = target.name,
                title = "${target.name} reminder",
                alertDate = firstCycle.second.first,
                deadline = firstCycle.second.second,
                startDate = target.startDate,
                initialTermMonths = schedule.initialTermMonths,
                intervalMonths = interval,
                noticeDays = target.renewalNoticeDays,
                noticeFromRenewalDate = target.renewalNoticeFromRenewalDate,
                cycle = firstCycle.first
            )
        }
    }

    fun invalidateExpenseParse() {
        expenseParseSeq++
    }

    fun parseExpenseSentence(sentence: String) {
        val seq = ++expenseParseSeq
        viewModelScope.launch {
            val draft = extractor.extractExpenseDraft(sentence)
            if (seq == expenseParseSeq) {
                _ui.update { it.copy(expenseDraft = draft) }
            }
        }
    }

    fun confirmAndSaveExpense(amountPaise: Long, category: ExpenseCategory, note: String) {
        invalidateExpenseParse()
        val newExpense = Expense(
            id = "exp-${UUID.randomUUID().toString().take(8)}",
            amountPaise = amountPaise,
            category = category,
            dateIso = LocalDate.now().toString(),
            note = note.ifBlank { category.label }
        )
        viewModelScope.launch {
            store.updateExpenses { listOf(newExpense) + it }
            _ui.update {
                it.copy(
                    expenseDraft = ExpenseDraft(
                        rawInput = "",
                        amountPaise = null,
                        suggestedCategory = ExpenseCategory.OTHER,
                        note = ""
                    ),
                    statusBanner = "Saved ${Finance.formatINR(amountPaise, false)} · ${category.label}"
                )
            }
        }
    }

    fun deleteExpense(id: String) {
        viewModelScope.launch {
            store.updateExpenses { list -> list.filterNot { it.id == id } }
        }
    }

    fun askMeya(query: String) {
        speechPlayer.stop()
        val trimmed = query.trim().ifEmpty { "How much did I spend on groceries?" }
        val answer = ExpenseAnalytics.answerQuery(trimmed, currentData.expenses)
        _ui.update { it.copy(askMeyaAnswer = answer) }
    }

    fun dismissAskMeya() {
        speechPlayer.stop()
        _ui.update { it.copy(askMeyaAnswer = null) }
    }
}
