/// Languages Meya can speak. Each one has a BCP 47 code for Gemini and the on-device voices.
enum MeyaLanguage: String, CaseIterable, Identifiable {
    case english, tamil, telugu, hindi, kannada

    var id: Self { self }

    var bcp47: String {
        switch self {
        case .english: "en-IN"
        case .tamil: "ta-IN"
        case .telugu: "te-IN"
        case .hindi: "hi-IN"
        case .kannada: "kn-IN"
        }
    }

    /// The language's own name, shown in pickers.
    var nativeName: String {
        switch self {
        case .english: "English"
        case .tamil: "தமிழ்"
        case .telugu: "తెలుగు"
        case .hindi: "हिन्दी"
        case .kannada: "ಕನ್ನಡ"
        }
    }
}
