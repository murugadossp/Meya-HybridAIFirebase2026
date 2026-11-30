package com.meya.truecost.domain

data class TextChunk(
    val text: String,
    val firstPage: Int,
    val pages: Set<Int> = setOf(firstPage)
)

object TextChunker {
    fun chunks(pages: List<String>, maxWords: Int = 700): List<TextChunk> {
        val result = mutableListOf<TextChunk>()
        val current = mutableListOf<String>()
        val currentPages = linkedSetOf<Int>()
        var currentWords = 0
        var currentPage = 1

        fun flush() {
            if (current.isEmpty()) return
            result.add(TextChunk(current.joinToString("\n\n"), currentPage, currentPages.toSet()))
            current.clear()
            currentPages.clear()
            currentWords = 0
        }

        pages.forEachIndexed { pageIdx, page ->
            val pageNum = pageIdx + 1
            val paragraphs = page.split("\n\n").map { it.trim() }.filter { it.isNotEmpty() }
            for (paragraph in paragraphs) {
                val words = paragraph.split(Regex("\\s+")).filter { it.isNotBlank() }
                if (words.size > maxWords) {
                    flush()
                    var start = 0
                    while (start < words.size) {
                        val end = minOf(start + maxWords, words.size)
                        result.add(TextChunk(words.subList(start, end).joinToString(" "), pageNum, setOf(pageNum)))
                        start = end
                    }
                    continue
                }
                if (currentWords + words.size > maxWords) flush()
                if (current.isEmpty()) currentPage = pageNum
                current.add(paragraph)
                currentPages.add(pageNum)
                currentWords += words.size
            }
        }
        flush()
        return result
    }
}

sealed class AdComparison {
    data object NotInAd : AdComparison()
    data class Differs(val adSaid: String) : AdComparison()
    data object MatchesAd : AdComparison()
    data object NoAd : AdComparison()
}

data class AuditFinding(
    val id: String,
    val field: TermField?,
    val title: String,
    val detail: String,
    val quote: String,
    val page: Int?,
    val comparison: AdComparison
) {
    val isNewInformation: Boolean
        get() = comparison is AdComparison.NotInAd || comparison is AdComparison.Differs
}

data class AuditResult(
    val fileName: String,
    val terms: OfferTerms,
    val findings: List<AuditFinding>,
    val conflicts: List<TermField>,
    val pageCount: Int,
    val wordCount: Int,
    val chunkCount: Int,
    val source: InferenceSourceKind,
    val linkedOfferSummary: String? = null,
    val auditedOfferId: String? = null,
    val failedChunks: Int = 0,
    val unauditedPages: List<Int> = emptyList(),
    val renewalNoticeDays: Int? = null,
    val renewalNoticeFromRenewalDate: Boolean = false,
    val hasRenewalNoticeConflict: Boolean = false,
    val renewalIntervalMonths: Int? = null,
    val localFilePath: String? = null
) {
    val newCount: Int get() = findings.count { it.isNewInformation }
    val isIncomplete: Boolean get() = failedChunks > 0 || unauditedPages.isNotEmpty()
}

object ContractAuditor {

    fun merge(new: OfferTerms, merged: OfferTerms, conflicts: MutableList<TermField>): OfferTerms {
        var out = merged
        val evidence = out.evidence.toMutableList()
        for (field in TermField.entries) {
            if (!new.hasValue(field)) continue
            if (!out.hasValue(field)) {
                out = copyField(field, from = new, to = out)
                new.evidence.firstOrNull { it.field == field.rawValue }?.let { evidence.add(it) }
            } else if (!sameField(field, out, new) && !conflicts.contains(field)) {
                conflicts.add(field)
            }
        }
        return out.copy(evidence = evidence)
    }

    fun findings(terms: OfferTerms, document: LoadedDocument, ad: OfferTerms?): List<AuditFinding> {
        val validAd = ad?.takeIf { it.hasAnyValue }
        val order = listOf(
            TermField.AUTO_RENEWS,
            TermField.CANCELLATION_FEE,
            TermField.TAX_EXCLUDED_PERCENT,
            TermField.MINIMUM_COMMITMENT_MONTHS,
            TermField.INTRO_PRICE,
            TermField.ADVERTISED_PRICE,
            TermField.BILLING_PERIOD,
            TermField.CURRENCY
        )
        val cost = Finance.commitmentCost(terms)
        return order.mapNotNull { field ->
            if (!terms.hasValue(field)) return@mapNotNull null
            val (title, detail) = describeField(field, terms, cost) ?: return@mapNotNull null
            val quote = terms.quoteFor(field)
            val matchesAd = if (field == TermField.INTRO_PRICE && validAd != null) {
                sameField(TermField.INTRO_PRICE, validAd, terms) && sameField(TermField.INTRO_MONTHS, validAd, terms)
            } else if (validAd != null) {
                sameField(field, validAd, terms)
            } else {
                false
            }
            val comparison = when {
                validAd == null -> AdComparison.NoAd
                !validAd.hasValue(field) -> AdComparison.NotInAd
                !matchesAd -> {
                    val adText = describeField(field, validAd, Finance.commitmentCost(validAd))?.first ?: "something else"
                    AdComparison.Differs(adText)
                }
                else -> AdComparison.MatchesAd
            }
            AuditFinding(
                id = field.rawValue,
                field = field,
                title = title,
                detail = detail,
                quote = quote,
                page = pageOf(quote, document),
                comparison = comparison
            )
        }.sortedByDescending { it.isNewInformation }
    }

