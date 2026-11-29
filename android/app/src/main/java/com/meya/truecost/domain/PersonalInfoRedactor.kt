package com.meya.truecost.domain

/**
 * Masks details that look personal before any text is sent to Cloud AI.
 * The Consent screen also lets the user review and edit the masked text before sending.
 */
object PersonalInfoRedactor {

    enum class Kind(val label: String) {
        NAME("Name"),
        PHONE("Phone"),
        EMAIL("Email"),
        ID_NUMBER("ID number"),
        ACCOUNT("Account or card")
    }

    data class Removed(val kind: Kind, val text: String)
    data class Result(val clean: String, val removed: List<Removed>)

    private data class Rule(
        val kind: Kind,
        val regex: Regex,
        val group: Int = 0
    )

    const val MASK = "[removed]"

    private val rules = listOf(
        Rule(Kind.EMAIL, Regex("[A-Z0-9._%+-]+@[A-Z0-9.-]+\\.[A-Z]{2,}", RegexOption.IGNORE_CASE)),
        Rule(Kind.ID_NUMBER, Regex("\\b[A-Z]{5}[0-9]{4}[A-Z]\\b", RegexOption.IGNORE_CASE)), // PAN
        Rule(Kind.ID_NUMBER, Regex("\\b\\d{4}[ -]\\d{4}[ -]\\d{4}\\b")), // Aadhaar
        Rule(Kind.PHONE, Regex("(?:\\+91[ -]?)?\\b[6-9]\\d{4}[ -]?\\d{5}\\b")), // Indian mobile
        Rule(Kind.PHONE, Regex("\\+\\d{1,3}[ -]?\\d{6,12}\\b")),
        Rule(Kind.PHONE, Regex("\\b\\d{2,5}[•*xX]{3,8}\\d{2,4}\\b")), // partially masked
        Rule(Kind.ACCOUNT, Regex("\\b(?:\\d[ -]?){13,19}\\b")),
        Rule(Kind.ACCOUNT, Regex("\\b\\d{9,12}\\b")),
        Rule(
            Kind.NAME,
            Regex("(?i)\\b(?:Member\\s+Name|Customer\\s+Name|Client\\s+Name|Subscriber\\s+Name|Holder\\s+Name|Full\\s+Name|Member|Name|Customer|Client|Subscriber|Holder|Mr|Mrs|Ms|Dr)\\.?[: ]\\s*(?!NAME\\b|PAN\\b|ID\\b|GST\\b|GSTIN\\b|UID\\b|AADHAAR\\b|PHONE\\b|EMAIL\\b|NO\\b|NUMBER\\b)((?-i:(?:[A-Z][a-z]+|[A-Z]{2,})(?:\\s+(?:[A-Z][a-z]*\\.?|[A-Z]{2,}\\.?)){0,2}))"),
            group = 1
        )
    )

    fun redact(text: String): Result {
        var current = text
        val removed = mutableListOf<Removed>()
        for (rule in rules) {
            val matches = rule.regex.findAll(current).toList()
            for (match in matches.asReversed()) {
                val targetGroup = match.groups[rule.group] ?: continue
                val found = targetGroup.value
                if (found.contains(MASK)) continue
                removed.add(0, Removed(rule.kind, found))
                current = current.replaceRange(targetGroup.range, MASK)
            }
        }
        return Result(clean = current, removed = removed)
    }
}
