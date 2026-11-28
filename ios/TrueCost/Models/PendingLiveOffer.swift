import Foundation

/// An offer spoken in Live talk, calculated in Swift and waiting for the user to confirm before it is saved.
struct PendingLiveOffer {
    var name: String
    var record: ScanRecord
    var cost: CommitmentCost
    var breakdown: String
    var isSaved = false
}
