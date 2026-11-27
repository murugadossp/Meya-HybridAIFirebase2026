import Foundation

/// Picks the extractor for the chosen scan mode. Private mode never uses the cloud.
struct OfferReader {
    static var onDeviceStatus: OnDeviceStatus {
        if #available(iOS 26.0, *) { return AppleOnDeviceExtractor.status }
        return .unavailable(.osTooOld)
    }

    /// - Parameter approvedCloudText: What the user approved sending. Cloud is never used without it.
    func read(text: String, mode: ScanMode, useDebugAnswers: Bool = false, approvedCloudText: String? = nil) async throws -> ExtractionResult {
        // Sentences written to steer an AI are removed first. Everything below only ever sees the cleaned text.
        let filtered = PromptInjectionFilter.clean(approvedCloudText ?? text)
        if filtered.cleaned.isEmpty && !filtered.removed.isEmpty { throw ExtractionError.onlyInstructions }
        var result = try await readCleaned(text: filtered.cleaned, mode: mode, useDebugAnswers: useDebugAnswers, approved: approvedCloudText != nil)
        result.ignoredSentences = filtered.removed
        return result
    }

    private func readCleaned(text: String, mode: ScanMode, useDebugAnswers: Bool, approved: Bool) async throws -> ExtractionResult {
        #if DEBUG
        if useDebugAnswers { return try await DebugExtractor().extract(text: text) }
        #endif

        if approved {
            return try await CloudExtractor().extract(text: text)
        }
        if mode == .cloud { throw ExtractionError.cloudConsentNeeded(reason: nil) }

        if #available(iOS 26.0, *) {
            do {
                return try await AppleOnDeviceExtractor().extract(text: text)
            } catch let error as ExtractionError {
                // Smart: ask before using the cloud, whatever stopped the phone. Private: never.
                guard mode == .smart else { throw error }
                switch error {
                case .onDeviceUnavailable(let reason): throw ExtractionError.cloudConsentNeeded(reason: reason.message)
                case .tooLong: throw ExtractionError.cloudConsentNeeded(reason: "This offer is too long for the on-device model.")
                case .failed(let message): throw ExtractionError.cloudConsentNeeded(reason: message)
                default: throw error
                }
            }
        }
        if mode == .smart { throw ExtractionError.cloudConsentNeeded(reason: OnDeviceStatus.Reason.osTooOld.message) }
        throw ExtractionError.onDeviceUnavailable(.osTooOld)
    }
}
