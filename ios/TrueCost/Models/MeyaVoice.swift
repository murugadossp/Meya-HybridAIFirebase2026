/// Gemini prebuilt voices. The raw value is the voice name Gemini expects.
enum MeyaVoice: String, CaseIterable, Identifiable {
    case aoede = "Aoede"
    case puck = "Puck"
    case kore = "Kore"
    case fenrir = "Fenrir"
    case charon = "Charon"

    var id: Self { self }
    var name: String { rawValue }
}
