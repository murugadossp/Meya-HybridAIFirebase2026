package com.meya.truecost.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.meya.truecost.domain.Expense
import com.meya.truecost.domain.MeyaLanguage
import com.meya.truecost.domain.MeyaVoice
import com.meya.truecost.domain.SavedPdfRecord
import com.meya.truecost.domain.ScanMode
import com.meya.truecost.domain.ScanRecord
import com.meya.truecost.domain.TrackedCommitment
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.meyaDataStore by preferencesDataStore(name = "meya_truecost_prefs")

data class PersistedAppData(
    val onboardingComplete: Boolean = false,
    val allowCloudAi: Boolean = true,
    val allowCloudVoice: Boolean = false,
    val allowLiveTalk: Boolean = false,
    val defaultScanMode: ScanMode = ScanMode.PRIVATE,
    val remindersEnabled: Boolean = true,
    val selectedVoice: MeyaVoice = MeyaVoice.AOEDE,
    val selectedLanguage: MeyaLanguage = MeyaLanguage.ENGLISH,
    val scans: List<ScanRecord> = SampleData.initialScans,
    val commitments: List<TrackedCommitment> = SampleData.initialCommitments(),
    val expenses: List<Expense> = SampleData.initialExpenses(),
    val savedPdfs: List<SavedPdfRecord> = emptyList()
)

class LocalStore(private val context: Context) {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private object Keys {
        val ONBOARDING_COMPLETE = booleanPreferencesKey("onboarding_complete")
        val ALLOW_CLOUD_AI = booleanPreferencesKey("allow_cloud_ai")
        val ALLOW_CLOUD_VOICE = booleanPreferencesKey("allow_cloud_voice")
        val ALLOW_LIVE_TALK = booleanPreferencesKey("allow_live_talk")
        val DEFAULT_SCAN_MODE = stringPreferencesKey("default_scan_mode")
        val REMINDERS_ENABLED = booleanPreferencesKey("reminders_enabled")
        val SELECTED_VOICE = stringPreferencesKey("selected_voice")
        val SELECTED_LANGUAGE = stringPreferencesKey("selected_language")
        val SCANS_JSON = stringPreferencesKey("scans_json")
        val COMMITMENTS_JSON = stringPreferencesKey("commitments_json")
        val EXPENSES_JSON = stringPreferencesKey("expenses_json")
        val SAVED_PDFS_JSON = stringPreferencesKey("saved_pdfs_json")
    }

    val data: Flow<PersistedAppData> = context.meyaDataStore.data.map { prefs ->
        val scans = prefs[Keys.SCANS_JSON]?.let {
            runCatching { json.decodeFromString<List<ScanRecord>>(it) }.getOrNull()
        } ?: SampleData.initialScans

        val commitments = prefs[Keys.COMMITMENTS_JSON]?.let {
            runCatching { json.decodeFromString<List<TrackedCommitment>>(it) }.getOrNull()
        } ?: SampleData.initialCommitments()

        val expenses = prefs[Keys.EXPENSES_JSON]?.let {
            runCatching { json.decodeFromString<List<Expense>>(it) }.getOrNull()
        } ?: SampleData.initialExpenses()

        val savedPdfs = prefs[Keys.SAVED_PDFS_JSON]?.let {
            runCatching { json.decodeFromString<List<SavedPdfRecord>>(it) }.getOrNull()
        } ?: emptyList()

        val scanMode = prefs[Keys.DEFAULT_SCAN_MODE]?.let { name ->
            ScanMode.entries.firstOrNull { it.name == name }
        } ?: ScanMode.PRIVATE

        val voice = prefs[Keys.SELECTED_VOICE]?.let { name ->
            MeyaVoice.entries.firstOrNull { it.name == name }
        } ?: MeyaVoice.AOEDE

        val language = prefs[Keys.SELECTED_LANGUAGE]?.let { name ->
            MeyaLanguage.entries.firstOrNull { it.name == name }
        } ?: MeyaLanguage.ENGLISH

        PersistedAppData(
            onboardingComplete = prefs[Keys.ONBOARDING_COMPLETE] ?: false,
            allowCloudAi = prefs[Keys.ALLOW_CLOUD_AI] ?: true,
            allowCloudVoice = prefs[Keys.ALLOW_CLOUD_VOICE] ?: false,
            allowLiveTalk = prefs[Keys.ALLOW_LIVE_TALK] ?: false,
            defaultScanMode = scanMode,
            remindersEnabled = prefs[Keys.REMINDERS_ENABLED] ?: true,
            selectedVoice = voice,
            selectedLanguage = language,
            scans = scans,
            commitments = commitments,
            expenses = expenses,
            savedPdfs = savedPdfs
        )
    }

    suspend fun setOnboardingComplete(done: Boolean) {
        context.meyaDataStore.edit { it[Keys.ONBOARDING_COMPLETE] = done }
    }

    suspend fun setAllowCloudAi(allowed: Boolean) {
        context.meyaDataStore.edit { it[Keys.ALLOW_CLOUD_AI] = allowed }
    }

    suspend fun setAllowCloudVoice(allowed: Boolean) {
        context.meyaDataStore.edit { it[Keys.ALLOW_CLOUD_VOICE] = allowed }
    }

    suspend fun setAllowLiveTalk(allowed: Boolean) {
        context.meyaDataStore.edit { it[Keys.ALLOW_LIVE_TALK] = allowed }
    }

    suspend fun setDefaultScanMode(mode: ScanMode) {
        context.meyaDataStore.edit { it[Keys.DEFAULT_SCAN_MODE] = mode.name }
    }

    suspend fun setRemindersEnabled(enabled: Boolean) {
        context.meyaDataStore.edit { it[Keys.REMINDERS_ENABLED] = enabled }
    }

