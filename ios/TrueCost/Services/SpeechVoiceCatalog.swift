import AVFoundation

enum SpeechVoiceCatalog {
    static let preferenceKey = "meya.narrationVoice"

    static func availableVoices() -> [AVSpeechSynthesisVoice] {
        AVSpeechSynthesisVoice.speechVoices()
            .filter {
                $0.language.hasPrefix("en-")
                    && $0.voiceTraits.intersection([.isNoveltyVoice, .isPersonalVoice]).isEmpty
            }
            .sorted {
                let names = $0.name.localizedStandardCompare($1.name)
                return names == .orderedSame ? $0.quality.rawValue > $1.quality.rawValue : names == .orderedAscending
            }
    }

    static func selectedVoice(identifier: String) -> AVSpeechSynthesisVoice? {
        guard !identifier.isEmpty else { return nil }
        return AVSpeechSynthesisVoice(identifier: identifier)
    }

    /// The on-device voice for a language, or nil if its voice pack isn't downloaded.
    /// English keeps the voice the user picked in Settings.
    static func languageVoice(for language: MeyaLanguage, identifier: String) -> AVSpeechSynthesisVoice? {
        if language == .english, let selected = selectedVoice(identifier: identifier) { return selected }
        return AVSpeechSynthesisVoice.speechVoices()
            .filter { $0.language == language.bcp47 && $0.voiceTraits.intersection([.isNoveltyVoice, .isPersonalVoice]).isEmpty }
            .max { $0.quality.rawValue < $1.quality.rawValue }
    }

    static func playbackVoice(identifier: String) -> AVSpeechSynthesisVoice? {
        if let selected = selectedVoice(identifier: identifier) { return selected }

        let voices = availableVoices()
        let preferredLanguages = Locale.preferredLanguages.filter { $0.hasPrefix("en-") }
        for language in preferredLanguages + ["en-IN", "en-US"] {
            if let best = voices.filter({ $0.language == language }).max(by: { $0.quality.rawValue < $1.quality.rawValue }) {
                return best
            }
        }
        return AVSpeechSynthesisVoice(language: "en-US")
    }

    static func qualityName(_ voice: AVSpeechSynthesisVoice) -> String {
        switch voice.quality {
        case .premium: "Premium"
        case .enhanced: "Enhanced"
        default: "Standard"
        }
    }
}
