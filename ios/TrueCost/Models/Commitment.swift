import Foundation

/// Roadmap sample data for "My commitments".
struct Commitment: Identifiable, Hashable {
    let id: String
    let name: String
    let symbol: String
    let category: String
    let listNote: String
    let amountPaise: Int
    let dueLabel: String
    var urgent = false

    // Detail screen
    let billingNote: String
    let nextPaymentNote: String
    let cancelByTitle: String
    let cancelByBody: String
    let paidNote: String
    let reminderTitle: String
    var hasOriginalTerms = false

    static let samples: [Commitment] = [
        Commitment(
            id: "streamplus", name: "StreamPlus", symbol: "play.rectangle.fill", category: "Streaming",
            listNote: "Cancel by 2 Dec to avoid renewal", amountPaise: 149_900, dueLabel: "7 days", urgent: true,
            billingNote: "Monthly plan · billed on the 2nd",
            nextPaymentNote: "2 Dec 2026 · renews automatically",
            cancelByTitle: "Cancel by 2 Dec 2026",
            cancelByBody: "Otherwise it renews for another month.",
            paidNote: "₹1 (trial month)",
            reminderTitle: "Remind me before 2 Dec"
        ),
        Commitment(
            id: "fitzone", name: "FitZone Gym", symbol: "dumbbell.fill", category: "Fitness",
            listNote: "5 Dec · payment 2 of 12", amountPaise: 117_882, dueLabel: "10 days",
            billingNote: "12-month membership · billed on the 5th",
            nextPaymentNote: "5 Dec 2026 · ₹999 + 18% GST",
            cancelByTitle: "Cancel by 5 Oct 2027",
            cancelByBody: "Otherwise it renews for 12 more months (terms, page 3). Cancelling earlier costs ₹2,000.",
            paidNote: "₹1,178.82 of ₹14,145.84",
            reminderTitle: "Remind me before 5 Oct",
            hasOriginalTerms: true
        ),
        Commitment(
            id: "emi", name: "Phone EMI", symbol: "iphone", category: "EMI",
            listNote: "8 Dec · 2 of 6 paid", amountPaise: 249_900, dueLabel: "13 days",
            billingNote: "6-month EMI · billed on the 8th",
            nextPaymentNote: "8 Dec 2026 · payment 3 of 6",
            cancelByTitle: "Ends after 6 payments",
            cancelByBody: "Paying off early may add a foreclosure charge.",
            paidNote: "₹4,998 of ₹14,994",
            reminderTitle: "Remind me before 8 Dec"
        ),
        Commitment(
            id: "musicbox", name: "MusicBox", symbol: "music.note", category: "Streaming",
            listNote: "17 Dec · monthly", amountPaise: 11_900, dueLabel: "21 days",
            billingNote: "Monthly plan · billed on the 17th",
            nextPaymentNote: "17 Dec 2026 · renews automatically",
            cancelByTitle: "Cancel by 17 Dec 2026",
            cancelByBody: "Otherwise it renews for another month.",
            paidNote: "₹119",
            reminderTitle: "Remind me before 17 Dec"
        ),
    ]
}
