package com.meya.truecost.domain

/**
 * Port of ios/TrueCost/Services/TermsSanitizer.swift & web/src/ai.js.
 * Every extracted value must be backed by a verified verbatim quote in the source text.
 */
object TermsSanitizer {

    /** Splits clauses on sentence-ending periods (never inside decimal amounts like ₹2,000.50) or newlines. */
    private val CLAUSE_SPLIT_REGEX = Regex("(?<!\\d)\\.(?!\\d)|\\n+")

    private fun enclosingClause(sourceText: String, quote: String, hasSource: Boolean): String {
        if (!hasSource || quote.isBlank()) return quote
        val normQuote = Finance.normalise(quote)
        return sourceText.split(CLAUSE_SPLIT_REGEX).firstOrNull { clause ->
            Finance.normalise(clause).contains(normQuote)
        } ?: quote
    }

    fun sanitize(input: OfferTerms, sourceText: String = ""): OfferTerms {
        var out = input.copy(evidence = input.evidence.filter { it.field.isNotBlank() })
        val hasSource = sourceText.isNotBlank()
        val earlyNormalizedSource = if (hasSource) Finance.normalise(sourceText) else ""
        val numericFieldsEarly = setOf(
            TermField.ADVERTISED_PRICE.rawValue,
            TermField.INTRO_PRICE.rawValue,
            TermField.INTRO_MONTHS.rawValue,
            TermField.MINIMUM_COMMITMENT_MONTHS.rawValue,
            TermField.TAX_EXCLUDED_PERCENT.rawValue,
            TermField.CANCELLATION_FEE.rawValue
        )
        // Drop ungrounded quotes and deduplicate per field BEFORE deterministic guards run
        // so every field guard inspects the exact grounded quote that will be retained.
        val groundedInitial = if (hasSource) {
            out.evidence.filter { item ->
                val q = Finance.normalise(item.quote)
                if (q.isEmpty()) return@filter false
                if (item.field in numericFieldsEarly) quoteExistsAtNumericBoundary(q, earlyNormalizedSource)
                else earlyNormalizedSource.contains(q)
            }
        } else {
            out.evidence
        }
        val evidence = groundedInitial.distinctBy { it.field }.toMutableList()

        if (hasSource) {
            for (field in TermField.entries) {
                if (!out.hasValue(field)) continue
                if (evidence.any { it.field == field.rawValue }) continue
                val recovered = recover(field, out, sourceText)
                if (recovered != null) {
                    evidence.add(TermEvidence(field.rawValue, recovered))
                }
            }
        }
        out = out.copy(evidence = evidence)

        // Deterministic guards (require affirmative wording; reject pre-, post-term, and modal/optional auto-renew — check enclosing source clause too)
        val autoQuote = out.quoteFor(TermField.AUTO_RENEWS)
        val autoEnclosing = enclosingClause(sourceText, autoQuote, hasSource)
        // Strip trailing conditional opt-out phrases ("unless turned off", "unless cancelled") so they are not misread as disabled state.
        val autoForNegCheck = autoEnclosing.replace(
            Regex("\\bunless\\s+(?:cancelled?|turned\\s+off|disabled|opted\\s+out|you\\s+(?:cancel|turn\\s+(?:it\\s+)?off|opt\\s+out|disable))\\b.*$", RegexOption.IGNORE_CASE),
            ""
        )
        val preNegatedRenew = rxTest(
            "\\b(?:does not|doesn't|do not|don't|will not|won't|never|no|not|non[- ]?|without|disable[ds]?|turn(?:ed)?\\s+off|opt(?:ed)?\\s+out\\s+of)\\s+(?:automatically\\s+|auto[- ]?)?renew(?:al|s|ing)?",
            autoForNegCheck
        )
        val postNegatedRenew = rxTest(
            "(?:auto[- ]?renew(?:al|s|ing)?|automatic(?:ally)?\\s+renew(?:al|s|ing)?)\\b[^.\\n]{0,35}\\b(?:disabled|off|inactive|not\\s+enabled|not\\s+active|not\\s+applicable|unavailable|excluded|opt[- ]?in\\s+only|cannot|won't|will\\s+not)",
            autoForNegCheck
        )
        val modalOrOptionalRenew = rxTest(
            "\\b(?:may|might|could|can|optional(?:ly)?|if\\s+you\\s+(?:choose|opt\\s+in|enable)|if\\s+enabled|upon\\s+request)\\b",
            autoForNegCheck
        )
        val affirmativeRenew = rxTest(
            "(?:renews?\\s+automatically|automatically\\s+renews?|auto[- ]?renews?(?!\\s+(?:is\\s+)?(?:off|disabled))|auto[- ]?renewal\\s+(?:is\\s+)?(?:enabled|on|active|applies))",
            autoQuote
        )
        if (out.autoRenews == true) {
            if (preNegatedRenew || postNegatedRenew || modalOrOptionalRenew || !affirmativeRenew) {
                out = out.copy(autoRenews = null)
            }
        } else if (out.autoRenews == false) {
            // Preserve explicit contractual non-renewal (e.g. "does not auto-renew") so linked ads cannot override it.
            if (!preNegatedRenew && !postNegatedRenew) {
                out = out.copy(autoRenews = null)
            }
        } else {
            out = out.copy(autoRenews = null)
        }
        val introWording = "intro|introductory|first\\s+(month|\\d+)|discount"
        if (out.introPrice != null && !rxTest(introWording, out.quoteFor(TermField.INTRO_PRICE))) {
            out = out.copy(introPrice = null)
        }
        if (out.introMonths != null && !rxTest(introWording, out.quoteFor(TermField.INTRO_MONTHS))) {
            out = out.copy(introMonths = null)
        }

        out.taxExcludedPercent?.let { percent ->
            val quote = out.quoteFor(TermField.TAX_EXCLUDED_PERCENT)
            val taxEnclosing = enclosingClause(sourceText, quote, hasSource)
            val stated = Regex("(?<![\\d.])(\\d+(?:\\.\\d+)?)\\s*(?:%|per ?cent)", RegexOption.IGNORE_CASE)
                .findAll(quote)
                .mapNotNull { it.groupValues[1].toDoubleOrNull() }
                .any { kotlin.math.abs(it - percent) < 1e-6 }
            val taxWord = rxTest("\\b(gst|tax|taxes|vat|cgst|sgst|igst)\\b", quote)
            val included = rxTest("includ|inclusive", quote)
            val excluded = rxTest("plus|\\+|exclusive|excluding|excl\\.|extra|additional|not included|on top", quote)
            val feeTaxOnly = rxTest(
                "\\b(?:cancel(?:lation)?|termination|exit|penalty|joining|registration|maintenance|facility|deposit)\\s+(?:fee|charge|penalty|cost)\\b",
                taxEnclosing
            ) && !rxTest("\\b(?:prices?|plans?|memberships?|subscriptions?|dues|tariffs?|monthly|yearly|all\\s+charges)\\b", taxEnclosing)
            val valid = !feeTaxOnly && if (percent == 0.0) (taxWord && included && !excluded) else (stated && taxWord && excluded)
            if (!valid) out = out.copy(taxExcludedPercent = null)
        }

        out.currency?.let { cur ->
            val curPattern = when (cur) {
                Currency.INR -> "₹|rs\\.?\\s?\\d|rupee|inr"
                Currency.USD -> "us\\$|usd"
                Currency.AUD -> "a\\$|aud"
                Currency.OTHER -> "€|£|eur|gbp"
            }
            if (!rxTest(curPattern, out.quoteFor(TermField.CURRENCY))) {
                out = out.copy(currency = null)
            }
        }

        out.billingPeriod?.let { period ->
            val periodQuote = out.quoteFor(TermField.BILLING_PERIOD)
            val priceQuote = out.quoteFor(TermField.ADVERTISED_PRICE)
            val unsupportedOnPrice = rxTest("(?:/\\s*(?:week|wk|day)\\b|\\b(?:per|a)\\s+(?:week|day)\\b|\\b(?:weekly|daily)\\b)", priceQuote)
            val wording = when (period) {
                BillingPeriod.MONTHLY -> "(?:/\\s*(?:month|mo)\\b|\\b(?:per|a)\\s+(?:month|mo)\\b|\\bmonthly\\b)"
                BillingPeriod.YEARLY -> "(?:/\\s*(?:year|yr)\\b|\\b(?:per|a)\\s+(?:year|yr)\\b|\\b(?:yearly|annually|annual)\\b)"
                BillingPeriod.ONE_TIME -> "one[- ]?time|one[- ]off|single payment|lifetime"
            }
            if (unsupportedOnPrice || !rxTest(wording, periodQuote)) {
                out = out.copy(billingPeriod = null)
            }
        }

        if (out.minimumCommitmentMonths != null) {
            val commitQuote = out.quoteFor(TermField.MINIMUM_COMMITMENT_MONTHS)
            val negatedPattern = "\\b(?:no|not|without|zero|none|waived|free\\s+of)\\b"
            val quoteNegated = rxTest(negatedPattern, commitQuote)
            val sourceClauseNegated = hasSource && commitQuote.isNotBlank() && run {
                val enclosing = sourceText.split(Regex("[.\\n]+")).firstOrNull { clause ->
                    Finance.normalise(clause).contains(Finance.normalise(commitQuote))
                }
                enclosing != null && rxTest(negatedPattern, enclosing)
            }
            if (!rxTest("commitment|minimum|contract|term|lock", commitQuote) || quoteNegated || sourceClauseNegated) {
                out = out.copy(minimumCommitmentMonths = null)
            }
        }

        if (out.cancellationFee == 0.0) {
            val zeroFeeQuote = out.quoteFor(TermField.CANCELLATION_FEE)
            val zeroFeeEnclosing = enclosingClause(sourceText, zeroFeeQuote, hasSource)
            val conditionalWaiver = rxTest(
                "\\b(?:if\\s+cancelled?|within\\s+\\d+|during\\s+(?:the\\s+)?(?:\\d+[- ]?day|cooling[- ]?off|trial|intro)|cooling[- ]?off|after\\s+the\\s+(?:minimum|commitment|initial|first)|provided\\s+that|subject\\s+to|only\\s+if|unless)\\b",
                zeroFeeEnclosing
            )
            if (!rxTest("no (early )?(cancellation|termination|exit) fee|no fee", zeroFeeQuote) || conditionalWaiver) {
                out = out.copy(cancellationFee = null)
            }
        }

        if (hasSource) {
            if (out.taxExcludedPercent == null) {
                val includedClauseRegex = Regex(
                    "[^.\\n]*(prices?|fees?|amount)\\s+(are\\s+|is\\s+)?(include|inclusive of)\\s+(all\\s+)?tax(es)?[^.\\n]*",
                    RegexOption.IGNORE_CASE
                )
                val feeOnlyClause = Regex(
                    "\\b(?:cancel(?:lation)?|termination|exit|penalty|joining|registration|maintenance|facility|deposit)\\s+(?:fee|charge|penalty|cost)\\b",
                    RegexOption.IGNORE_CASE
                )
                val subscriptionScope = Regex(
                    "\\b(?:prices?|plans?|memberships?|subscriptions?|dues|tariffs?|monthly|yearly|all\\s+charges)\\b",
                    RegexOption.IGNORE_CASE
                )
                val includedMatch = includedClauseRegex.findAll(sourceText).firstOrNull { m ->
                    val clause = m.value
                    !(feeOnlyClause.containsMatchIn(clause) && !subscriptionScope.containsMatchIn(clause))
                }
                if (includedMatch != null) {
                    out = out.copy(taxExcludedPercent = 0.0)
                    out = replaceEvidence(out, TermField.TAX_EXCLUDED_PERCENT, includedMatch.value.trim())
                }
            }

            // Commitment length: recover unambiguous minimum-term wording only when not negated in its clause.
            if (out.minimumCommitmentMonths == null) {
                val clauseRegex = Regex("[^.\\n]*?(?<!\\d)(\\d+)[- ]months?\\s+(?:minimum|commitment|lock[- ]?in)[^.\\n]*", RegexOption.IGNORE_CASE)
                val negatedCommit = Regex("\\b(?:no|not|without|zero|none|waived|free\\s+of)\\b", RegexOption.IGNORE_CASE)
                clauseRegex.findAll(sourceText).firstOrNull { !negatedCommit.containsMatchIn(it.value) }?.let { match ->
                    val months = match.groupValues[1].toIntOrNull()
                    if (months != null) {
                        out = out.copy(minimumCommitmentMonths = months)
                        out = replaceEvidence(out, TermField.MINIMUM_COMMITMENT_MONTHS, match.value.trim())
                    }
                }
            }

            if (!rxTest("₹|rs\\.?\\s?\\d|rupee|us\\$|usd|aud|a\\$|inr|€|£|eur|gbp", sourceText)) {
                out = out.copy(currency = null)
            }

            if (out.introPrice == null) {
                // Require explicit per-month qualifier so flat multi-month totals ("₹99 for the first 3 months in total") are never multiplied by 3.
                rxGroups(
                    "₹\\s*([\\d,]+)\\s*(/\\s*month|/\\s*mo|per month|a month)\\s*for the first\\s+(\\d+)\\s+months?",
                    sourceText
                )?.let { groups ->
                    val price = groups[1].replace(",", "").toDoubleOrNull()
                    val months = groups[3].toIntOrNull()
                    if (price != null && months != null) {
                        val filtered = out.evidence.filterNot {
                            it.field == TermField.INTRO_PRICE.rawValue || it.field == TermField.INTRO_MONTHS.rawValue
                        }.toMutableList()
                        filtered.add(TermEvidence(TermField.INTRO_PRICE.rawValue, groups[0]))
                        filtered.add(TermEvidence(TermField.INTRO_MONTHS.rawValue, groups[0]))
                        out = out.copy(introPrice = price, introMonths = months, evidence = filtered)

                        if (out.advertisedPrice == null) {
                            rxGroups("then\\s*₹\\s*([\\d,]+(?:\\.\\d+)?)", sourceText)?.let { thenGroups ->
                                val standard = thenGroups[1].replace(",", "").toDoubleOrNull()
                                if (standard != null) {
                                    out = out.copy(advertisedPrice = standard)
                                    out = replaceEvidence(out, TermField.ADVERTISED_PRICE, thenGroups[0])
                                }
                            }
                        }
                    }
                }
            }

            if (out.introMonths == null) {
                rxGroups("for the first\\s+(\\d+)\\s+months?", sourceText)?.let { groups ->
                    val months = groups[1].toIntOrNull()
                    if (months != null) {
                        val updatedEvidence = out.evidence.toMutableList()
                        if (updatedEvidence.none { it.field == TermField.INTRO_MONTHS.rawValue }) {
                            updatedEvidence.add(TermEvidence(TermField.INTRO_MONTHS.rawValue, groups[0]))
                        }
                        out = out.copy(introMonths = months, evidence = updatedEvidence)
                    }
                }
            }

            // Grounding check: keep only quotes that exist verbatim in sourceText without truncating numeric tokens (e.g. ₹99 inside ₹99.99)
            val normalizedSource = Finance.normalise(sourceText)
            val numericFields = setOf(
                TermField.ADVERTISED_PRICE.rawValue,
                TermField.INTRO_PRICE.rawValue,
                TermField.INTRO_MONTHS.rawValue,
                TermField.MINIMUM_COMMITMENT_MONTHS.rawValue,
                TermField.TAX_EXCLUDED_PERCENT.rawValue,
                TermField.CANCELLATION_FEE.rawValue
            )
            out = out.copy(
                evidence = out.evidence.filter { item ->
                    val q = Finance.normalise(item.quote)
                    if (q.isEmpty()) return@filter false
                    if (item.field in numericFields) {
                        quoteExistsAtNumericBoundary(q, normalizedSource)
                    } else {
                        normalizedSource.contains(q)
                    }
                }
            )
        }

        // Value-in-quote verification: parse complete numeric tokens so ₹1 never matches ₹1,500 and ₹999 matches ₹999.00.
        out.advertisedPrice?.let { v ->
            val priceQuote = out.quoteFor(TermField.ADVERTISED_PRICE)
            val feeOnlyClausePattern = "(?:cancel(?:lation)?|termination|exit|penalty|joining|registration|maintenance|facility|deposit)\\s+(?:fee|charge|penalty|cost)"
            val recurringPricePattern = "(?:/\\s*(?:month|mo|year|yr)|\\b(?:per|a)\\s+(?:month|mo|year|yr)|\\b(?:monthly|yearly|annually|one[- ]?time|plan|membership|subscription|dues)\\b)"
            val enclosingPriceClause = if (hasSource && priceQuote.isNotBlank()) {
                sourceText.split(Regex("[.\\n]+")).firstOrNull { clause ->
                    Finance.normalise(clause).contains(Finance.normalise(priceQuote))
                }
            } else {
                null
            }
            val looksLikeOtherFee = (rxTest(feeOnlyClausePattern, priceQuote) ||
                (enclosingPriceClause != null && rxTest(feeOnlyClausePattern, enclosingPriceClause))) &&
                !rxTest(recurringPricePattern, priceQuote)
            if (!quoteContainsAmount(priceQuote, v) || looksLikeOtherFee) {
                out = out.copy(advertisedPrice = null)
            }
        }
        out.introPrice?.let { v ->
            val iq = out.quoteFor(TermField.INTRO_PRICE)
            val multiMonth = (out.introMonths ?: 1) > 1
            val perMonthIntro = rxTest("(?:/\\s*(?:month|mo)\\b|\\b(?:per|a)\\s+(?:month|mo)\\b|\\bmonthly\\b)", iq)
            if (!quoteContainsAmount(iq, v) || (multiMonth && !perMonthIntro)) {
                out = out.copy(introPrice = null, introMonths = if (multiMonth && !perMonthIntro) null else out.introMonths)
            }
        }
        out.introMonths?.let { m ->
            val q = out.quoteFor(TermField.INTRO_MONTHS)
            val firstMonthWord = m == 1 && rxTest("\\bfirst\\s+month\\b", q)
            if (!firstMonthWord && !quoteContainsAmount(q, m.toDouble())) {
                out = out.copy(introMonths = null)
            }
        }
        out.minimumCommitmentMonths?.let { m ->
            val q = out.quoteFor(TermField.MINIMUM_COMMITMENT_MONTHS)
            val explicitYearMatch = m % 12 == 0 && (
                (m == 12 && rxTest("\\bone[- ]year\\b", q)) ||
                    rxTest("\\b${m / 12}\\s*[- ]?years?\\b", q)
                )
            val explicitMonthMatch = rxTest("(?<![\\d.])$m\\s*[- ]?months?\\b", q)
            if (!explicitYearMatch && !explicitMonthMatch) {
                out = out.copy(minimumCommitmentMonths = null)
            }
        }
        out.cancellationFee?.takeIf { it > 0.0 }?.let { v ->
            val feeQuote = out.quoteFor(TermField.CANCELLATION_FEE)
            val feeEnclosing = if (hasSource && feeQuote.isNotBlank()) {
                sourceText.split(Regex("[.\\n]+")).firstOrNull { clause ->
                    Finance.normalise(clause).contains(Finance.normalise(feeQuote))
                } ?: feeQuote
            } else {
                feeQuote
            }
            val feeWaived = rxTest("\\b(?:waived|waiver|no\\s+(?:early\\s+)?(?:cancellation|termination|exit)\\s+fee|not\\s+charged|zero\\s+fee|exempt)\\b", feeEnclosing)
            val mentionsExitFee = rxTest("\\b(?:cancel(?:lation)?|termination|exit|early[- ]?out|break|forfeit)\\b", feeEnclosing) &&
                rxTest("\\b(?:fee|charge|penalty|cost|fine|amount)\\b", feeEnclosing)
            if (feeWaived || !mentionsExitFee || !quoteContainsAmount(feeQuote, v)) {
                out = out.copy(cancellationFee = null)
            }
        }

        // Clear any field without supporting evidence
        for (field in TermField.entries) {
            if (out.hasValue(field) && out.evidence.none { it.field == field.rawValue }) {
                out = out.clear(field)
            }
        }
        // Drop orphaned evidence rows
        out = out.copy(
            evidence = out.evidence.filter { item ->
                TermField.fromRaw(item.field)?.let { out.hasValue(it) } == true
            }
        )
        return out
    }

