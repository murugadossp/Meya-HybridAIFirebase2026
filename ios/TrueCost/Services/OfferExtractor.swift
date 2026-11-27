import Foundation

enum InferenceSource: String, Codable {
    case onDevice, cloud

    var badge: BadgeKind { self == .onDevice ? .onDevice : .cloud }
    var label: String { self == .onDevice ? "on-device" : "in the cloud" }
}

struct ExtractionResult {
    var terms: OfferTerms
    var source: InferenceSource
    var seconds: Double
    /// Sentences that were addressed to an AI and removed before reading. Shown to the user, never used.
    var ignoredSentences: [String] = []
}

enum ExtractionError: LocalizedError, Equatable {
    case emptyText
    case tooLong
    case onDeviceUnavailable(OnDeviceStatus.Reason)
    case refused
    case failed(String)
    /// Smart and Cloud scans need the user's approval before anything is sent. `reason` says why the phone couldn't do it alone.
    case cloudConsentNeeded(reason: String?)
    case cloudNotConfigured
    case onlyInstructions

    var errorDescription: String? {
        switch self {
        case .emptyText: "There is no text to read."
        case .tooLong: "This offer is too long for on-device AI. Use Deep audit for long contracts."
        case .onDeviceUnavailable(let reason): reason.message
        case .refused: "The on-device AI declined to read this text."
        case .failed(let message): message
        case .cloudConsentNeeded: "Cloud AI needs your approval first."
        case .cloudNotConfigured: "Cloud AI isn't set up in this build. Add this app's GoogleService-Info.plist."
        case .onlyInstructions: "This text only contains instructions addressed to an AI, so there was no offer to read."
        }
    }
}

enum OnDeviceStatus: Equatable {
    case available
    case unavailable(Reason)

    enum Reason: Hashable {
        case osTooOld, deviceNotEligible, appleIntelligenceOff, modelNotReady, unknown

        var message: String {
            switch self {
            case .osTooOld: "On-device AI needs iOS 26 or later."
            case .deviceNotEligible: "This device can't run Apple Intelligence."
            case .appleIntelligenceOff: "Apple Intelligence is turned off. Turn it on in Settings."
            case .modelNotReady: "The on-device model is still downloading. Try again in a few minutes."
            case .unknown: "On-device AI isn't available right now."
            }
        }
    }
}

protocol OfferExtracting {
    func extract(text: String) async throws -> ExtractionResult
}

enum OfferPrompt {
    /// Same instructions as the web app (`shared/extraction-prompt.txt`).
    static var instructions: String {
        guard let url = Bundle.main.url(forResource: "extraction-prompt", withExtension: "txt"),
              let text = try? String(contentsOf: url, encoding: .utf8) else { return "" }
        return text
    }

    static func request(for offer: String) -> String {
        "Offer:\n\"\"\"\(offer)\"\"\""
    }

    /// The on-device context is 4,096 tokens, and the instructions use about a quarter of it.
    /// Count words, not tokens: a token counter isn't reliable for hybrid inference.
    static let maxOnDeviceWords = 1_500

    /// Contracts are read in parts of this size, which leaves room for the instructions and the answer.
    static let maxChunkWords = 1_100

    static func wordCount(_ text: String) -> Int {
        text.split(whereSeparator: { $0.isWhitespace }).count
    }
}
