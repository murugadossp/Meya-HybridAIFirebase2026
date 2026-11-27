import Foundation
import FirebaseCore
import FirebaseAILogic

#if compiler(>=6.4) && canImport(FoundationModels) && canImport(GeminiLanguageModel)
import FoundationModels
import GeminiLanguageModel
#endif

/// Reads an offer with Gemini through Firebase AI Logic, on the same project as the web app.
/// Only text the user has approved on the consent screen ever reaches this.
struct CloudExtractor: OfferExtracting {
    var models = CloudConfig.cloudModels
    var attemptsPerModel = 2

    func extract(text: String) async throws -> ExtractionResult {
        let offer = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !offer.isEmpty else { throw ExtractionError.emptyText }
        guard CloudConfig.isConfigured, FirebaseApp.app() != nil else { throw ExtractionError.cloudNotConfigured }

        let started = ContinuousClock.now
        // Limited-use App Check tokens are required by Gemini's newer models (otherwise: HTTP 403 "must enforce App Check").
        // The backend matches the web app: Agent Platform, billed through the Blaze plan.
        let ai = FirebaseAI.firebaseAI(backend: .agentPlatform(), useLimitedUseAppCheckTokens: true)

        var failures: [String: String] = [:]
        for name in models {
            for attempt in 1...attemptsPerModel {
                try Task.checkCancellation()
                do {
                    let terms = try await Self.read(offer, using: ai, modelName: name)
                    let elapsed = started.duration(to: .now)
                    let seconds = Double(elapsed.components.seconds) + Double(elapsed.components.attoseconds) / 1e18
                    return ExtractionResult(terms: terms, source: .cloud, seconds: seconds)
                } catch is CancellationError {
                    throw CancellationError()
                } catch {
                    let message = String(describing: error)
                    failures[name] = message
                    switch CloudRetry.classify(error) {
                    case .skipModel:
                        break
                    case .retry:
                        if attempt < attemptsPerModel { try await Task.sleep(for: .seconds(1.5 * Double(attempt))) }
                        continue
                    case .stop:
                        throw Self.describe(error)
                    }
                    break
                }
            }
        }
        let detail = models.map { "\($0): \(failures[$0] ?? "no response")" }.joined(separator: "\n")
        throw ExtractionError.failed("Cloud AI failed for every model. \(detail.prefix(300))")
    }

    private static func read(_ offer: String, using ai: FirebaseAI, modelName: String) async throws -> OfferTerms {
        #if compiler(>=6.4) && canImport(FoundationModels) && canImport(GeminiLanguageModel)
        if #available(iOS 27.0, *) {
            let model = ai.geminiLanguageModel(name: modelName)
            let session = LanguageModelSession(model: model, instructions: OfferPrompt.instructions)
            let terms = try await FoundationModelsOfferSession.read(offer, using: session)
            #if DEBUG
            print("[TrueCost] Cloud inference via GeminiLanguageModel and LanguageModelSession (\(modelName)).")
            #endif
            return terms
        }
        #endif

        let model = ai.generativeModel(
            modelName: modelName,
            generationConfig: GenerationConfig(responseMIMEType: "application/json", responseSchema: CloudSchema.offerTerms)
        )
        let prompt = OfferPrompt.instructions + "\n\n" + OfferPrompt.request(for: offer)
        let response = try await model.generateContent(prompt)
        guard let raw = response.text else { throw ExtractionError.failed("The cloud model returned no text.") }
        return try decode(raw, sourceText: offer)
    }

    static func decode(_ raw: String, sourceText: String) throws -> OfferTerms {
        var json = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        if json.hasPrefix("```") {
            json = json.replacingOccurrences(of: "^```(?:json)?\\s*|\\s*```$", with: "", options: .regularExpression)
        }
        guard let data = json.data(using: .utf8), let terms = try? JSONDecoder().decode(OfferTerms.self, from: data) else {
            throw ExtractionError.failed("The cloud model's answer wasn't in the expected format.")
        }
        return TermsSanitizer.sanitize(terms, sourceText: sourceText)
    }

    private static func describe(_ error: Error) -> ExtractionError {
        let message = String(describing: error)
        if CloudRetry.isAppCheckFailure(message) {
            return .failed("Cloud AI refused this app. App Check isn't set up for this build yet.")
        }
        if CloudRetry.isQuota(error) {
            return .failed("Cloud AI is out of quota or billing isn't enabled for the project.")
        }
        return .failed("Cloud AI failed: \(message.prefix(240))")
    }
}

/// Same rules as the web app: retry only when the server is busy, skip a model the project doesn't have,
/// and stop at once on anything else (billing and quota errors included).
enum CloudRetry {
    enum Action { case retry, skipModel, stop }

    static func classify(_ error: any Error) -> Action {
        #if compiler(>=6.4) && canImport(FoundationModels) && canImport(GeminiLanguageModel)
        if #available(iOS 27.0, *), let error = error as? GeminiLanguageModel.Error {
            switch error {
            case .serviceUnavailable: return .retry
            case .modelNotFound: return .skipModel
            default: break
            }
        }
        #endif
        return classify(String(describing: error))
    }

    static func classify(_ message: String) -> Action {
        if matches("(?:\\[|status code:? ?|code:? ?|http )(500|503)\\b|unavailable|overloaded|high demand", message) { return .retry }
        if matches("(?:\\[|status code:? ?|code:? ?|http )404\\b|not found|NOT_FOUND", message) { return .skipModel }
        return .stop
    }

    static func isAppCheckFailure(_ message: String) -> Bool {
        matches("app ?check|unauthenticated|401|invalid.*token", message)
    }

    static func isQuota(_ message: String) -> Bool {
        matches("429|quota|resource.?exhausted|billing", message)
    }

    static func isQuota(_ error: any Error) -> Bool {
        #if compiler(>=6.4) && canImport(FoundationModels) && canImport(GeminiLanguageModel)
        if #available(iOS 27.0, *), let error = error as? LanguageModelError, case .rateLimited = error {
            return true
        }
        #endif
        return isQuota(String(describing: error))
    }

    private static func matches(_ pattern: String, _ text: String) -> Bool {
        text.range(of: pattern, options: [.regularExpression, .caseInsensitive]) != nil
    }
}

/// The offer schema from `shared/offer.schema.json` in the SDK's own schema type.
enum CloudSchema {
    static var offerTerms: Schema {
        Schema.object(
            properties: [
                "currency": .enumeration(values: ["INR", "USD", "AUD", "OTHER"], description: "Currency shown in the offer. Null if none.", nullable: true),
                "advertised_price": .double(nullable: true),
                "billing_period": .enumeration(values: ["monthly", "yearly", "one_time"], description: "From the price wording. Null for other periods.", nullable: true),
                "minimum_commitment_months": .integer(nullable: true),
                "intro_price": .double(description: "Only if the offer states a discounted price for a first period.", nullable: true),
                "intro_months": .integer(nullable: true),
                "tax_excluded_percent": .double(description: "The tax rate only if the offer says tax is extra. 0 if prices include all taxes. Null if not mentioned.", nullable: true),
                "cancellation_fee": .double(description: "0 only if the offer says there is no fee. Null if it says nothing.", nullable: true),
                "auto_renews": .boolean(description: "True only if the offer says it renews automatically.", nullable: true),
                "evidence": .array(
                    items: .object(properties: ["field": .string(), "quote": .string()]),
                    description: "One item per non-null field, quoting the words exactly as they appear in the offer."
                ),
            ]
        )
    }
}