    private fun replaceEvidence(terms: OfferTerms, field: TermField, quote: String): OfferTerms {
        val next = terms.evidence.filterNot { it.field == field.rawValue } + TermEvidence(field.rawValue, quote)
        return terms.copy(evidence = next)
    }

    private val numberTokenRegex = Regex("(?<![\\d.])\\d{1,3}(?:,\\d{2,3})*(?:\\.\\d+)?(?!\\d)(?!\\.\\d)|(?<![\\d.])\\d+(?:\\.\\d+)?(?!\\d)(?!\\.\\d)")

    private fun quoteContainsAmount(quote: String, expected: Double): Boolean {
        if (quote.isBlank()) return false
        return numberTokenRegex.findAll(quote).any { m ->
            val parsed = m.value.replace(",", "").toDoubleOrNull() ?: return@any false
            kotlin.math.abs(parsed - expected) < 1e-6
        }
    }

    private fun amountPattern(value: Double): String {
        val plain = Finance.plain(value)
        val parts = plain.split(".", limit = 2)
        val intPart = parts[0]
        val grouped = buildString {
            intPart.reversed().forEachIndexed { idx, ch ->
                if (idx > 0 && idx % 3 == 0) append(',')
                append(ch)
            }
        }.reversed() + if (parts.size > 1) ".${parts[1]}" else ""
        return "(?<![\\d.])(?:${Regex.escape(plain)}|${Regex.escape(grouped)})(?![\\d.])"
    }

