import AVFoundation
import Foundation
import Testing
@testable import TrueCost

struct ReadAloudTests {
    @Test func narrationUsesOnlyTheCalculatedAnswer() {
        let expense = Expense(amountPaise: 37_550, category: .groceries, date: Date(), note: "Private receipt note")
        let answer = SpendingQuestion.Answer(detail: "Groceries · This week", entries: [expense])

        #expect(answer.spokenSummary == "Groceries, This week. Your recorded spending was 375 rupees and 50 paise, from 1 confirmed expense.")
        #expect(!answer.spokenSummary.contains(expense.note))
        #expect(SpendingQuestion.Answer(detail: "This week", entries: []).spokenSummary
                == "This week. There are no saved expenses matching this question.")
    }

    @MainActor
    @Test func streamedPCMConvertsSamplesInOrder() throws {
        // Two 16-bit samples: 0 and the most negative value.
        let format = PCM16.playbackFormat()
        let bytes = Data([0x00, 0x00, 0x00, 0x80])
        let buffer = try #require(PCM16.buffer(from: bytes, format: format))
        #expect(buffer.format.channelCount == 1)
        #expect(buffer.format.sampleRate == 24_000)
        #expect(buffer.frameLength == 2)
        let samples = try #require(buffer.floatChannelData?[0])
        #expect(samples[0] == 0)
        #expect(samples[1] == -1)
    }

    @Test func oddTrailingByteIsNotPlayedYet() throws {
        let buffer = try #require(PCM16.buffer(from: Data([0x10, 0x00, 0x20]), format: PCM16.playbackFormat()))
        #expect(buffer.frameLength == 1)
    }

    @Test func localizedScriptsUseCalculatedAmountsOnly() {
        let tamil = SpeechScriptBuilder.forReveal(totalPaise: 1_414_584, months: 12, language: .tamil)
        #expect(tamil.text.contains("₹14,145.84"))
        #expect(tamil.text.contains("12"))
        #expect(tamil.english == "The total for 12 months is ₹14,145.84.")

        let none = SpeechScriptBuilder.forAskMeya(totalPaise: 0, count: 0, language: .hindi)
        #expect(none.english == "There are no saved expenses matching this question.")
        #expect(!none.text.isEmpty)
    }

    @Test func everyLanguageHasAScriptAndAVoiceCode() {
        for language in MeyaLanguage.allCases {
            #expect(!SpeechScriptBuilder.forAuditResults(findingCount: 2, language: language).text.isEmpty)
            #expect(language.bcp47.count == 5)
        }
        #expect(MeyaLanguage.telugu.bcp47 == "te-IN")
    }
}
