import AVFoundation
import Testing
@testable import TrueCost

struct VoiceCatalogTests {
    @Test func onlyIndianEnglishVoicesAreListed() {
        #expect(SpeechVoiceCatalog.availableVoices().allSatisfy { $0.language == "en-IN" })
    }

    /// A voice picked before this rule, such as an Australian one, is ignored.
    @Test func aSavedVoiceFromAnotherCountryIsNotUsed() throws {
        let foreign = try #require(AVSpeechSynthesisVoice.speechVoices().first { $0.language == "en-US" || $0.language == "en-AU" })
        #expect(SpeechVoiceCatalog.selectedVoice(identifier: foreign.identifier) == nil)
        #expect(SpeechVoiceCatalog.playbackVoice(identifier: foreign.identifier)?.language == "en-IN")
    }
}
