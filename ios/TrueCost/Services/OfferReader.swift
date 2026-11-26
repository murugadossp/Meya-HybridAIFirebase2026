import Foundation

/// Picks the extractor for the chosen scan mode. Private mode never uses the cloud.
struct OfferReader {
    static var onDeviceStatus: OnDeviceStatus {
        if #available(iOS 26.0, *) { return AppleOnDeviceExtractor.status }
        return .unavailable(.osTooOld)
    }

    func read(text: String, mode: ScanMode, useDebugAnswers: Bool = false) async throws -> ExtractionResult {
        #if DEBUG
        if useDebugAnswers { return try await DebugExtractor().extract(text: text) }
        #endif
        if #available(iOS 26.0, *) {
            do {
                return try await AppleOnDeviceExtractor().extract(text: text)
            } catch ExtractionError.onDeviceUnavailable(let reason) where mode != .private {
                // Smart and Cloud would continue in the cloud. That path isn't connected in this build yet.
                throw ExtractionError.failed("\(reason.message) Cloud scanning isn't set up in this build yet.")
            }
        }
        throw ExtractionError.onDeviceUnavailable(.osTooOld)
    }
}