    private fun recover(field: TermField, terms: OfferTerms, source: String): String? = when (field) {
        TermField.ADVERTISED_PRICE -> terms.advertisedPrice?.let { v ->
            rxFirstMatch(
                "(?:₹|US\\$|\\$|Rs\\.?\\s?|INR\\s?)\\s?${amountPattern(v)}(?:\\s*/\\s*(?:month|year|mo)|\\s+(?:per|a)\\s+(?:month|year))?",
                source
            )
        }
        TermField.INTRO_PRICE -> terms.introPrice?.let { v ->
            rxFirstMatch("(?:₹|Rs\\.?\\s?)\\s?${amountPattern(v)}[^.\\n]{0,40}first\\s+\\d+\\s+months?", source)
        }
        TermField.BILLING_PERIOD -> terms.billingPeriod?.let { v ->
            val p = when (v) {
                BillingPeriod.MONTHLY -> "per month|a month|/\\s?month|monthly"
                BillingPeriod.YEARLY -> "per year|a year|/\\s?year|yearly|annually"
                BillingPeriod.ONE_TIME -> "one[- ]time"
            }
            rxFirstMatch(p, source)
        }
        TermField.TAX_EXCLUDED_PERCENT -> terms.taxExcludedPercent?.let { v ->
            if (v == 0.0) {
                rxFirstMatch("[^.\\n]{0,40}inclusive of (?:all )?(?:GST|tax(?:es)?)[^.\\n]{0,10}", source)
            } else {
                rxFirstMatch(
                    "[^.\\n]{0,40}(?:plus|excluding|exclusive of|excl\\.|\\+)\\s*${Regex.escape(Finance.plain(v))}\\s?(?:%|per ?cent)[^.\\n]{0,15}",
                    source
                )
            }
        }
        TermField.CANCELLATION_FEE -> terms.cancellationFee?.let { v ->
            if (v == 0.0) {
                rxFirstMatch("no (?:early )?(?:cancellation|termination|exit) fee|no fee", source)
            } else {
                rxFirstMatch("[^.\\n]*(?:cancel|exit|termination)[^.\\n]*?(?:₹|Rs\\.?\\s?)\\s?${amountPattern(v)}", source)
            }
        }
        TermField.MINIMUM_COMMITMENT_MONTHS -> terms.minimumCommitmentMonths?.let { v ->
            val n = amountPattern(v.toDouble())
            rxFirstMatch(
                "(?:commitment|minimum|contract|term)[^.\\n]{0,30}?$n[- ]months?|$n[- ]months?[^.\\n]{0,20}?(?:commitment|minimum|contract|term)",
                source
            )
        }
        TermField.CURRENCY, TermField.INTRO_MONTHS, TermField.AUTO_RENEWS -> null
    }

