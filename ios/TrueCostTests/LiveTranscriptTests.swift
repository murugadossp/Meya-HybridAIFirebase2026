import Testing
@testable import TrueCost

struct LiveTranscriptTests {
    @Test func piecesOfOneTurnAreJoined() {
        var transcript = LiveTranscript()
        transcript.heard("How much")
        transcript.heard("did I spend")
        transcript.said("You spent ")
        transcript.said("₹300.")
        #expect(transcript.user == "How much did I spend")
        #expect(transcript.meya == "You spent ₹300.")
    }

    @Test func aNewUserTurnClearsBothLines() {
        var transcript = LiveTranscript()
        transcript.heard("Hello")
        transcript.said("Hi there.")
        transcript.endTurn()
        #expect(transcript.meya == "Hi there.")
        transcript.heard("Next question")
        #expect(transcript.user == "Next question")
        #expect(transcript.meya.isEmpty)
    }

    @Test func aReplyWithoutNewSpeechKeepsTheQuestion() {
        var transcript = LiveTranscript()
        transcript.heard("Add my gym")
        transcript.said("Checking.")
        transcript.endTurn()
        transcript.said("It costs ₹1,800.")
        #expect(transcript.user == "Add my gym")
        #expect(transcript.meya == "It costs ₹1,800.")
    }
}
