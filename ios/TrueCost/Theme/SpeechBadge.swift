import SwiftUI

/// Shows which voice is speaking: "☁ Gemini TTS · Aoede · தமிழ்" or "● On-device voice".
struct SpeechBadge: View {
    var text: String

    var body: some View {
        Text(text)
            .font(.footnote.weight(.semibold))
            .foregroundStyle(.tcLime)
            .padding(.horizontal, 10)
            .padding(.vertical, 5)
            .background(MeyaDesign.raised, in: .capsule)
            .accessibilityLabel(text.replacingOccurrences(of: "☁ ", with: "").replacingOccurrences(of: "● ", with: ""))
    }
}