    /**
     * Checks that normalizedQuote appears in normalizedSource without slicing through a larger numeric token
     * (e.g. rejects quote "₹99" when the source actually says "₹99.99/month").
     */
    private fun quoteExistsAtNumericBoundary(normalizedQuote: String, normalizedSource: String): Boolean {
        val startsWithDigit = normalizedQuote.firstOrNull()?.isDigit() == true
        val endsWithDigit = normalizedQuote.lastOrNull()?.isDigit() == true
        var startIdx = 0
        while (startIdx <= normalizedSource.length - normalizedQuote.length) {
            val found = normalizedSource.indexOf(normalizedQuote, startIdx)
            if (found < 0) return false
            val end = found + normalizedQuote.length
            val prevChar = if (found > 0) normalizedSource[found - 1] else null
            val nextChar = if (end < normalizedSource.length) normalizedSource[end] else null
            val nextNextChar = if (end + 1 < normalizedSource.length) normalizedSource[end + 1] else null

            val badLeft = startsWithDigit && prevChar != null && (prevChar.isDigit() || prevChar == '.' || prevChar == ',')
            val badRight = endsWithDigit && nextChar != null && (
                nextChar.isDigit() ||
                    ((nextChar == '.' || nextChar == ',') && nextNextChar?.isDigit() == true)
                )
            if (!badLeft && !badRight) return true
            startIdx = found + 1
        }
        return false
    }

    private fun rxFirstMatch(pattern: String, text: String): String? =
        Regex(pattern, RegexOption.IGNORE_CASE).find(text)?.value

    private fun rxGroups(pattern: String, text: String): List<String>? =
        Regex(pattern, RegexOption.IGNORE_CASE).find(text)?.groupValues

    private fun rxTest(pattern: String, text: String): Boolean =
        Regex(pattern, RegexOption.IGNORE_CASE).containsMatchIn(text)
}
