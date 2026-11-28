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
    @Test func geminiWAVDecodesToItsActualFrames() throws {
        let wave = Data([
            0x52, 0x49, 0x46, 0x46, 38, 0, 0, 0, // RIFF and file size minus eight
            0x57, 0x41, 0x56, 0x45, // WAVE
            0x66, 0x6d, 0x74, 0x20, 16, 0, 0, 0, // PCM format chunk
            1, 0, 1, 0, 0xc0, 0x5d, 0, 0, // PCM, mono, 24 kHz
            0x80, 0xbb, 0, 0, 2, 0, 16, 0, // byte rate, block alignment, depth
            0x64, 0x61, 0x74, 0x61, 2, 0, 0, 0, 0, 0, // one silent frame
        ])
        let buffer = try ReadAloudPlayback.speechBuffer(from: wave)
        #expect(buffer.format.channelCount == 1)
        #expect(buffer.format.sampleRate == 24_000)
        #expect(buffer.frameLength == 1)
        #expect(throws: GeminiSpeech.SpeechError.self) {
            try ReadAloudPlayback.speechBuffer(from: Data("garbage".utf8))
        }
    }
}
