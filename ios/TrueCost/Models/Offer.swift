import Foundation

enum TermKind: Hashable {
    case lockIn, gst, cancellationFee, autoRenew
}

struct OfferSegment {
    let text: String
    var term: TermKind?
}

struct EvidenceItem: Identifiable {
    let kind: TermKind
    let title: String
    let detail: String
    var emphasised = false

    var id: TermKind { kind }
}

struct Offer {
    let merchant: String
    let headline: String
    let monthlyPaise: Int
    let months: Int
    let gstPercent: Int
    let cancellationFeePaise: Int
    let segments: [OfferSegment]

    var baseTotalPaise: Int { monthlyPaise * months }
    var gstPaise: Int { baseTotalPaise * gstPercent / 100 }
    var totalPaise: Int { baseTotalPaise + gstPaise }

    /// Illustrative: payments made so far plus GST on them, plus the fee.
    func earlyCancelTotalPaise(afterMonths paidMonths: Int) -> Int {
        paidMonths * monthlyPaise * (100 + gstPercent) / 100 + cancellationFeePaise
    }

    var evidence: [EvidenceItem] {
        [
            EvidenceItem(
                kind: .gst,
                title: "\(gstPercent)% GST not included",
                detail: "Adds \(Money.format(gstPaise)) over \(months) months.",
                emphasised: true
            ),
            EvidenceItem(
                kind: .cancellationFee,
                title: "\(Money.format(cancellationFeePaise, trimmed: true)) cancellation fee",
                detail: "Only if you cancel before \(months) months."
            ),
            EvidenceItem(
                kind: .lockIn,
                title: "\(months)-month lock-in",
                detail: "You're committing to \(months) payments."
            ),
        ]
    }
}

extension Offer {
    static let fitZone = Offer(
        merchant: "FitZone Gym",
        headline: "₹999/month",
        monthlyPaise: 99_900,
        months: 12,
        gstPercent: 18,
        cancellationFeePaise: 200_000,
        segments: [
            OfferSegment(text: "Start your fitness journey today. "),
            OfferSegment(text: "Membership requires a minimum commitment of 12 months.", term: .lockIn),
            OfferSegment(text: " "),
            OfferSegment(text: "Prices are exclusive of 18% GST.", term: .gst),
            OfferSegment(text: " "),
            OfferSegment(text: "Cancellation before the end of the commitment attracts an additional ₹2,000 fee.", term: .cancellationFee),
            OfferSegment(text: " "),
            OfferSegment(text: "Plan may be renewed on expiry.", term: .autoRenew),
        ]
    )
}
