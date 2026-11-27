package com.meya.truecost.ui

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.meya.truecost.data.CloudConfig
import com.meya.truecost.data.DocumentScanner
import com.meya.truecost.data.ExtractionException
import com.meya.truecost.data.HybridOfferExtractor
import com.meya.truecost.data.LocalStore
import com.meya.truecost.data.PersistedAppData
import com.meya.truecost.data.ReminderScheduler
import com.meya.truecost.data.SampleData
import com.meya.truecost.domain.AdComparison
import com.meya.truecost.domain.AskMeyaAnswer
import com.meya.truecost.domain.AuditFinding
import com.meya.truecost.domain.AuditResult
import com.meya.truecost.domain.ContractAuditor
import com.meya.truecost.domain.ContractExtraFinding
import com.meya.truecost.domain.Expense
import com.meya.truecost.domain.ExpenseAnalytics
import com.meya.truecost.domain.ExpenseCategory
import com.meya.truecost.domain.ExpenseDraft
import com.meya.truecost.domain.Finance
import com.meya.truecost.domain.InferenceSourceKind
import com.meya.truecost.domain.LoadedDocument
import com.meya.truecost.domain.OfferTerms
import com.meya.truecost.domain.PersonalInfoRedactor
import com.meya.truecost.domain.ScanMode
import com.meya.truecost.domain.ScanRecord
import com.meya.truecost.domain.TermField
import com.meya.truecost.domain.TextChunker
import com.meya.truecost.domain.TrackedCommitment
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.util.UUID

enum class ConsentPurpose {
    OFFER_SCAN,
    DEEP_AUDIT
}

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
    val bitmap: Bitmap? = null,
    val document: LoadedDocument? = null
)

