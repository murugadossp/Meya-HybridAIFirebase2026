import Foundation

/// Finds details that look personal so they can be masked before anything is sent to the cloud.
/// This is a safety net, not a guarantee: the consent screen also lets the user edit the text.
enum PersonalInfoRedactor {
    struct Removed: Equatable {
        enum Kind: String { case name = "Name", phone = "Phone", email = "Email", idNumber = "ID number", account = "Account or card" }
        var kind: Kind
        var text: String
    }

    struct Result: Equatable {
        var clean: String
        var removed: [Removed]
    }

    private struct Rule {
        let kind: Removed.Kind
        let pattern: String
        var ignoreCase = false
        /// When set, only this capture group is replaced, so labels like "Member:" stay readable.
        var group = 0
    }

    private static let rules: [Rule] = [
        Rule(kind: .email, pattern: "[A-Z0-9._%+-]+@[A-Z0-9.-]+\\.[A-Z]{2,}", ignoreCase: true),
        Rule(kind: .idNumber, pattern: "\\b[A-Z]{5}[0-9]{4}[A-Z]\\b"),              // PAN
        Rule(kind: .idNumber, pattern: "\\b\\d{4}[ -]\\d{4}[ -]\\d{4}\\b"),          // Aadhaar
        Rule(kind: .phone, pattern: "(?:\\+91[ -]?)?\\b[6-9]\\d{4}[ -]?\\d{5}\\b"),  // Indian mobile
        Rule(kind: .phone, pattern: "\\+\\d{1,3}[ -]?\\d{6,12}\\b"),
        Rule(kind: .phone, pattern: "\\b\\d{2,5}[•*xX]{3,8}\\d{2,4}\\b"),            // already partly masked
        Rule(kind: .account, pattern: "\\b(?:\\d[ -]?){13,19}\\b"),
        Rule(kind: .account, pattern: "\\b\\d{9,12}\\b"),
        Rule(kind: .name,
             pattern: "\\b(?:Member|Name|Customer|Client|Subscriber|Holder|Mr|Mrs|Ms|Dr)\\.?[: ]\\s*([A-Z][a-z]+(?:\\s+[A-Z][a-z]*\\.?){0,2})", group: 1),
    ]

    static let mask = "[removed]"

    static func redact(_ text: String) -> Result {
        var current = text
        var removed: [Removed] = []
        for rule in rules {
            guard let regex = try? NSRegularExpression(pattern: rule.pattern, options: rule.ignoreCase ? [.caseInsensitive] : []) else { continue }
            let matches = regex.matches(in: current, range: NSRange(current.startIndex..., in: current))
            // Replace from the end so earlier ranges stay valid.
            for match in matches.reversed() {
                let range = match.range(at: rule.group)
                guard range.location != NSNotFound, let swiftRange = Range(range, in: current) else { continue }
                let found = String(current[swiftRange])
                if found.contains(mask) { continue }
                removed.insert(Removed(kind: rule.kind, text: found), at: 0)
                current.replaceSubrange(swiftRange, with: mask)
            }
        }
        return Result(clean: current, removed: removed)
    }
}
