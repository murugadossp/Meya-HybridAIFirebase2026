import Foundation

/// What to say in the user's language, plus the English version used if no voice exists for that language.
struct SpeechScript: Equatable {
    var text: String
    var english: String
}

/// Builds spoken sentences from amounts Swift has already calculated. The text never includes file names or personal details.
enum SpeechScriptBuilder {
    static func forReveal(totalPaise: Int, months: Int?, language: MeyaLanguage) -> SpeechScript {
        let amount = Money.format(totalPaise, trimmed: true)
        let english = months.map { "The total for \($0) months is \(amount)." } ?? "The total for this offer is \(amount)."
        let template = months == nil ? Templates.revealTotal[language]! : Templates.revealTotalMonths[language]!
        return SpeechScript(
            text: template.replacingOccurrences(of: "{amount}", with: amount).replacingOccurrences(of: "{months}", with: "\(months ?? 0)"),
            english: english
        )
    }

    static func forAskMeya(totalPaise: Int, count: Int, language: MeyaLanguage) -> SpeechScript {
        let amount = Money.format(totalPaise, trimmed: true)
        let english = count == 0
            ? "There are no saved expenses matching this question."
            : "Your recorded spending is \(amount), from \(count) confirmed \(count == 1 ? "expense" : "expenses")."
        let template = count == 0 ? Templates.askNone[language]! : Templates.askTotal[language]!
        return SpeechScript(
            text: template.replacingOccurrences(of: "{amount}", with: amount).replacingOccurrences(of: "{count}", with: "\(count)"),
            english: english
        )
    }

    static func forAuditResults(findingCount: Int, language: MeyaLanguage) -> SpeechScript {
        let english = findingCount == 0
            ? "The contract matches the offer. No differences were found."
            : "The contract has \(findingCount) \(findingCount == 1 ? "difference" : "differences") from the offer. Check each one before you sign."
        let template = findingCount == 0 ? Templates.auditNone[language]! : Templates.auditFindings[language]!
        return SpeechScript(
            text: template.replacingOccurrences(of: "{count}", with: "\(findingCount)"),
            english: english
        )
    }

    private enum Templates {
        static let revealTotal: [MeyaLanguage: String] = [
            .english: "The total for this offer is {amount}.",
            .tamil: "இந்தச் சலுகையின் மொத்தத் தொகை {amount}.",
            .telugu: "ఈ ఆఫర్ మొత్తం ఖర్చు {amount}.",
            .hindi: "इस ऑफ़र की कुल रकम {amount} है।",
            .kannada: "ಈ ಕೊಡುಗೆಯ ಒಟ್ಟು ಮೊತ್ತ {amount}.",
        ]
        static let revealTotalMonths: [MeyaLanguage: String] = [
            .english: "The total for {months} months is {amount}.",
            .tamil: "{months} மாதங்களுக்கான மொத்தத் தொகை {amount}.",
            .telugu: "{months} నెలల మొత్తం ఖర్చు {amount}.",
            .hindi: "{months} महीनों की कुल रकम {amount} है।",
            .kannada: "{months} ತಿಂಗಳ ಒಟ್ಟು ಮೊತ್ತ {amount}.",
        ]
        static let askTotal: [MeyaLanguage: String] = [
            .english: "Your recorded spending is {amount}, from {count} confirmed expenses.",
            .tamil: "பதிவுசெய்யப்பட்ட உங்கள் செலவு {amount}. {count} உறுதிசெய்யப்பட்ட செலவுகளிலிருந்து.",
            .telugu: "మీరు నమోదు చేసిన ఖర్చు {amount}. {count} నిర్ధారించిన ఖర్చుల నుండి.",
            .hindi: "आपका दर्ज किया गया खर्च {amount} है, {count} पुष्टि किए गए खर्चों से।",
            .kannada: "ನೀವು ದಾಖಲಿಸಿದ ಖರ್ಚು {amount}. {count} ದೃಢಪಡಿಸಿದ ಖರ್ಚುಗಳಿಂದ.",
        ]
        static let askNone: [MeyaLanguage: String] = [
            .english: "There are no saved expenses matching this question.",
            .tamil: "இந்தக் கேள்விக்குப் பொருந்தும் செலவுகள் எதுவும் சேமிக்கப்படவில்லை.",
            .telugu: "ఈ ప్రశ్నకు సరిపోయే ఖర్చులు ఏవీ సేవ్ కాలేదు.",
            .hindi: "इस सवाल से मेल खाने वाला कोई सहेजा गया खर्च नहीं है।",
            .kannada: "ಈ ಪ್ರಶ್ನೆಗೆ ಹೊಂದುವ ಉಳಿಸಿದ ಖರ್ಚುಗಳಿಲ್ಲ.",
        ]
        static let auditFindings: [MeyaLanguage: String] = [
            .english: "The contract has {count} differences from the offer. Check each one before you sign.",
            .tamil: "ஒப்பந்தத்தில் சலுகையிலிருந்து {count} வேறுபாடுகள் உள்ளன. கையெழுத்திடும் முன் ஒவ்வொன்றையும் சரிபார்க்கவும்.",
            .telugu: "ఒప్పందంలో ఆఫర్‌తో {count} తేడాలు ఉన్నాయి. సంతకం చేసే ముందు ప్రతిదాన్ని తనిఖీ చేయండి.",
            .hindi: "अनुबंध में ऑफ़र से {count} अंतर हैं। हस्ताक्षर करने से पहले हर एक को जाँचें।",
            .kannada: "ಒಪ್ಪಂದದಲ್ಲಿ ಕೊಡುಗೆಗಿಂತ {count} ವ್ಯತ್ಯಾಸಗಳಿವೆ. ಸಹಿ ಮಾಡುವ ಮೊದಲು ಪ್ರತಿಯೊಂದನ್ನು ಪರಿಶೀಲಿಸಿ.",
        ]
        static let auditNone: [MeyaLanguage: String] = [
            .english: "The contract matches the offer. No differences were found.",
            .tamil: "ஒப்பந்தம் சலுகையுடன் பொருந்துகிறது. எந்த வேறுபாடும் கண்டறியப்படவில்லை.",
            .telugu: "ఒప్పందం ఆఫర్‌తో సరిపోతుంది. ఎలాంటి తేడాలు కనుగొనబడలేదు.",
            .hindi: "अनुबंध ऑफ़र से मेल खाता है। कोई अंतर नहीं मिला।",
            .kannada: "ಒಪ್ಪಂದ ಕೊಡುಗೆಗೆ ಹೊಂದುತ್ತದೆ. ಯಾವುದೇ ವ್ಯತ್ಯಾಸ ಕಂಡುಬಂದಿಲ್ಲ.",
        ]
    }
}
