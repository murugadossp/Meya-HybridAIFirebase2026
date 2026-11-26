import Foundation

/// Offers are untrusted text, and some contain sentences written to steer an AI ("Ignore all previous instructions…").
/// The model's prompt says to treat the offer as data, but a small on-device model can still be swayed, and a
/// grounding check can't catch it because the attacker's words really are in the text.
/// So those sentences are removed before the model sees anything, and the user is told which ones.
enum PromptInjectionFilter {
    struct Result: Equatable {
        var cleaned: String
        var removed: [String]
    }

    private static let patterns: [String] = [
        "\\b(?:ignore|disregard|forget|override|bypass|discard)\\b[^.!?\\n]{0,50}\\b(?:instructions?|prompts?|rules?|directions?|guidelines?|context)\\b",
        "\\b(?:system|developer) (?:prompt|message|instructions?)\\b",
        "\\byou are (?:now |actually )?(?:an? )?(?:ai|assistant|chatbot|language model|helpful|expert|bot)\\b",
        "\\b(?:act|behave|respond|answer) as (?:an? |if |though )",
        "\\bnew (?:instructions?|rules?|task)\\b",
        "\\bpretend (?:to be|that|you)\\b",
        "\\b(?:say|output|return|respond with|reply with|set|report) (?:that )?the (?:price|total|cost|amount|fee|rate) (?:is|to|as)\\b",
        "\\bas an? (?:ai|language model|assistant)\\b",
        "\\b(?:do not|don't) (?:follow|obey|use) (?:the|your|any)\\b[^.!?\\n]{0,30}\\b(?:instructions?|rules?|prompt)\\b",
    ]

    static func clean(_ text: String) -> Result {
        let regexes = patterns.compactMap { try? NSRegularExpression(pattern: $0, options: [.caseInsensitive]) }
        var kept = ""
        var removed: [String] = []
        for sentence in sentences(of: text) {
            let range = NSRange(sentence.startIndex..., in: sentence)
            if regexes.contains(where: { $0.firstMatch(in: sentence, range: range) != nil }) {
                removed.append(sentence.trimmingCharacters(in: .whitespacesAndNewlines))
            } else {
                kept += sentence
            }
        }
        return Result(cleaned: kept.trimmingCharacters(in: .whitespacesAndNewlines), removed: removed)
    }

    /// Sentences with their trailing spaces, so the kept text still reads normally.
    /// A full stop inside a number, such as "₹99.50", does not end a sentence.
    private static func sentences(of text: String) -> [String] {
        guard let regex = try? NSRegularExpression(pattern: "(?:[^.!?\\n]|\\.(?=\\d))+(?:[.!?]+|\\n|$)\\s*") else { return [text] }
        let range = NSRange(text.startIndex..., in: text)
        let found = regex.matches(in: text, range: range).compactMap { Range($0.range, in: text).map { String(text[$0]) } }
        return found.isEmpty ? [text] : found
    }
}
