import Foundation

/// The two lines shown during Live talk: what was just said, not the whole conversation.
struct LiveTranscript {
    private(set) var user = ""
    private(set) var meya = ""
    private var userTurnOver = false
    private var meyaTurnOver = false

    mutating func heard(_ text: String) {
        if userTurnOver {
            user = ""
            meya = ""
            userTurnOver = false
            meyaTurnOver = false
        }
        user = Self.recent(user.isEmpty ? text : user + " " + text)
    }

    mutating func said(_ text: String) {
        if meyaTurnOver {
            meya = ""
            meyaTurnOver = false
        }
        meya = Self.recent(meya + text)
    }

    /// The lines stay on screen until the next turn starts.
    mutating func endTurn() {
        userTurnOver = true
        meyaTurnOver = true
    }

    private static func recent(_ text: String) -> String { String(text.suffix(300)) }
}