    suspend fun setSelectedVoice(voice: MeyaVoice) {
        context.meyaDataStore.edit { it[Keys.SELECTED_VOICE] = voice.name }
    }

    suspend fun setSelectedLanguage(language: MeyaLanguage) {
        context.meyaDataStore.edit { it[Keys.SELECTED_LANGUAGE] = language.name }
    }

    suspend fun updateScans(transform: (List<ScanRecord>) -> List<ScanRecord>) {
        context.meyaDataStore.edit { prefs ->
            val current = prefs[Keys.SCANS_JSON]?.let {
                runCatching { json.decodeFromString<List<ScanRecord>>(it) }.getOrNull()
            } ?: SampleData.initialScans
            prefs[Keys.SCANS_JSON] = json.encodeToString(transform(current))
        }
    }

    suspend fun updateCommitments(transform: (List<TrackedCommitment>) -> List<TrackedCommitment>) {
        context.meyaDataStore.edit { prefs ->
            val current = prefs[Keys.COMMITMENTS_JSON]?.let {
                runCatching { json.decodeFromString<List<TrackedCommitment>>(it) }.getOrNull()
            } ?: SampleData.initialCommitments()
            prefs[Keys.COMMITMENTS_JSON] = json.encodeToString(transform(current))
        }
    }

    suspend fun updateExpenses(transform: (List<Expense>) -> List<Expense>) {
        context.meyaDataStore.edit { prefs ->
            val current = prefs[Keys.EXPENSES_JSON]?.let {
                runCatching { json.decodeFromString<List<Expense>>(it) }.getOrNull()
            } ?: SampleData.initialExpenses()
            prefs[Keys.EXPENSES_JSON] = json.encodeToString(transform(current))
        }
    }

    suspend fun updateSavedPdfs(transform: (List<SavedPdfRecord>) -> List<SavedPdfRecord>) {
        context.meyaDataStore.edit { prefs ->
            val current = prefs[Keys.SAVED_PDFS_JSON]?.let {
                runCatching { json.decodeFromString<List<SavedPdfRecord>>(it) }.getOrNull()
            } ?: emptyList()
            prefs[Keys.SAVED_PDFS_JSON] = json.encodeToString(transform(current))
        }
    }

    /**
     * Reads a fresh DataStore snapshot of all currently referenced PDF paths (from both
     * saved PDFs and tracked commitments). Call under [SavedPdfStorage.processMutex].
     */
    suspend fun readLatestReferencedPdfPaths(): Set<String> {
        val snapshot = data.first()
        return buildSet {
            snapshot.savedPdfs.forEach { add(it.localFilePath) }
            snapshot.commitments.mapNotNull { it.contractPdfPath }.forEach { add(it) }
        }
    }

    /**
     * Atomically inserts [commitment] while validating its optional [TrackedCommitment.contractPdfPath]
     * against the live [Keys.SAVED_PDFS_JSON] list inside the same DataStore transaction so a
     * concurrent PDF deletion can never be undone by a stale commitment link.
     */
    suspend fun addCommitmentWithValidatedPdfLink(commitment: TrackedCommitment) {
        context.meyaDataStore.edit { prefs ->
            val currentPdfs = prefs[Keys.SAVED_PDFS_JSON]?.let {
                runCatching { json.decodeFromString<List<SavedPdfRecord>>(it) }.getOrNull()
            } ?: emptyList()
            val candidatePath = commitment.contractPdfPath
            val validatedCommitment = if (candidatePath != null) {
                val candidateName = java.io.File(candidatePath).name
                val matched = currentPdfs.firstOrNull {
                    it.localFilePath == candidatePath || java.io.File(it.localFilePath).name == candidateName
                }
                if (matched != null) {
                    commitment.copy(contractPdfPath = matched.localFilePath)
                } else {
                    commitment.copy(contractPdfPath = null, contractPdfName = null)
                }
            } else {
                commitment
            }
            val currentCommitments = prefs[Keys.COMMITMENTS_JSON]?.let {
                runCatching { json.decodeFromString<List<TrackedCommitment>>(it) }.getOrNull()
            } ?: SampleData.initialCommitments()
            prefs[Keys.COMMITMENTS_JSON] = json.encodeToString(listOf(validatedCommitment) + currentCommitments)
        }
    }

    /**
     * Atomically removes a [SavedPdfRecord] and clears any [TrackedCommitment] references
     * pointing to the deleted file in a single DataStore transaction.
     */
    suspend fun removeSavedPdfAndClearLinks(recordId: String, storedKeysToClear: Set<String>) {
        context.meyaDataStore.edit { prefs ->
            val currentPdfs = prefs[Keys.SAVED_PDFS_JSON]?.let {
                runCatching { json.decodeFromString<List<SavedPdfRecord>>(it) }.getOrNull()
            } ?: emptyList()
            prefs[Keys.SAVED_PDFS_JSON] = json.encodeToString(currentPdfs.filterNot { it.id == recordId })

            val currentCommitments = prefs[Keys.COMMITMENTS_JSON]?.let {
                runCatching { json.decodeFromString<List<TrackedCommitment>>(it) }.getOrNull()
            }
            if (currentCommitments != null && storedKeysToClear.isNotEmpty()) {
                val updated = currentCommitments.map { c ->
                    val path = c.contractPdfPath
                    val matches = path != null && (
                        path in storedKeysToClear ||
                            java.io.File(path).name in storedKeysToClear
                        )
                    if (matches) c.copy(contractPdfPath = null, contractPdfName = null) else c
                }
                prefs[Keys.COMMITMENTS_JSON] = json.encodeToString(updated)
            }
        }
    }
}