    fun pageOf(quote: String, document: LoadedDocument): Int? {
        val target = Finance.normalise(quote)
        if (target.isEmpty()) return null
        val idx = document.pages.indexOfFirst { Finance.normalise(it).contains(target) }
        return if (idx >= 0) idx + 1 else null
    }

    private fun copyField(field: TermField, from: OfferTerms, to: OfferTerms): OfferTerms = when (field) {
        TermField.CURRENCY -> to.copy(currency = from.currency)
        TermField.ADVERTISED_PRICE -> to.copy(advertisedPrice = from.advertisedPrice)
        TermField.BILLING_PERIOD -> to.copy(billingPeriod = from.billingPeriod)
        TermField.MINIMUM_COMMITMENT_MONTHS -> to.copy(minimumCommitmentMonths = from.minimumCommitmentMonths)
        TermField.INTRO_PRICE -> to.copy(introPrice = from.introPrice)
        TermField.INTRO_MONTHS -> to.copy(introMonths = from.introMonths)
        TermField.TAX_EXCLUDED_PERCENT -> to.copy(taxExcludedPercent = from.taxExcludedPercent)
        TermField.CANCELLATION_FEE -> to.copy(cancellationFee = from.cancellationFee)
        TermField.AUTO_RENEWS -> to.copy(autoRenews = from.autoRenews)
    }

    private fun sameField(field: TermField, a: OfferTerms, b: OfferTerms): Boolean {
        return copyField(field, from = b, to = a) == a
    }

    private fun currencyPrefix(currency: Currency?): String = when (currency) {
        Currency.INR -> "₹"
        Currency.USD -> "US$"
        Currency.AUD -> "A$"
        Currency.OTHER, null -> ""
    }

    private fun describeField(field: TermField, t: OfferTerms, cost: CommitmentCost): Pair<String, String>? {
        val sym = currencyPrefix(t.currency)
        return when (field) {
            TermField.AUTO_RENEWS -> when (t.autoRenews) {
                true -> "Auto-renews" to "Membership renews automatically unless cancelled in time."
                false -> "Does not auto-renew" to "Contract states membership does not renew automatically."
                null -> null
            }
            TermField.CANCELLATION_FEE -> t.cancellationFee?.let { fee ->
                if (fee == 0.0) "No cancellation fee" to "The offer states there is no exit fee."
                else "$sym${Finance.plain(fee)} cancellation fee" to "Charged if cancelled before the minimum term."
            }
            TermField.TAX_EXCLUDED_PERCENT -> t.taxExcludedPercent?.let { tax ->
                if (tax == 0.0) "Taxes included" to "All applicable taxes are included."
                else "${Finance.plain(tax)}% GST not included" to
                    if (cost.tax > 0) "Adds ${Finance.formatINR(cost.tax)} over the term." else "Added on top of base price."
            }
            TermField.MINIMUM_COMMITMENT_MONTHS -> t.minimumCommitmentMonths?.let { m ->
                "$m-month commitment" to "You're committing to $m months."
            }
            TermField.INTRO_PRICE -> t.introPrice?.let { p ->
                val m = t.introMonths
                "Intro price $sym${Finance.plain(p)}" to if (m != null) "Applies for the first $m month(s)." else "Intro duration not stated."
            }
            TermField.ADVERTISED_PRICE -> t.advertisedPrice?.let { p ->
                "$sym${Finance.plain(p)} base price" to (t.billingPeriod?.wireName?.replace('_', ' ') ?: "period not stated")
            }
            TermField.BILLING_PERIOD -> t.billingPeriod?.let { bp ->
                "Billed ${bp.wireName.replace('_', ' ')}" to "Stated billing frequency."
            }
            TermField.CURRENCY -> t.currency?.let { c ->
                "Currency ${c.wireName}" to "Detected offer currency."
            }
            TermField.INTRO_MONTHS -> null
        }
    }
}
