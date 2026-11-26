import Foundation

struct RecentScan: Identifiable {
    let id: String
    let name: String
    let symbol: String
    let advertised: String
    let totalPaise: Int
    let hiddenCount: Int
    let category: String
    /// Only the FitZone sample has a full reveal today.
    var opensReveal = false

    static let samples: [RecentScan] = [
        RecentScan(id: "fitzone", name: "FitZone Gym", symbol: "dumbbell.fill", advertised: "Advertised ₹999/month", totalPaise: 1_414_584, hiddenCount: 2, category: "Gym", opensReveal: true),
        RecentScan(id: "streamplus", name: "StreamPlus trial", symbol: "play.rectangle.fill", advertised: "Advertised ₹1 first month", totalPaise: 150_000, hiddenCount: 1, category: "Streaming"),
    ]
}
