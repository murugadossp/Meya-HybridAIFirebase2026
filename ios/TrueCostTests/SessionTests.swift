import Foundation
import Testing
@testable import TrueCost

struct SessionTests {
    private func session(_ record: ScanRecord = .fitZoneSample) -> ScanSession {
        let session = ScanSession()
        session.load(record)
        return session
    }

    @Test func fitZoneSampleMatchesSharedFixture() throws {
        let record = ScanRecord.fitZoneSample
        #expect(record.cost.total == 1_414_584)
        #expect(record.cost.conditionalFee == 200_000)
    }

    @Test func sampleAsksOnlyAboutAutoRenewal() {
        #expect(session().questions == [.autoRenew])
    }

    @Test func hiddenCostsAreTaxAndFee() {
        let kinds = session().hiddenCosts.map(\.kind)
        #expect(kinds == [.tax, .cancellationFee])
    }

    @Test func highlightsPointAtQuotesInTheText() {
        let s = session()
        #expect(!s.highlights.isEmpty)
        for highlight in s.highlights {
            #expect(s.text.localizedCaseInsensitiveContains(highlight.quote))
        }
    }

    @Test func earlyCancelMatchesTheMockup() {
        // 6 × ₹999 + 18% GST + ₹2,000 fee
        #expect(session().earlyCancelTotal == 907_292)
    }

    @Test func emptyTermsAskEverything() {
        let s = ScanSession()
        #expect(s.questions == [.currency, .price, .billing, .commitment, .tax, .autoRenew])
        #expect(s.cost.total == nil)
    }

    @Test func userEntriesAreMarkedAsTheirs() {
        let s = session()
        #expect(s.status(for: .advertisedPrice) == .sourceMatched)
        s.terms.advertisedPrice = 1_099
        #expect(s.status(for: .advertisedPrice) == .enteredByYou)
        #expect(s.isEdited)
    }

    @Test func evidenceRowsListHiddenTermsFirst() {
        let titles = session().evidenceRows.map(\.title)
        #expect(titles.first == "18% tax not included")
        #expect(titles.contains("₹2,000 cancellation fee"))
        #expect(titles.contains("12-month lock-in"))
    }

    @Test func bundledPromptMatchesTheSharedPrompt() throws {
        let tests = URL(fileURLWithPath: #filePath)
        let repo = tests.deletingLastPathComponent().deletingLastPathComponent().deletingLastPathComponent()
        let shared = try String(contentsOf: repo.appending(path: "shared/extraction-prompt.txt"), encoding: .utf8)
        let bundled = try String(contentsOf: repo.appending(path: "ios/TrueCost/Resources/extraction-prompt.txt"), encoding: .utf8)
        #expect(shared == bundled)
    }

    @Test func fixtureTotalsAgree() throws {
        let tests = URL(fileURLWithPath: #filePath)
        let repo = tests.deletingLastPathComponent().deletingLastPathComponent().deletingLastPathComponent()
        let data = try Data(contentsOf: repo.appending(path: "shared/fixtures/gym-offer.json"))
        struct Fixture: Decodable {
            let text: String
            let expected: OfferTerms
            let expected_total_paise: Int
        }
        let fixture = try JSONDecoder().decode(Fixture.self, from: data)
        #expect(Finance.commitmentCost(fixture.expected).total == fixture.expected_total_paise)
    }
}

struct QuoteTests {
    @Test func quotesAreTrimmedForDisplay() {
        let terms = OfferTerms(taxExcludedPercent: 18, evidence: [TermEvidence(field: "tax_excluded_percent", quote: "  Prices exclusive of 18% GST \n")])
        #expect(terms.quote(for: .taxExcludedPercent) == "Prices exclusive of 18% GST")
    }
}
