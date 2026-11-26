import Foundation

/// Picks the extractor for the chosen scan mode. Private mode never uses the cloud.
struct OfferReader {
    static var onDeviceStatus: OnDeviceStatus {
        if #available(iOS 26.0, *) { return AppleOnDeviceExtractor.status }
        return .unavailable(.osTooOld)
    }

    /// - Parameter approvedCloudText: What the user approved sending. Cloud is never used without it.
    func read(text: String, mode: ScanMode, useDebugAnswers: Bool = false, approvedCloudText: String? = nil) async throws -> ExtractionResult {
        #if DEBUG
        if useDebugAnswers { return try await DebugExtractor().extract(text: text) }
        #endif

        if let approved = approvedCloudText {
            return try await CloudExtractor().extract(text: approved)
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
