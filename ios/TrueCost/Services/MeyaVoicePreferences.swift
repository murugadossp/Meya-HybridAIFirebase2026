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

    /// The user has agreed once that spoken summaries and Live Talk may use Gemini.
    static var cloudConsentSeen: Bool {
        get { UserDefaults.standard.bool(forKey: consentSeenKey) }
        set { UserDefaults.standard.set(newValue, forKey: consentSeenKey) }
    }
}
