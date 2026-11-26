import Foundation
import Testing
@testable import TrueCost

struct AuditTests {
    @Test func chunksBreakAtParagraphsAndKeepTheStartPage() {
        let pages = ["one two three\n\nfour five six", "seven eight nine"]
        let chunks = TextChunker.chunks(pages: pages, maxWords: 6)
        #expect(chunks.count == 2)
        #expect(chunks[0].text == "one two three\n\nfour five six")
        #expect(chunks[1].firstPage == 2)
    }

    @Test func aHugeParagraphIsSplitByWords() {
        let words = (1...25).map(String.init).joined(separator: " ")
        let chunks = TextChunker.chunks(pages: [words], maxWords: 10)
        #expect(chunks.count == 3)
        #expect(chunks.allSatisfy { OfferPrompt.wordCount($0.text) <= 10 })
    }

    @Test func noTextGivesNoChunks() {
        #expect(TextChunker.chunks(pages: ["  ", ""], maxWords: 10).isEmpty)
    }

    @Test func mergeKeepsTheFirstValueAndFlagsConflicts() {
        var merged = OfferTerms()
        var conflicts: [TermField] = []
        let first = OfferTerms(currency: .inr, advertisedPrice: 999, evidence: [TermEvidence(field: "advertised_price", quote: "₹999/month")])
        let second = OfferTerms(currency: .inr, advertisedPrice: 1_099, minimumCommitmentMonths: 12,
                                evidence: [TermEvidence(field: "minimum_commitment_months", quote: "minimum 12 months")])
        ContractAuditor.merge(first, into: &merged, conflicts: &conflicts)
        ContractAuditor.merge(second, into: &merged, conflicts: &conflicts)
        #expect(merged.advertisedPrice == 999)
        #expect(merged.minimumCommitmentMonths == 12)
        #expect(conflicts == [.advertisedPrice])
        #expect(merged.quote(for: .minimumCommitmentMonths) == "minimum 12 months")
    }

    @Test func sampleContractAgainstTheFitZoneAd() async throws {
        let auditor = ContractAuditor(extractor: DebugExtractor())
        let result = try await auditor.audit(SampleContract.document, against: ScanRecord.fitZoneSample.terms)
        #expect(result.chunkCount >= 1)
        #expect(result.conflicts.isEmpty)

        let renewal = try #require(result.findings.first { $0.field == .autoRenews })
        #expect(renewal.comparison == .notInAd)
        #expect(renewal.page == 3)

        let fee = try #require(result.findings.first { $0.field == .cancellationFee })
        #expect(fee.comparison == .matchesAd)
        #expect(fee.page == 3)

        let tax = try #require(result.findings.first { $0.field == .taxExcludedPercent })
        #expect(tax.page == 2)

        // The ad didn't say it renews automatically, so that is the one new thing.
        #expect(result.newCount == 1)
        #expect(result.findings.first?.field == .autoRenews)
    }

    @Test func aChangedValueIsReportedAsDiffering() async throws {
        var ad = ScanRecord.fitZoneSample.terms
        ad.cancellationFee = 500
        ad.evidence.removeAll { $0.field == "cancellation_fee" }
        ad.evidence.append(TermEvidence(field: "cancellation_fee", quote: "additional ₹2,000 fee"))
        let result = try await ContractAuditor(extractor: DebugExtractor()).audit(SampleContract.document, against: ad)
        let fee = try #require(result.findings.first { $0.field == .cancellationFee })
        guard case .differs = fee.comparison else {
            Issue.record("expected the fee to differ")
            return
        }
    }

    @Test func withoutAnAdEverythingIsJustFound() async throws {
        let result = try await ContractAuditor(extractor: DebugExtractor()).audit(SampleContract.document, against: nil)
        #expect(result.findings.allSatisfy { $0.comparison == .noAd })
        #expect(result.newCount == 0)
    }
}

struct AuditComparisonTests {
    @Test func anEmptyScanIsTreatedAsNoAd() async throws {
        let empty = OfferTerms()
        #expect(!empty.hasAnyValue)
        let result = try await ContractAuditor(extractor: DebugExtractor()).audit(SampleContract.document, against: empty)
        #expect(result.findings.allSatisfy { $0.comparison == .noAd })
        #expect(result.newCount == 0)
    }

    @Test func aRealScanStillComparesNormally() async throws {
        let result = try await ContractAuditor(extractor: DebugExtractor()).audit(SampleContract.document, against: ScanRecord.fitZoneSample.terms)
        #expect(result.newCount == 1)
    }
}
