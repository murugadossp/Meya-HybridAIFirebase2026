import Foundation

struct TextChunk: Equatable {
    var text: String
    /// 1-based page the part starts on.
    var firstPage: Int
}

/// Splits a long document into parts that fit the on-device model, breaking at paragraphs.
enum TextChunker {
    static func chunks(pages: [String], maxWords: Int) -> [TextChunk] {
        var chunks: [TextChunk] = []
        var current: [String] = []
        var currentWords = 0
        var currentPage = 1

        func flush() {
            guard !current.isEmpty else { return }
            chunks.append(TextChunk(text: current.joined(separator: "\n\n"), firstPage: currentPage))
            current = []
            currentWords = 0
        }

        for (pageIndex, page) in pages.enumerated() {
            let paragraphs = page.components(separatedBy: "\n\n")
                .map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }
                .filter { !$0.isEmpty }
            for paragraph in paragraphs {
                let words = OfferPrompt.wordCount(paragraph)
                if words > maxWords {
                    flush()
                    let pieces = paragraph.split(whereSeparator: { $0.isWhitespace }).map(String.init)
                    for start in stride(from: 0, to: pieces.count, by: maxWords) {
                        let piece = pieces[start..<min(start + maxWords, pieces.count)].joined(separator: " ")
                        chunks.append(TextChunk(text: piece, firstPage: pageIndex + 1))
                    }
                    continue
                }
                if currentWords + words > maxWords { flush() }
                if current.isEmpty { currentPage = pageIndex + 1 }
                current.append(paragraph)
                currentWords += words
            }
        }
        flush()
        return chunks
    }
}

/// How a contract term compares with the offer that was scanned.
enum AdComparison: Equatable {
    case notInAd
    case differs(adSaid: String)
    case matchesAd
    case noAd
}

struct AuditFinding: Identifiable {
    let field: TermField?
    let title: String
    let detail: String
    let quote: String
    let page: Int?
    let comparison: AdComparison

    var id: String { field?.rawValue ?? "annual_maintenance_fee" }
    var isNewInformation: Bool {
        if case .notInAd = comparison { return true }
        if case .differs = comparison { return true }
        return false
    }
}

struct AuditResult {
    var terms: OfferTerms
    var findings: [AuditFinding]
    /// Fields the contract states two different ways. The user has to settle these.
    var conflicts: [TermField]
    var pageCount: Int
    var wordCount: Int
    var chunkCount: Int
    var source: InferenceSource
    var renewalNotice: CommitmentAudit.RenewalNotice?

    var newCount: Int { findings.filter(\.isNewInformation).count }
}

/// Reads a whole contract in parts, merges what each part says, and compares it with the offer that was scanned.
struct ContractAuditor {
    let extractor: OfferExtracting
    var chunkWords = OfferPrompt.maxChunkWords

    func audit(
        _ document: LoadedDocument, against ad: OfferTerms?, adText: String? = nil, progress: @MainActor (Int, Int) -> Void = { _, _ in }
    ) async throws -> AuditResult {
        // An empty scan has nothing to compare with, so every contract term would look new. Treat it as no ad.
        let ad = ad.flatMap { $0.hasAnyValue ? $0 : nil }
        let chunks = TextChunker.chunks(pages: document.pages, maxWords: chunkWords)
        guard !chunks.isEmpty else { throw ExtractionError.emptyText }

        var merged = OfferTerms()
        var conflicts: [TermField] = []
        var source: InferenceSource = .onDevice
        for (index, chunk) in chunks.enumerated() {
            await progress(index + 1, chunks.count)
            let result = try await extractor.extract(text: chunk.text)
            source = result.source
            Self.merge(result.terms, into: &merged, conflicts: &conflicts)
        }
        let notice = conflicts.contains(.autoRenews) || merged.autoRenews == false
            ? nil : ContractClauses.notice(in: document, sourcePages: document)
        let findings = Self.findings(for: merged, in: document, against: ad)
        let supplemental = Self.supplementalFindings(in: document, sourcePages: document, adText: adText,
                                                     notice: notice, adRenewal: ad?.autoRenews, hasAd: ad != nil,
                                                     alreadyHasRenewal: findings.contains { $0.field == .autoRenews })
        return AuditResult(
            terms: merged,
            findings: (findings + supplemental).sorted { $0.isNewInformation && !$1.isNewInformation },
            conflicts: conflicts,
            pageCount: document.pages.count,
            wordCount: document.wordCount,
            chunkCount: chunks.count,
            source: source,
            renewalNotice: notice
        )
    }

