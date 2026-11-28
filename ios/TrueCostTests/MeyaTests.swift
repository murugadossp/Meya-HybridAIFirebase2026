import Foundation
import Testing
@testable import TrueCost

struct MeyaTests {
    private var calendar: Calendar {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = TimeZone(secondsFromGMT: 0)!
        return calendar
    }

    private func date(_ day: Int) -> Date {
        calendar.date(from: DateComponents(year: 2026, month: 11, day: day))!
    }

    @Test func reviewUsesExactPaiseAndCategory() {
        let draft = ExpenseReader.parse("Spent ₹1,350.25 on vegetables yesterday.", now: date(27), calendar: calendar)
        #expect(draft.amountPaise == 135_025)
        #expect(draft.category == .groceries)
        #expect(draft.date == date(26))
        #expect(draft.note == "vegetables")
        #expect(ExpenseReader.parse("Taxi cost 420 rupees.").amountPaise == 42_000)
        #expect(ExpenseReader.parse("Paid 420 for a taxi").amountPaise == 42_000)
    }

    @Test func ambiguousAndInvalidAmountsNeedAnEdit() {
        #expect(ExpenseReader.parse("Bought 2 shirts").amountPaise == nil)
        #expect(ExpenseReader.parse("Paid $350 for groceries").amountPaise == nil)
        #expect(ExpenseReader.parse("Spent ₹300 on taxi and ₹200 on lunch").amountPaise == nil)
        #expect(ExpenseReader.parse("Paid ₹350.005").amountPaise == nil)
        #expect(ExpenseReader.parse("Paid ₹-350").amountPaise == nil)
        #expect(ExpenseReader.paise(from: "0") == nil)
    }

    @Test func spendingTotalsPartitionEntriesAndExcludeFutureDates() throws {
        let entries = [
            Expense(amountPaise: 35_025, category: .groceries, date: date(27), note: "Vegetables"),
            Expense(amountPaise: 42_000, category: .transport, date: date(24), note: "Taxi"),
            Expense(amountPaise: 77_025, category: .transport, date: calendar.date(byAdding: .day, value: -28, to: date(27))!, note: ""),
            Expense(amountPaise: 50_000, category: .groceries, date: date(28), note: "Future"),
        ]
        let summary = SpendingSummary(entries: entries, now: date(27), calendar: calendar)
        #expect(summary.entries.count == 2)
        #expect(summary.priorEntries.count == 1)
        #expect(summary.total == 77_025)
        #expect(summary.weeks.map(\.total).reduce(0, +) == summary.total)
        #expect(summary.categories.map(\.total).reduce(0, +) == summary.total)
        #expect(summary.comparison == "Same as the previous 4 weeks")
        let answer = try #require(SpendingQuestion.answer("How much did I spend on groceries this month?", from: entries, now: date(27), calendar: calendar))
        #expect(answer.total == 35_025)
        #expect(answer.entries.count == 1)
        #expect(SpendingQuestion.answer("How much did I spend on books last year?", from: entries, now: date(27), calendar: calendar) == nil)
    }

    @Test func contractClausesCarryVerifiedPagesAndNoticeDays() throws {
        let document = SampleContract.document
        let notice = try #require(ContractClauses.notice(in: document, sourcePages: document))
        #expect(notice.daysBeforeExpiry == 30)
        #expect(notice.page == 3)
        let fee = try #require(ContractClauses.maintenance(in: document, sourcePages: document, adText: ScanRecord.fitZoneSample.text))
        #expect(fee.page == 2)
        #expect(fee.isNewInformation)
        #expect(fee.title.contains("1,500"))
        let expiry = calendar.date(from: DateComponents(year: 2027, month: 11, day: 4))!
        let expectedDeadline = calendar.date(from: DateComponents(year: 2027, month: 10, day: 5))!
        let schedule = try #require(CommitmentSchedule(terms: ScanRecord.fitZoneSample.terms, start: date(5), calendar: calendar,
                                                       noticeDays: notice.daysBeforeExpiry, confirmedExpiry: expiry, confirmedPayments: 1))
        #expect(schedule.cancelBy == expectedDeadline)
        #expect(schedule.confirmedPaidPaise == 117_882)
    }
}
