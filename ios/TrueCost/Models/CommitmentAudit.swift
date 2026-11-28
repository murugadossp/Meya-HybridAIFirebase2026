import Foundation

struct CommitmentAudit: Codable {
    var documentName: String
    var source: InferenceSource
    var notice: RenewalNotice?
    var findings: [Evidence]

    struct RenewalNotice: Codable {
        var daysBeforeExpiry: Int
        var quote: String
        var page: Int
    }

    struct Evidence: Identifiable, Codable {
        var title: String
        var quote: String
        var page: Int
        var id: String { "\(page)-\(title)" }
    }
}
