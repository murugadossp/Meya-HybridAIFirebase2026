import Foundation

/// A scan the user chose to keep an eye on. The terms come from the scan; the start date from the user.
struct TrackedCommitment: Identifiable, Codable {
    var id = UUID()
    var name: String
    var text: String
    var terms: OfferTerms
    var source: InferenceSource
    var startDate: Date
    var remindersOn = false
    var confirmedPayments: Int?
    var audit: CommitmentAudit?
    var confirmedExpiry: Date?

    init(name: String, record: ScanRecord, startDate: Date, confirmedPayments: Int? = nil) {
        self.name = name
        text = record.text
        terms = record.terms
        source = record.source
        self.startDate = startDate
        self.confirmedPayments = confirmedPayments
    }

    var schedule: CommitmentSchedule? {
        CommitmentSchedule(terms: terms, start: startDate, noticeDays: audit?.notice?.daysBeforeExpiry,
                           confirmedExpiry: confirmedExpiry, confirmedPayments: confirmedPayments)
    }

    var category: CommitmentCategory {
        let description = (name + " " + text).lowercased()
        if description.range(of: #"\bemi\b"#, options: .regularExpression) != nil { return .installments }
        if ["gym", "fitness", "workout"].contains(where: { description.contains($0) }) { return .fitness }
        if ["stream", "netflix", "video", "spotify"].contains(where: { description.contains($0) }) { return .streaming }
        return .other
    }

    /// The saved scan this commitment came from, for the evidence screen.
    var record: ScanRecord {
        ScanRecord(name: name, text: text, terms: terms, source: source, seconds: 0)
    }

    var symbol: String {
        switch category {
        case .fitness: "dumbbell"
        case .streaming: "play.rectangle"
        case .installments: "creditcard"
        case .other: "repeat.circle.fill"
        }
    }
}

enum CommitmentCategory: String, CaseIterable, Identifiable {
    case fitness = "Fitness"
    case streaming = "Streaming"
    case installments = "EMI"
    case other = "Other"

    var id: Self { self }
}

/// When each payment falls and how much it is. Built only from terms the offer stated or the user confirmed.
struct CommitmentSchedule {
    let terms: OfferTerms
    let start: Date
    var calendar: Calendar = .current
    var noticeDays: Int?
    var confirmedExpiry: Date?
    var confirmedPayments: Int?

    /// `nil` unless the total can be worked out: a rupee price, a billing period and, for repeating plans, a commitment length.
    init?(terms: OfferTerms, start: Date, calendar: Calendar = .current, noticeDays: Int? = nil,
          confirmedExpiry: Date? = nil, confirmedPayments: Int? = nil) {
        guard Finance.commitmentCost(terms).total != nil else { return nil }
        self.terms = terms
        self.start = start
        self.calendar = calendar
        self.noticeDays = noticeDays
        self.confirmedExpiry = confirmedExpiry
        self.confirmedPayments = confirmedPayments
    }

    var period: BillingPeriod { terms.billingPeriod ?? .monthly }

    var paymentCount: Int {
        switch period {
        case .monthly: terms.minimumCommitmentMonths ?? 1
        case .yearly: max(1, Int((Double(terms.minimumCommitmentMonths ?? 12) / 12).rounded(.up)))
        case .oneTime: 1
        }
    }

    func date(of index: Int) -> Date {
        let component: Calendar.Component = period == .yearly ? .year : .month
        return period == .oneTime ? start : (calendar.date(byAdding: component, value: index, to: start) ?? start)
    }

    /// When the commitment runs out. One-time payments have no end.
    var endDate: Date? { period == .oneTime ? nil : date(of: paymentCount) }

    /// Each payment in paise. Tax is applied to the running total so the payments add up exactly to `Finance`'s total.
    var amounts: [Int] {
        let price = (terms.advertisedPrice ?? 0) * 100
        let introMonths = terms.introPrice != nil ? (terms.introMonths ?? 0) : 0
        let tax = terms.taxExcludedPercent ?? 0
        var base: [Double] = []
        for index in 0..<paymentCount {
            if period == .monthly, index < introMonths, let intro = terms.introPrice {
                base.append((intro * 100).rounded())
            } else {
                base.append(price.rounded())
            }
        }
        var result: [Int] = []
        var cumulative = 0.0
        var taxedBefore = 0.0
        for amount in base {
            cumulative += amount
            let taxedNow = (cumulative * (100 + tax) / 100).rounded()
            result.append(Int(taxedNow - taxedBefore))
            taxedBefore = taxedNow
        }
        return result
    }

    var totalPaise: Int { amounts.reduce(0, +) }

    private func day(_ date: Date) -> Date { calendar.startOfDay(for: date) }

    /// Payments dated before today. A payment due today still counts as coming up.
    func paidCount(asOf now: Date = .now) -> Int {
        (0..<paymentCount).filter { day(date(of: $0)) < day(now) }.count
    }

    func paidSoFarPaise(asOf now: Date = .now) -> Int {
        amounts.prefix(paidCount(asOf: now)).reduce(0, +)
    }

    var isFinished: Bool { nextPayment() == nil }

    struct Payment {
        var number: Int
        var date: Date
        var paise: Int
    }

    func nextPayment(asOf now: Date = .now) -> Payment? {
        let index = max(paidCount(asOf: now), confirmedPayments ?? 0)
        guard index < paymentCount else { return nil }
        return Payment(number: index + 1, date: date(of: index), paise: amounts[index])
    }

    /// The date to act by when the offer says it renews automatically.
    var cancelBy: Date? {
        if let noticeDays, let confirmedExpiry {
            return calendar.date(byAdding: .day, value: -noticeDays, to: confirmedExpiry)
        }
        if noticeDays != nil { return nil }
        return terms.autoRenews == true ? endDate : nil
    }

    var confirmedPaidPaise: Int? {
        confirmedPayments.map { amounts.prefix(max(0, $0)).reduce(0, +) }
    }

    /// What a month costs while this commitment runs. Yearly plans are spread over twelve months.
    var monthlyPaise: Int? {
        switch period {
        case .monthly: nextPayment()?.paise ?? amounts.last
        case .yearly: (nextPayment()?.paise ?? amounts.last).map { $0 / 12 }
        case .oneTime: nil
        }
    }

    /// Share of the commitment's time that has passed, 0 to 1.
    func elapsed(asOf now: Date = .now) -> Double {
        guard let end = endDate else { return 1 }
        let total = end.timeIntervalSince(start)
        guard total > 0 else { return 1 }
        return min(1, max(0, now.timeIntervalSince(start) / total))
    }
}

enum DayCount {
    /// "today", "tomorrow", "in 7 days", "3 days ago".
    static func phrase(to date: Date, from now: Date = .now, calendar: Calendar = .current) -> String {
        let days = calendar.dateComponents([.day], from: calendar.startOfDay(for: now), to: calendar.startOfDay(for: date)).day ?? 0
        switch days {
        case 0: return "today"
        case 1: return "tomorrow"
        case ..<0: return "\(-days) day\(days == -1 ? "" : "s") ago"
        default: return "in \(days) days"
        }
    }

    static func days(to date: Date, from now: Date = .now, calendar: Calendar = .current) -> Int {
        calendar.dateComponents([.day], from: calendar.startOfDay(for: now), to: calendar.startOfDay(for: date)).day ?? 0
    }
}
