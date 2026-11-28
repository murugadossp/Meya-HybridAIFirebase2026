import Foundation

enum ContractClauses {
    private static let annualFee = try! NSRegularExpression(
        pattern: #"(?i)\b(?:annual|yearly)\s+(?:[\p{L}]+\s+){0,3}?maintenance\s+fee\s+(?:of\s+|is\s+)?(?:₹|INR\s*|Rs\.?\s*)([0-9][0-9,]*(?:\.[0-9]{1,2})?)(?![\d.,])"#
    )
    private static let advanceNotice = try! NSRegularExpression(
        pattern: #"(?i)\b([0-9]{1,3})\s+days?\s+(?:before|prior to)\s+(?:the\s+)?(?:expiry|expiration|end of (?:the\s+)?(?:term|commitment))\b"#
    )
    private static let renewal = #"(?i)\b(?:renew\w*\s+automatically|automat(?:ic(?:ally)?)[^.!?]{0,30}\brenew\w*)\b"#

    static func maintenance(in document: LoadedDocument, sourcePages: LoadedDocument, adText: String?) -> AuditFinding? {
        for sentence in sentences(in: document) {
            guard sentence.range(of: #"(?i)\b(?:waived|refunded|optional|no annual|not payable|not charged)\b"#, options: .regularExpression) == nil,
                  let match = annualFee.firstMatch(in: sentence, range: NSRange(sentence.startIndex..., in: sentence)),
                  let digits = Range(match.range(at: 1), in: sentence),
                  let paise = ExpenseReader.paise(from: sentence[digits].replacingOccurrences(of: ",", with: "")) else { continue }
            var comparison: AdComparison = .noAd
            if let adText {
                let adFee = annualFee.firstMatch(in: adText, range: NSRange(adText.startIndex..., in: adText))
                    .flatMap { Range($0.range(at: 1), in: adText) }
                    .flatMap { ExpenseReader.paise(from: adText[$0].replacingOccurrences(of: ",", with: "")) }
                if adFee == paise { comparison = .matchesAd }
                else if let adFee { comparison = .differs(adSaid: Money.format(adFee, trimmed: true)) }
                else { comparison = .notInAd }
            }
            return AuditFinding(field: nil, title: "\(Money.format(paise, trimmed: true)) yearly maintenance fee",
                                detail: "Separate from the cost calculated from the offer.",
                                quote: sentence, page: ContractAuditor.page(of: sentence, in: sourcePages),
                                comparison: comparison)
        }
        return nil
    }

    static func notice(in document: LoadedDocument, sourcePages: LoadedDocument) -> CommitmentAudit.RenewalNotice? {
        let clauses = sentences(in: document).compactMap { sentence -> CommitmentAudit.RenewalNotice? in
            guard sentence.range(of: renewal, options: .regularExpression) != nil,
                  sentence.range(of: #"(?i)\b(?:unless|cancel\w*|notice)\b"#, options: .regularExpression) != nil,
                  let match = advanceNotice.firstMatch(in: sentence, range: NSRange(sentence.startIndex..., in: sentence)),
                  let digits = Range(match.range(at: 1), in: sentence),
                  let days = Int(sentence[digits]), (1...365).contains(days),
                  let page = ContractAuditor.page(of: sentence, in: sourcePages) else { return nil }
            return CommitmentAudit.RenewalNotice(daysBeforeExpiry: days, quote: sentence, page: page)
        }
        guard let first = clauses.first, clauses.allSatisfy({ $0.daysBeforeExpiry == first.daysBeforeExpiry }) else { return nil }
        return first
    }

    private static func sentences(in document: LoadedDocument) -> [String] {
        document.pages.flatMap { page in
            PromptInjectionFilter.clean(page).cleaned.replacingOccurrences(of: #"[.!?](?=\s|$)|\n+"#,
                                      with: "\n", options: .regularExpression)
                .split(separator: "\n")
                .map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }
                .filter { !$0.isEmpty }
        }
    }
}
