import Foundation

struct AuditFinding: Identifiable {
    let id = UUID()
    let title: String
    let page: Int
    var before: String = ""
    var quote: String?
    var after: String = ""

    static let samples: [AuditFinding] = [
        AuditFinding(title: "Auto-renews for 12 months", page: 3, before: "Membership ", quote: "renews automatically for a further 12 months unless cancelled 30 days before expiry.", after: ""),
        AuditFinding(title: "₹1,500 yearly maintenance fee", page: 2, before: "An ", quote: "annual facility maintenance fee of ₹1,500", after: " is payable at joining."),
        AuditFinding(title: "Freeze limited to 30 days", page: 4),
    ]
}
