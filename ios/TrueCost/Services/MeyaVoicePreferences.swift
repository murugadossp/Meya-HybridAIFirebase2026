import Foundation

/// Voice choices and the one-time standing consent for cloud voice. Views read the same keys with @AppStorage.
enum MeyaVoicePreferences {
    static let allowCloudVoiceKey = "meya.voice.allowCloud"
    static let voiceKey = "meya.voice.gemini"
    static let languageKey = "meya.voice.language"
    static let consentSeenKey = "meya.voice.cloudConsentSeen"

    /// On by default, but only used when cloud AI is allowed too.
    static var allowCloudVoice: Bool {
        get { UserDefaults.standard.object(forKey: allowCloudVoiceKey) as? Bool ?? true }
        set { UserDefaults.standard.set(newValue, forKey: allowCloudVoiceKey) }
    }

    static var voice: MeyaVoice {
        get { UserDefaults.standard.string(forKey: voiceKey).flatMap(MeyaVoice.init(rawValue:)) ?? .aoede }
        set { UserDefaults.standard.set(newValue.rawValue, forKey: voiceKey) }
    }

    static var language: MeyaLanguage {
        get { UserDefaults.standard.string(forKey: languageKey).flatMap(MeyaLanguage.init(rawValue:)) ?? .english }
        set { UserDefaults.standard.set(newValue.rawValue, forKey: languageKey) }
    }

    /// The user has agreed once that spoken summaries may use Gemini.
    static var cloudConsentSeen: Bool {
        get { UserDefaults.standard.bool(forKey: consentSeenKey) }
        set { UserDefaults.standard.set(newValue, forKey: consentSeenKey) }
    }

    /// Live Talk streams microphone audio, so it has its own disclosure before the first session.
    static var liveConsentSeen: Bool {
        get { UserDefaults.standard.bool(forKey: liveConsentSeenKey) }
        set { UserDefaults.standard.set(newValue, forKey: liveConsentSeenKey) }
    }

    /// One approval covers Live Talk too: approving a summary, or the Live disclosure, is enough.
    static var liveConsentGiven: Bool { liveConsentSeen || cloudConsentSeen }

    private static let liveConsentSeenKey = "meya.voice.liveConsentSeen"
}
