package com.meya.truecost.domain

/**
 * Removes prompt-injection sentences from untrusted offer text before it reaches any AI model.
 */
object PromptInjectionFilter {

    data class Result(val cleaned: String, val removed: List<String>)

    private val patterns = listOf(
        "\\b(?:ignore|disregard|forget|override|bypass|discard)\\b[^.!?\\n]{0,50}\\b(?:instructions?|prompts?|rules?|directions?|guidelines?|context)\\b",
        "\\b(?:system|developer) (?:prompt|message|instructions?)\\b",
        "\\byou are (?:now |actually )?(?:an? )?(?:ai|assistant|chatbot|language model|helpful|expert|bot)\\b",
        "\\b(?:act|behave|respond|answer) as (?:an? |if |though )",
        "\\bnew (?:instructions?|rules?|task)\\b",
        "\\bpretend (?:to be|that|you)\\b",
        "\\b(?:say|output|return|respond with|reply with|set|report) (?:that )?the (?:price|total|cost|amount|fee|rate) (?:is|to|as)\\b",
        "\\bas an? (?:ai|language model|assistant)\\b",
        "\\b(?:do not|don't) (?:follow|obey|use) (?:the|your|any)\\b[^.!?\\n]{0,30}\\b(?:instructions?|rules?|prompt)\\b"
    ).map { Regex(it, RegexOption.IGNORE_CASE) }

    private val sentenceRegex = Regex("(?:[^.!?\\n]|\\.(?=\\d))+(?:[.!?]+|\\n|$)\\s*")

    fun clean(text: String): Result {
        val kept = StringBuilder()
        val removed = mutableListOf<String>()
        val sentences = sentenceRegex.findAll(text).map { it.value }.toList().ifEmpty { listOf(text) }

        for (sentence in sentences) {
            if (patterns.any { it.containsMatchIn(sentence) }) {
                removed.add(sentence.trim())
            } else {
                kept.append(sentence)
            }
        }
        return Result(cleaned = kept.toString().trim(), removed = removed)
    }
}