    /// The first value wins. A later part that gives a different value marks the field as a conflict.
    static func merge(_ new: OfferTerms, into merged: inout OfferTerms, conflicts: inout [TermField]) {
        for field in TermField.allCases where new.hasValue(field) {
            if !merged.hasValue(field) {
                copy(field, from: new, to: &merged)
                if let quote = new.evidence.first(where: { $0.field == field.rawValue }) { merged.evidence.append(quote) }
            } else if !same(field, merged, new), !conflicts.contains(field) {
                conflicts.append(field)
            }
        }
    }

    private static func copy(_ field: TermField, from a: OfferTerms, to b: inout OfferTerms) {
        switch field {
        case .currency: b.currency = a.currency
        case .advertisedPrice: b.advertisedPrice = a.advertisedPrice
        case .billingPeriod: b.billingPeriod = a.billingPeriod
        case .minimumCommitmentMonths: b.minimumCommitmentMonths = a.minimumCommitmentMonths
        case .introPrice: b.introPrice = a.introPrice
        case .introMonths: b.introMonths = a.introMonths
        case .taxExcludedPercent: b.taxExcludedPercent = a.taxExcludedPercent
        case .cancellationFee: b.cancellationFee = a.cancellationFee
        case .autoRenews: b.autoRenews = a.autoRenews
        }
    }

    private static func same(_ field: TermField, _ a: OfferTerms, _ b: OfferTerms) -> Bool {
        var probe = a
        copy(field, from: b, to: &probe)
        return probe == a
    }

    static func findings(for terms: OfferTerms, in document: LoadedDocument, against ad: OfferTerms?) -> [AuditFinding] {
        let order: [TermField] = [.autoRenews, .cancellationFee, .taxExcludedPercent, .minimumCommitmentMonths,
                                  .introPrice, .advertisedPrice, .billingPeriod, .currency]
        let cost = Finance.commitmentCost(terms)
        return order.compactMap { field in
            guard terms.hasValue(field), let text = ScanSession.rowText(field, terms: terms, cost: cost) else { return nil }
            let quote = terms.quote(for: field)
            var comparison: AdComparison = .noAd
            if let ad {
                if !ad.hasValue(field) {
                    comparison = .notInAd
                } else if !same(field, ad, terms) {
                    let adText = ScanSession.rowText(field, terms: ad, cost: Finance.commitmentCost(ad))?.title ?? "something else"
                    comparison = .differs(adSaid: adText)
                } else {
                    comparison = .matchesAd
                }
            }
            return AuditFinding(field: field, title: text.title, detail: text.detail, quote: quote, page: page(of: quote, in: document), comparison: comparison)
        }
        .sorted { $0.isNewInformation && !$1.isNewInformation }
    }

    static func supplementalFindings(in document: LoadedDocument, sourcePages: LoadedDocument, adText: String?,
                                     notice: CommitmentAudit.RenewalNotice?, adRenewal: Bool?, hasAd: Bool,
                                     alreadyHasRenewal: Bool) -> [AuditFinding] {
        var findings: [AuditFinding] = []
        if let notice, !alreadyHasRenewal {
            let comparison: AdComparison
            switch (hasAd, adRenewal) {
            case (false, _): comparison = .noAd
            case (true, nil): comparison = .notInAd
            case (true, true): comparison = .matchesAd
            case (true, false): comparison = .differs(adSaid: "No automatic renewal")
            }
            findings.append(AuditFinding(
                field: .autoRenews, title: "Renews automatically",
                detail: "The contract asks for notice \(notice.daysBeforeExpiry) days before expiry.",
                quote: notice.quote, page: notice.page, comparison: comparison
            ))
        }
        if let maintenance = ContractClauses.maintenance(in: document, sourcePages: sourcePages, adText: adText) {
            findings.append(maintenance)
        }
        return findings
    }

    static func page(of quote: String, in document: LoadedDocument) -> Int? {
        let target = Finance.normalise(quote)
        guard !target.isEmpty else { return nil }
        return document.pages.firstIndex { Finance.normalise($0).contains(target) }.map { $0 + 1 }
    }
}

/// Reads each part with whichever extractor the current mode allows.
struct ModeExtractor: OfferExtracting {
    let mode: ScanMode
    var useDebugAnswers = false

    func extract(text: String) async throws -> ExtractionResult {
        try await OfferReader().read(text: text, mode: mode, useDebugAnswers: useDebugAnswers)
    }
}
