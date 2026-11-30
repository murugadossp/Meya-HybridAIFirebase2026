import Foundation

/// An offer spoken in Live talk, calculated in Swift and waiting for the user to tap Confirm before it is saved.
struct PendingLiveOffer {
    var name: String
    var record: ScanRecord
    var cost: CommitmentCost
    var breakdown: String
    /// Nil means the subscription starts on the day it is saved.
    var startDate: Date?
    var isSaved = false
}

/// An expense spoken in Live talk, waiting for the user to tap Confirm before it is logged.
struct PendingLiveExpense {
    var amountPaise: Int
    var category: ExpenseCategory
    var note: String
    var isSaved = false
    var saveFailed = false
}
