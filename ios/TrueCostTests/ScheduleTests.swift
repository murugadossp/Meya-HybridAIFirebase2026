import Foundation
import Testing
@testable import TrueCost

struct ScheduleTests {
    private var calendar: Calendar {
        var c = Calendar(identifier: .gregorian)
        c.timeZone = TimeZone(identifier: "UTC")!
        return c
    }

    private func date(_ y: Int, _ m: Int, _ d: Int) -> Date {
        calendar.date(from: DateComponents(year: y, month: m, day: d))!
    }

    private func gym(start: Date) -> CommitmentSchedule {
        CommitmentSchedule(terms: ScanRecord.fitZoneSample.terms, start: start, calendar: calendar)!
    }

    @Test func paymentsAddUpToTheRevealTotal() {
        let schedule = gym(start: date(2026, 11, 5))
        #expect(schedule.paymentCount == 12)
        #expect(schedule.totalPaise == 1_414_584)
        #expect(schedule.amounts.allSatisfy { $0 == 117_882 })
    }

    @Test func nextPaymentAndPaidSoFar() {
        let schedule = gym(start: date(2026, 11, 5))
        let now = date(2026, 11, 26)
        #expect(schedule.paidCount(asOf: now) == 1)
        #expect(schedule.paidSoFarPaise(asOf: now) == 117_882)
        let next = schedule.nextPayment(asOf: now)
        #expect(next?.number == 2)
        #expect(next?.date == date(2026, 12, 5))
    }

    @Test func aPaymentDueTodayIsStillComingUp() {
        let schedule = gym(start: date(2026, 11, 5))
        #expect(schedule.paidCount(asOf: date(2026, 11, 5)) == 0)
        #expect(schedule.nextPayment(asOf: date(2026, 11, 5))?.number == 1)
    }

    @Test func endDateIsOneYearOut() {
        #expect(gym(start: date(2026, 11, 5)).endDate == date(2027, 11, 5))
    }

    @Test func cancelByOnlyWhenRenewalIsStated() {
        var terms = ScanRecord.fitZoneSample.terms
        #expect(CommitmentSchedule(terms: terms, start: date(2026, 11, 5), calendar: calendar)?.cancelBy == nil)
        terms.autoRenews = true
        #expect(CommitmentSchedule(terms: terms, start: date(2026, 11, 5), calendar: calendar)?.cancelBy == date(2027, 11, 5))
    }

    @Test func introPriceAppliesToTheFirstMonths() {
        var terms = ScanRecord.fitZoneSample.terms
        terms.introPrice = 1; terms.introMonths = 2; terms.taxExcludedPercent = 0
        let schedule = CommitmentSchedule(terms: terms, start: date(2026, 11, 5), calendar: calendar)!
        #expect(schedule.amounts.prefix(3) == [100, 100, 99_900])
        #expect(schedule.totalPaise == Finance.commitmentCost(terms).total)
    }

    @Test func unknownTermsCannotBeTracked() {
        var terms = ScanRecord.fitZoneSample.terms
        terms.minimumCommitmentMonths = nil
        #expect(CommitmentSchedule(terms: terms, start: date(2026, 11, 5)) == nil)
    }

    @Test func yearlyAndOneTime() {
        let yearly = OfferTerms(currency: .inr, advertisedPrice: 9_999, billingPeriod: .yearly, minimumCommitmentMonths: 24, taxExcludedPercent: 0)
        let y = CommitmentSchedule(terms: yearly, start: date(2026, 1, 1), calendar: calendar)!
        #expect(y.paymentCount == 2)
        #expect(y.date(of: 1) == date(2027, 1, 1))
        #expect(y.monthlyPaise == 999_900 / 12)
        let once = OfferTerms(currency: .inr, advertisedPrice: 500, billingPeriod: .oneTime, taxExcludedPercent: 0)
        let o = CommitmentSchedule(terms: once, start: date(2026, 1, 1), calendar: calendar)!
        #expect(o.endDate == nil)
        #expect(o.totalPaise == 50_000)
        #expect(o.monthlyPaise == nil)
    }

    @Test func dayPhrases() {
        let now = date(2026, 11, 26)
        #expect(DayCount.phrase(to: date(2026, 11, 26), from: now, calendar: calendar) == "today")
        #expect(DayCount.phrase(to: date(2026, 11, 27), from: now, calendar: calendar) == "tomorrow")
        #expect(DayCount.phrase(to: date(2026, 12, 3), from: now, calendar: calendar) == "in 7 days")
        #expect(DayCount.phrase(to: date(2026, 11, 24), from: now, calendar: calendar) == "2 days ago")
    }
}

struct ReminderTests {
    private var calendar: Calendar {
        var c = Calendar(identifier: .gregorian)
        c.timeZone = TimeZone(identifier: "UTC")!
        return c
    }

    @Test func remindsAtNineAmDaysBefore() {
        let due = calendar.date(from: DateComponents(year: 2027, month: 11, day: 5))!
        let now = calendar.date(from: DateComponents(year: 2026, month: 11, day: 26))!
        let when = ReminderScheduler.reminderDate(for: due, daysBefore: 3, now: now, calendar: calendar)
        let parts = calendar.dateComponents([.year, .month, .day, .hour], from: when!)
        #expect(parts.year == 2027 && parts.month == 11 && parts.day == 2 && parts.hour == 9)
    }

    @Test func noReminderForDatesAlreadyPast() {
        let due = calendar.date(from: DateComponents(year: 2026, month: 11, day: 27))!
        let now = calendar.date(from: DateComponents(year: 2026, month: 11, day: 26, hour: 12))!
        #expect(ReminderScheduler.reminderDate(for: due, daysBefore: 3, now: now, calendar: calendar) == nil)
    }
}
