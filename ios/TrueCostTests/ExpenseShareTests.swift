import Foundation
import Testing
@testable import TrueCost

struct ExpenseShareTests {
    @Test func shareTextHasAmountCategoryAndDateButNoNote() {
        let expense = Expense(amountPaise: 35_000, category: .groceries, date: Date(timeIntervalSince1970: 0),
                              note: "Private receipt note")
        let message = ExpenseShareText.message(for: expense)
        #expect(message.hasPrefix("Spent ₹350 on Groceries on "))
        #expect(message.hasSuffix("."))
        #expect(!message.contains("Private receipt note"))
    }
}
