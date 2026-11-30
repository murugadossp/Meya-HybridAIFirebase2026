import FirebaseAILogic
import Foundation

/// Streams a short approved sentence as raw 24 kHz PCM from Gemini text-to-speech.
enum GeminiSpeech {
    /// Tried in order. A model is skipped only if it fails before any audio arrives.
    static let models = ["gemini-3.8-flash-tts", "gemini-3.1-flash-tts-preview"]
    static let maxCharacters = 500

    static func stream(_ approvedText: String, voice: MeyaVoice, language: MeyaLanguage) -> AsyncThrowingStream<Data, Error> {
        AsyncThrowingStream { continuation in
            let task = Task {
                do {
                    guard CloudConfig.isConfigured else { throw SpeechError.unavailable }
                    let text = approvedText.trimmingCharacters(in: .whitespacesAndNewlines)
                    guard !text.isEmpty, text.count <= maxCharacters else { throw SpeechError.unavailable }
                    let firebase = FirebaseAI.firebaseAI(backend: .agentPlatform(), useLimitedUseAppCheckTokens: true)
                    let prompt = TextPart(text, speechMetadata: SpeechMetadata(style: "Calm, warm and clear. Read amounts at a measured pace."))
                    var lastError: Error = SpeechError.unavailable

                    for name in models {
                        var sentAudio = false
                        do {
                            let model = firebase.generativeModel(
                                modelName: name,
                                generationConfig: GenerationConfig(
                                    responseModalities: [.audio],
                                    speechConfig: SpeechConfig(voiceName: voice.rawValue, languageCode: language.bcp47)
                                ),
                                requestOptions: RequestOptions(timeout: 20)
                            )
                            for try await chunk in try model.generateContentStream(prompt) {
                                for part in chunk.inlineDataParts where part.mimeType.lowercased().hasPrefix("audio/") {
                                    sentAudio = true
                                    continuation.yield(part.data)
                                }
                            }
                            guard sentAudio else { throw SpeechError.unreadableAudio }
                            continuation.finish()
                            return
                        } catch {
                            if sentAudio {
                                // Audio already started, so switching models now would repeat words.
                                continuation.finish(throwing: error)
                                return
                            }
                            lastError = error
                        }
                    }
                    continuation.finish(throwing: lastError)
                } catch {
                    continuation.finish(throwing: error)
                }
            }
            continuation.onTermination = { _ in task.cancel() }
        }
    }

    enum SpeechError: Error {
        case unavailable
        case unreadableAudio
    }
}