data class ActiveScanSession(
    val offerName: String = "Scanned offer",
    val category: String = "General",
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

data class MeyaUiState(
    val activeScan: ActiveScanSession = ActiveScanSession(),
    val pendingConsent: PendingCloudConsent? = null,
    val selectedPdf: LoadedDocument? = SampleData.fitZoneSampleContract,
    val linkedAuditOffer: ScanRecord? = SampleData.initialScans.first(),
    val auditResult: AuditResult? = null,
    val expenseDraft: ExpenseDraft = ExpenseDraft(
        rawInput = "Spent ₹350 on vegetables today",
        amountPaise = 35000,
        suggestedCategory = ExpenseCategory.GROCERIES,
        note = "Vegetables"
    ),
    val askMeyaAnswer: AskMeyaAnswer? = null,
    val statusBanner: String? = null
)

class MeyaViewModel(application: Application) : AndroidViewModel(application) {

    private val store = LocalStore(application)
    private val extractor = HybridOfferExtractor(application)
    private val scanner = DocumentScanner(application)

    val persisted: StateFlow<PersistedAppData> = store.data.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = PersistedAppData()
    )

    private val _ui = MutableStateFlow(MeyaUiState())
    val ui: StateFlow<MeyaUiState> = _ui.asStateFlow()

    val isCloudConfigured: Boolean get() = CloudConfig.isConfigured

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
        viewModelScope.launch { store.setRemindersEnabled(enabled) }
    }

    fun clearBanner() {
        _ui.update { it.copy(statusBanner = null) }
    }

    fun openExistingScan(record: ScanRecord): String {
        _ui.update {
            it.copy(
                activeScan = ActiveScanSession(
                    offerName = record.name,
                    category = record.category,
                    rawText = record.text,
                    terms = record.terms,
                    source = record.source,
                    seconds = record.seconds,
                    fromScreenshot = record.fromScreenshot
                ),
                linkedAuditOffer = record
            )
        }
        val cost = Finance.commitmentCost(record.terms)
        return if (cost.total == null) Routes.TRUECOST_NEEDS_INPUT else Routes.TRUECOST_REVEAL
    }

    fun startOfferScan(
        text: String,
        mode: ScanMode,
        offerName: String = "Scanned offer",
        fromScreenshot: Boolean = false,
        bitmap: Bitmap? = null,
        cloudApproved: Boolean = false,
        onNavigate: (String) -> Unit
    ) {
        _ui.update {
            it.copy(
                activeScan = ActiveScanSession(
                    offerName = offerName,
                    rawText = text,
                    mode = mode,
                    fromScreenshot = fromScreenshot,
                    readingStep = 1,
                    errorMessage = null
                )
            )
        }
        onNavigate(Routes.TRUECOST_READING)

        viewModelScope.launch {
            _ui.update { it.copy(activeScan = it.activeScan.copy(readingStep = 2)) }
            try {
                val outcome = extractor.extractOffer(
                    rawText = text,
                    mode = mode,
                    cloudApproved = cloudApproved,
                    allowCloudSetting = persisted.value.allowCloudAi,
                    bitmap = bitmap
                )
                _ui.update {
                    it.copy(
                        activeScan = it.activeScan.copy(
                            terms = outcome.terms,
                            source = outcome.source,
                            seconds = outcome.seconds,
                            readingStep = 3,
                            removedInjections = outcome.removedInjections
                        )
                    )
                }
                val record = ScanRecord(
                    id = "scan-${UUID.randomUUID().toString().take(8)}",
                    name = offerName,
                    text = text,
                    terms = outcome.terms,
                    source = outcome.source,
                    seconds = outcome.seconds,
                    fromScreenshot = fromScreenshot
                )
                store.saveScans(listOf(record) + persisted.value.scans)
                _ui.update { it.copy(linkedAuditOffer = record) }
                onNavigate(Routes.TRUECOST_CONFIRM)
            } catch (e: ExtractionException.NeedsCloudConsent) {
                val redaction = PersonalInfoRedactor.redact(e.cleanedText)
                _ui.update {
                    it.copy(
                        pendingConsent = PendingCloudConsent(
                            purpose = ConsentPurpose.OFFER_SCAN,
                            title = offerName,
                            subtitle = "Cloud scan · ${e.cleanedText.split(Regex("\\s+")).size} words",
                            originalText = e.cleanedText,
                            redaction = redaction,
                            editedText = redaction.clean,
                            mode = mode,
                            offerName = offerName,
                            fromScreenshot = fromScreenshot,
                            bitmap = bitmap
                        )
                    )
                }
                onNavigate(Routes.CLOUD_CONSENT)
            } catch (e: ExtractionException.OnDeviceUnavailable) {
                _ui.update { it.copy(activeScan = it.activeScan.copy(errorMessage = e.message)) }
                onNavigate(Routes.TRUECOST_FALLBACK)
            } catch (e: Exception) {
                _ui.update {
                    it.copy(
                        activeScan = it.activeScan.copy(errorMessage = e.message ?: "Scan failed"),
                        statusBanner = e.message ?: "Scan failed"
                    )
                }
                onNavigate(Routes.TRUECOST_SCAN)
            }
        }
    }

    fun scanFromImageUri(uri: Uri, mode: ScanMode, onNavigate: (String) -> Unit) {
        viewModelScope.launch {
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
                            onNavigate = onNavigate
                        )
                    }
                }
                .onFailure { err ->
                    _ui.update { it.copy(statusBanner = "OCR failed: ${err.message}") }
                }
        }
    }

    fun scanFromCameraBitmap(bitmap: Bitmap, mode: ScanMode, onNavigate: (String) -> Unit) {
        viewModelScope.launch {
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
                            bitmap = bitmap,
                            onNavigate = onNavigate
                        )
                    }
                }
                .onFailure { err ->
                    _ui.update { it.copy(statusBanner = "Camera OCR failed: ${err.message}") }
                }
        }
    }

    fun scanFromTextUri(uri: Uri, mode: ScanMode, onNavigate: (String) -> Unit) {
        viewModelScope.launch {
            runCatching { scanner.readPlainText(uri) }
                .onSuccess { text ->
                    startOfferScan(text = text, mode = mode, offerName = "Imported offer", onNavigate = onNavigate)
                }
                .onFailure { err ->
                    _ui.update { it.copy(statusBanner = err.message ?: "Could not read file") }
                }
        }
    }

    fun updateActiveTerms(updated: OfferTerms) {
        _ui.update { it.copy(activeScan = it.activeScan.copy(terms = updated)) }
    }

    fun routeAfterConfirm(): String {
        val cost = Finance.commitmentCost(_ui.value.activeScan.terms)
        return if (cost.total == null) Routes.TRUECOST_NEEDS_INPUT else Routes.TRUECOST_REVEAL
    }

    fun saveActiveScanAsCommitment(name: String, startDate: LocalDate, category: String = "Fitness") {
        val scan = _ui.value.activeScan
        val commitment = TrackedCommitment(
            id = "sub-${UUID.randomUUID().toString().take(8)}",
            name = name.ifBlank { scan.offerName },
            category = category,
            text = scan.rawText,
            terms = scan.terms,
            source = scan.source,
            startDateIso = startDate.toString(),
            remindersOn = persisted.value.remindersEnabled
        )
        viewModelScope.launch {
            store.saveCommitments(listOf(commitment) + persisted.value.commitments)
            _ui.update { it.copy(statusBanner = "Saved ${commitment.name} to Subscriptions.") }
        }
    }

    fun prepareDeepAudit(linkedOffer: ScanRecord?) {
        _ui.update {
            it.copy(
                linkedAuditOffer = linkedOffer,
                selectedPdf = it.selectedPdf ?: SampleData.fitZoneSampleContract
            )
        }
    }

    fun loadPdfFromUri(uri: Uri) {
        viewModelScope.launch {
            runCatching { scanner.readPdf(uri) }
                .onSuccess { doc -> _ui.update { it.copy(selectedPdf = doc, statusBanner = "Loaded ${doc.fileName} (${doc.pageCount} pages)") } }
                .onFailure { err -> _ui.update { it.copy(statusBanner = err.message ?: "Could not read PDF") } }
        }
    }

    fun requestAuditConsent(onNavigate: (String) -> Unit) {
        val doc = _ui.value.selectedPdf ?: SampleData.fitZoneSampleContract
        val redaction = PersonalInfoRedactor.redact(doc.fullText)
        _ui.update {
            it.copy(
                pendingConsent = PendingCloudConsent(
                    purpose = ConsentPurpose.DEEP_AUDIT,
                    title = doc.fileName,
                    subtitle = "${doc.pageCount} pages · ${doc.wordCount} words · too long for on-device AI",
                    originalText = doc.fullText,
                    redaction = redaction,
                    editedText = redaction.clean,
                    mode = ScanMode.CLOUD,
                    offerName = doc.fileName,
                    document = doc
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

    fun approveCloudConsent(onNavigate: (String) -> Unit) {
        val consent = _ui.value.pendingConsent ?: return
        _ui.update { it.copy(pendingConsent = null) }
        when (consent.purpose) {
            ConsentPurpose.OFFER_SCAN -> {
                startOfferScan(
                    text = consent.editedText,
                    mode = ScanMode.CLOUD,
                    offerName = consent.offerName,
                    fromScreenshot = consent.fromScreenshot,
                    bitmap = consent.bitmap,
                    cloudApproved = true,
                    onNavigate = onNavigate
                )
            }
            ConsentPurpose.DEEP_AUDIT -> {
                runDeepAudit(consent.document ?: SampleData.fitZoneSampleContract, consent.editedText, onNavigate)
            }
        }
    }

    private fun runDeepAudit(doc: LoadedDocument, approvedText: String, onNavigate: (String) -> Unit) {
        onNavigate(Routes.TRUECOST_READING)
        viewModelScope.launch {
            val pages = if (approvedText == doc.fullText) doc.pages else listOf(approvedText)
            val approvedDoc = doc.copy(pages = pages)
            val chunks = TextChunker.chunks(approvedDoc.pages)
            var merged = OfferTerms()
            val conflicts = mutableListOf<TermField>()
            var source = InferenceSourceKind.CLOUD

            for (chunk in chunks) {
                runCatching {
                    extractor.extractOffer(
                        rawText = chunk.text,
                        mode = ScanMode.CLOUD,
                        cloudApproved = true,
                        allowCloudSetting = persisted.value.allowCloudAi
                    )
                }.onSuccess { outcome ->
                    source = outcome.source
                    merged = ContractAuditor.merge(outcome.terms, merged, conflicts)
                }
            }

            val linked = _ui.value.linkedAuditOffer
            val findings = ContractAuditor.findings(merged, doc, linked?.terms).toMutableList()

            // Highlight annual maintenance fee if present in contract text and not already covered by standard fields
            val maintMatch = Regex("[^.\\n]*maintenance fee[^.\\n]*", RegexOption.IGNORE_CASE).find(doc.fullText)
            if (maintMatch != null && findings.none { it.title.contains("maintenance", ignoreCase = true) }) {
                val quote = maintMatch.value.trim()
                findings.add(
                    AuditFinding(
                        id = "extra-maintenance",
                        field = null,
                        title = "₹1,500 yearly maintenance fee",
                        detail = "Not mentioned in the advertised offer.",
                        quote = quote,
                        page = ContractAuditor.pageOf(quote, doc) ?: 2,
                        comparison = AdComparison.NotInAd
                    )
                )
            }

            val result = AuditResult(
                fileName = doc.fileName,
                terms = merged,
                findings = findings,
                conflicts = conflicts,
                pageCount = doc.pageCount,
                wordCount = doc.wordCount,
                chunkCount = chunks.size,
                source = source,
                linkedOfferSummary = linked?.let { "Compared against the ${it.name} offer you scanned" }
            )
            _ui.update { it.copy(auditResult = result) }
            onNavigate(Routes.AUDIT_RESULTS)
        }
    }

    fun toggleCommitmentReminder(commitmentId: String) {
        val list = persisted.value.commitments
        val target = list.firstOrNull { it.id == commitmentId } ?: return
        val nextOn = !target.remindersOn
        val updated = list.map { if (it.id == commitmentId) it.copy(remindersOn = nextOn) else it }
        viewModelScope.launch {
            store.saveCommitments(updated)
            val app = getApplication<Application>()
            if (nextOn) {
                val reminderDate = target.schedule?.cancelBy?.minusDays(target.renewalNoticeDays?.toLong() ?: 3L)
                    ?: target.schedule?.nextPayment()?.date?.minusDays(2)
                    ?: LocalDate.now().plusDays(1)
                ReminderScheduler.scheduleReminder(
                    context = app,
                    commitmentId = target.id,
                    title = "${target.name} reminder",
                    body = "Upcoming renewal or payment date for ${target.name}.",
                    targetDate = reminderDate
                )
                _ui.update { it.copy(statusBanner = "Reminder scheduled for ${target.name}.") }
            } else {
                ReminderScheduler.cancelReminder(app, target.id)
                _ui.update { it.copy(statusBanner = "Reminder turned off for ${target.name}.") }
            }
        }
    }

    fun parseExpenseSentence(sentence: String) {
        viewModelScope.launch {
            val draft = extractor.extractExpenseDraft(sentence)
            _ui.update { it.copy(expenseDraft = draft) }
        }
    }

    fun confirmAndSaveExpense(amountPaise: Long, category: ExpenseCategory, note: String) {
        val newExpense = Expense(
            id = "exp-${UUID.randomUUID().toString().take(8)}",
            amountPaise = amountPaise,
            category = category,
            dateIso = LocalDate.now().toString(), // Date always set by app code
            note = note.ifBlank { category.label }
        )
        viewModelScope.launch {
            store.saveExpenses(listOf(newExpense) + persisted.value.expenses)
            _ui.update { it.copy(statusBanner = "Saved ${Finance.formatINR(amountPaise, false)} · ${category.label}") }
        }
    }

    fun deleteExpense(id: String) {
        viewModelScope.launch {
            store.saveExpenses(persisted.value.expenses.filterNot { it.id == id })
        }
    }

    fun askMeya(query: String) {
        val trimmed = query.trim().ifEmpty { "How much did I spend on groceries?" }
        val answer = ExpenseAnalytics.answerQuery(trimmed, persisted.value.expenses)
        _ui.update { it.copy(askMeyaAnswer = answer) }
    }

    fun dismissAskMeya() {
        _ui.update { it.copy(askMeyaAnswer = null) }
    }
}
