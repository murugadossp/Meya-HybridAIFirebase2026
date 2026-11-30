package com.meya.truecost.domain

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class BillingPeriod(val wireName: String) {
    @SerialName("monthly") MONTHLY("monthly"),
    @SerialName("yearly") YEARLY("yearly"),
    @SerialName("one_time") ONE_TIME("one_time")
}

@Serializable
enum class Currency(val wireName: String) {
    @SerialName("INR") INR("INR"),
    @SerialName("USD") USD("USD"),
    @SerialName("AUD") AUD("AUD"),
    @SerialName("OTHER") OTHER("OTHER")
}

enum class TermField(val rawValue: String) {
    CURRENCY("currency"),
    ADVERTISED_PRICE("advertised_price"),
    BILLING_PERIOD("billing_period"),
    MINIMUM_COMMITMENT_MONTHS("minimum_commitment_months"),
    INTRO_PRICE("intro_price"),
    INTRO_MONTHS("intro_months"),
    TAX_EXCLUDED_PERCENT("tax_excluded_percent"),
    CANCELLATION_FEE("cancellation_fee"),
    AUTO_RENEWS("auto_renews");

    companion object {
        fun fromRaw(raw: String): TermField? = entries.firstOrNull { it.rawValue == raw }
    }
}

@Serializable
data class TermEvidence(
    val field: String,
    val quote: String
)

/**
 * The terms extracted from an offer. `null` always means "not stated", never zero.
 */
@Serializable
data class OfferTerms(
    val currency: Currency? = null,
    @SerialName("advertised_price") val advertisedPrice: Double? = null,
    @SerialName("billing_period") val billingPeriod: BillingPeriod? = null,
    @SerialName("minimum_commitment_months") val minimumCommitmentMonths: Int? = null,
    @SerialName("intro_price") val introPrice: Double? = null,
    @SerialName("intro_months") val introMonths: Int? = null,
    @SerialName("tax_excluded_percent") val taxExcludedPercent: Double? = null,
    @SerialName("cancellation_fee") val cancellationFee: Double? = null,
    @SerialName("auto_renews") val autoRenews: Boolean? = null,
    val evidence: List<TermEvidence> = emptyList()
) {
    val hasAnyValue: Boolean
        get() = TermField.entries.any { hasValue(it) }

    fun hasValue(field: TermField): Boolean = when (field) {
        TermField.CURRENCY -> currency != null
        TermField.ADVERTISED_PRICE -> advertisedPrice != null
        TermField.BILLING_PERIOD -> billingPeriod != null
        TermField.MINIMUM_COMMITMENT_MONTHS -> minimumCommitmentMonths != null
        TermField.INTRO_PRICE -> introPrice != null
        TermField.INTRO_MONTHS -> introMonths != null
        TermField.TAX_EXCLUDED_PERCENT -> taxExcludedPercent != null
        TermField.CANCELLATION_FEE -> cancellationFee != null
        TermField.AUTO_RENEWS -> autoRenews != null
    }

    fun clear(field: TermField): OfferTerms = when (field) {
        TermField.CURRENCY -> copy(currency = null)
        TermField.ADVERTISED_PRICE -> copy(advertisedPrice = null)
        TermField.BILLING_PERIOD -> copy(billingPeriod = null)
        TermField.MINIMUM_COMMITMENT_MONTHS -> copy(minimumCommitmentMonths = null)
        TermField.INTRO_PRICE -> copy(introPrice = null)
        TermField.INTRO_MONTHS -> copy(introMonths = null)
        TermField.TAX_EXCLUDED_PERCENT -> copy(taxExcludedPercent = null)
        TermField.CANCELLATION_FEE -> copy(cancellationFee = null)
        TermField.AUTO_RENEWS -> copy(autoRenews = null)
    }

    fun quoteFor(field: TermField): String =
        evidence.firstOrNull { it.field == field.rawValue }?.quote?.trim().orEmpty()
}

@Serializable
enum class ScanMode(val label: String, val description: String) {
    PRIVATE("Private", "Private reads the offer on this phone. Nothing is sent."),
    SMART("Smart", "Starts on-device with Gemini Nano; asks your approval before using cloud."),
    CLOUD("Cloud", "Uses Gemini in the cloud via Firebase AI Logic after you approve masked text.")
}

@Serializable
enum class InferenceSourceKind {
    ON_DEVICE,
    CLOUD,
    LOCAL_DEMO
}

@Serializable
data class ScanRecord(
    val id: String,
    val name: String,
    val category: String = "General",
    val text: String,
    val terms: OfferTerms,
    val source: InferenceSourceKind,
    val mode: ScanMode = ScanMode.PRIVATE,
    val seconds: Double = 0.0,
    val fromScreenshot: Boolean = false,
    val timestampEpochMs: Long = System.currentTimeMillis()
)

data class LoadedDocument(
    val fileName: String,
    val pages: List<String>,
    val localFilePath: String? = null,
    val fileSizeBytes: Long = 0L
) {
    val fullText: String get() = pages.joinToString("\n\n")
    val pageCount: Int get() = pages.size
    val wordCount: Int
        get() = fullText.trim().split(Regex("\\s+")).count { it.isNotBlank() }
}

@Serializable
data class SavedPdfRecord(
    val id: String,
    val fileName: String,
    val localFilePath: String,
    val pageCount: Int,
    val fileSizeBytes: Long = 0L,
    val savedAtEpochMs: Long = System.currentTimeMillis()
)
