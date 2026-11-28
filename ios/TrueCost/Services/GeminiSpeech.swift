import FirebaseAILogic
import Foundation

enum GeminiSpeech {
    private static let modelName = "gemini-3.8-flash-lite-tts"

    static func generate(approvedText: String) async throws -> Data {
        guard CloudConfig.isConfigured else { throw SpeechError.unavailable }
        let text = approvedText.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !text.isEmpty, text.count <= 500 else { throw SpeechError.unavailable }

        let firebase = FirebaseAI.firebaseAI(backend: .agentPlatform(), useLimitedUseAppCheckTokens: true)
        let model = firebase.generativeModel(
            modelName: modelName,
            generationConfig: GenerationConfig(responseModalities: [.audio], speechConfig: SpeechConfig(voiceName: "Kore")),
            requestOptions: RequestOptions(timeout: 15)
        )
        let prompt = TextPart(text, speechMetadata: SpeechMetadata(style: "Calm, warm and clear. Read amounts at a measured pace."))
        let response = try await model.generateContent(prompt)
        guard let part = response.inlineDataParts.first(where: { $0.mimeType.lowercased() == "audio/wav" }) else {
            throw SpeechError.unreadableAudio
        }
        return part.data
    }

    enum SpeechError: Error {
        case unavailable
        case unreadableAudio
    }
}
