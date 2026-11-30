import FirebaseAILogic
import Foundation
import Observation

/// The seven Swift functions Live talk can call, matching the Android app. Every amount comes from `Finance` or the saved
/// data, never from the model. Voice only stages cards on screen: saving always needs the user's tap.
@MainActor
@Observable
final class MeyaLiveTools {
    private weak var model: AppModel?
    private(set) var pendingOffer: PendingLiveOffer?
    private(set) var pendingExpense: PendingLiveExpense?

    init(model: AppModel) {
        self.model = model
    }

    static let declarations: [FunctionDeclaration] = [
        FunctionDeclaration(
            name: "get_spending_summary",
            description: "Exact spending totals. Pass the user's question in query (such as groceries last month) to get only that answer. Without a query, returns the weekly and four-week totals with each category's share.",
            parameters: ["query": .string(description: "Optional spending question")],
            optionalParameters: ["query"]
        ),
        FunctionDeclaration(
            name: "get_active_subscriptions",
            description: "Active subscriptions with monthly cost, next payment date, and the cancel-by date.",
            parameters: [:]
        ),
        FunctionDeclaration(
            name: "get_recent_offer_scans",
            description: "Recent offers scanned with cloud AI. Private scans are never included.",
            parameters: [:]
        ),
        FunctionDeclaration(
            name: "calculate_offer_cost",
            description: "Calculates the total cost of a monthly plan and updates the offer card on screen. Use only numbers the user said.",
            parameters: [
                "offer_name": .string(description: "Optional short name of the offer"),
                "price_rupees": .double(description: "Price per month in rupees"),
                "months": .integer(description: "Plan length in whole months"),
                "tax_percent": .double(description: "Tax not included in the price, as a percent. Omit if unknown"),
                "cancellation_fee": .double(description: "Fee for cancelling early, in rupees, if stated"),
                "cancel_after_months": .integer(description: "Optional early-cancel month, less than months"),
            ],
            optionalParameters: ["offer_name", "tax_percent", "cancellation_fee", "cancel_after_months"]
        ),
        FunctionDeclaration(
            name: "analyze_spoken_offer",
            description: "Reads an offer the user described, calculates its real cost on this phone, and updates the offer card on screen.",
            parameters: [
                "offer_name": .string(description: "Short name for the offer"),
                "offer_text": .string(description: "Price, billing period, minimum term, tax, cancellation fee and renewal, as the user described them"),
                "price_rupees": .double(description: "Advertised price in rupees, if the user said it"),
                "months": .integer(description: "Plan length in months, if the user said it"),
                "tax_percent": .double(description: "Tax not included in the price, if the user said it"),
                "cancellation_fee": .double(description: "Early-cancellation fee in rupees, if the user said it"),
            ],
            optionalParameters: ["price_rupees", "months", "tax_percent", "cancellation_fee"]
        ),
        FunctionDeclaration(
            name: "confirm_save_subscription",
            description: "Updates the name or start date on the offer card. It does not save: the user must tap Save as Subscription on screen.",
            parameters: [
                "name": .string(description: "Subscription name to show on the card"),
                "start_date_iso": .string(description: "Optional start date as YYYY-MM-DD. Defaults to today"),
            ],
            optionalParameters: ["start_date_iso"]
        ),
        FunctionDeclaration(
            name: "log_spoken_expense",
            description: "Shows a spoken expense on screen. It does not save: the user must tap Confirm & Log Expense.",
            parameters: [
                "amount_rupees": .double(description: "Amount in rupees"),
                "category": .string(description: "One of: \(ExpenseCategory.allCases.map(\.rawValue).joined(separator: ", "))"),
                "note": .string(description: "Short note about the expense"),
            ]
        ),
    ]

    /// The user tapped "Save as Subscription". This is the only way a spoken offer is saved.
    func savePendingOfferFromTap() async {
        guard let model, let offer = pendingOffer, !offer.isSaved, offer.cost.total != nil else { return }
        if !model.isTracking(offer.record) {
            model.track(offer.record, name: offer.name, startDate: offer.startDate ?? .now)
            guard let index = model.commitments.lastIndex(where: { $0.text == offer.record.text && $0.terms == offer.record.terms }) else { return }
            model.commitments[index].remindersOn = true
            // Mark the offer saved before waiting, so a newer offer staged meanwhile isn't marked by mistake.
            pendingOffer?.isSaved = true
            await ReminderScheduler.schedule(model.commitments[index])
        } else {
            // Already saved: leave the existing record and its reminder setting untouched.
            pendingOffer?.isSaved = true
        }
    }

    /// The user tapped "Confirm & Log Expense". This is the only way a spoken expense is saved.
    func savePendingExpenseFromTap() {
        guard let model, let expense = pendingExpense, !expense.isSaved else { return }
        do {
            try model.saveExpense(Expense(amountPaise: expense.amountPaise, category: expense.category, date: .now, note: expense.note))
            pendingExpense?.isSaved = true
            pendingExpense?.saveFailed = false
        } catch {
            pendingExpense?.saveFailed = true
        }
    }

    func run(name: String, args: JSONObject) async -> JSONObject {
        switch name {
        case "get_spending_summary": return spendingSummary(query: Self.text(args, "query"))
        case "get_active_subscriptions": return subscriptions()
        case "get_recent_offer_scans": return recentScans()
        case "calculate_offer_cost": return calculate(args)
        case "analyze_spoken_offer": return await analyze(args)
        case "confirm_save_subscription": return confirmSubscription(args)
        case "log_spoken_expense": return logExpense(args)
        default: return ["status": .string("unknown_tool")]
        }
    }

    private func spendingSummary(query: String?) -> JSONObject {
        guard let model else { return [:] }
        let entries = model.expenses
        if let query, query.lowercased() != "total" {
            // A specific question gets only its own answer, never the whole breakdown.
            guard let answer = SpendingQuestion.answer(query, from: entries) else {
                return ["query_status": .string("not_understood")]
            }
            return [
                "headline": .string(answer.detail),
                "total_inr": .string(Money.format(answer.total, trimmed: true)),
                "matching_entries": .number(Double(answer.entries.count)),
            ]
        }
        let week = SpendingQuestion.answer("How much did I spend this week?", from: entries)
        let fourWeeks = SpendingQuestion.answer("How much did I spend in the last four weeks?", from: entries)
        let spent = fourWeeks?.entries ?? []
        let total = Expense.total(spent)

        var byCategory: [ExpenseCategory: Int] = [:]
        for expense in spent { byCategory[expense.category, default: 0] += expense.amountPaise }
        let shares: [JSONValue] = byCategory.sorted { $0.value > $1.value }.map { pair in
            let percent = total > 0 ? (Double(pair.value) * 100 / Double(total)).rounded() : 0
            return .object([
                "category": .string(pair.key.rawValue),
                "total_inr": .string(Money.format(pair.value, trimmed: true)),
                "share_percent": .number(percent),
            ])
        }
        return [
            "this_week_total_inr": .string(Money.format(week?.total ?? 0, trimmed: true)),
            "four_week_total_inr": .string(Money.format(total, trimmed: true)),
            "matching_entries": .number(Double(spent.count)),
            "category_share": .array(shares),
        ]
    }

    /// Only cloud-read offers go to the Live session, the same rule as recent scans.
    private func subscriptions() -> JSONObject {
        guard let model else { return [:] }
        let active: [(TrackedCommitment, CommitmentSchedule)] = model.commitments.compactMap { item in
            guard item.source == .cloud, let schedule = item.schedule, !schedule.isFinished else { return nil }
            return (item, schedule)
        }
        let monthly = active.compactMap { $0.1.monthlyPaise }.reduce(0, +)
        let items: [JSONValue] = active.prefix(6).map { item, schedule in
            var entry: JSONObject = ["name": .string(item.name), "category": .string(item.category.rawValue)]
            if let paise = schedule.monthlyPaise { entry["monthly_inr"] = .string(Money.format(paise, trimmed: true)) }
            if let next = schedule.nextPayment() {
                entry["next_payment_date"] = .string(LiveDayFormat.string(next.date))
                entry["next_payment_inr"] = .string(Money.format(next.paise))
            }
            if let cancelBy = schedule.cancelBy { entry["cancel_by_date"] = .string(LiveDayFormat.string(cancelBy)) }
            return .object(entry)
        }
        return [
            "active_count": .number(Double(active.count)),
            "total_monthly_inr": .string(Money.format(monthly, trimmed: true)),
            "subscriptions": .array(items),
        ]
    }

    /// Only cloud scans go to the Live session, and without their titles: a title can echo the user's own text.
    private func recentScans() -> JSONObject {
        guard let model else { return [:] }
        let shareable = model.history.filter { $0.source == .cloud }
        let items: [JSONValue] = shareable.prefix(5).map { record in
            let cost = record.cost
            var entry: JSONObject = [
                "real_cost_inr": .string(cost.total.map { Money.format($0) } ?? "Needs user input"),
                "tax_unknown": .bool(cost.taxUnknown || record.terms.taxExcludedPercent == nil),
                "auto_renews": .string(record.terms.autoRenews.map { String($0) } ?? "not stated"),
            ]
            if let period = record.terms.billingPeriod { entry["billing"] = .string(period.rawValue) }
            if record.terms.currency == .inr, let fee = record.terms.cancellationFee {
                entry["cancellation_fee"] = .string("₹\(Finance.plain(fee))")
            }
            return .object(entry)
        }
        return [
            "count": .number(Double(shareable.count)),
            "note": .string("Private scans are excluded for privacy."),
            "scans": .array(items),
        ]
    }

    private func calculate(_ args: JSONObject) -> JSONObject {
        guard let price = Self.number(args, "price_rupees"), price.isFinite, price > 0, price <= 10_000_000,
              let months = Self.number(args, "months"), months >= 1, months <= 120, months == months.rounded() else {
            return ["status": .string("invalid_input")]
        }
        let spokenName = Self.text(args, "offer_name")
        let earlier = earlierOffer(named: spokenName)
        let tax = Self.number(args, "tax_percent") ?? earlier?.record.terms.taxExcludedPercent
        let fee = Self.number(args, "cancellation_fee") ?? earlier?.record.terms.cancellationFee
        guard tax.map({ $0.isFinite && $0 >= 0 && $0 <= 100 }) ?? true,
              fee.map({ $0.isFinite && $0 >= 0 && $0 <= 10_000_000 }) ?? true else {
            return ["status": .string("invalid_input")]
        }
        let terms = OfferTerms(
            currency: .inr, advertisedPrice: price, billingPeriod: .monthly,
            minimumCommitmentMonths: Int(months), taxExcludedPercent: tax, cancellationFee: fee, evidence: []
        )
        var text = "₹\(Finance.plain(price))/month for \(Int(months)) months"
        if let tax { text += " plus \(Finance.plain(tax))% GST" }
        if let fee { text += ". Cancellation fee ₹\(Finance.plain(fee))" }
        let name = spokenName ?? earlier?.name ?? "Spoken offer"
        let offer = stage(name: name, text: text, terms: terms, startDate: earlier?.startDate)

        var result: JSONObject = [
            "offer_name": .string(name),
            "real_cost_inr": .string(offer.cost.total.map { Money.format($0) } ?? "unknown"),
            "tax_unknown": .bool(offer.cost.taxUnknown || tax == nil),
            "breakdown": .string(offer.breakdown),
            "card_updated": .bool(true),
        ]
        if offer.cost.tax > 0 { result["tax_inr"] = .string(Money.format(offer.cost.tax)) }
        if let after = Self.number(args, "cancel_after_months"), after >= 1, after < months, after == after.rounded(),
           let early = Finance.earlyCancelCost(terms, afterMonths: Int(after)) {
            result["early_cancel_after_months"] = .number(after)
            result["early_cancel_total_inr"] = .string(Money.format(early))
        }
        return result
    }

    private func analyze(_ args: JSONObject) async -> JSONObject {
        guard let text = Self.text(args, "offer_text"), text.count <= 4_000 else {
            return ["status": .string("invalid_input")]
        }
        let spokenName = Self.text(args, "offer_name")
        let earlier = earlierOffer(named: spokenName)
        let name = spokenName ?? earlier?.name ?? "Spoken offer"
        let filtered = PromptInjectionFilter.clean(text).cleaned
        let source = filtered.isEmpty ? text : filtered
        var terms = TermsSanitizer.sanitize(await Self.onDeviceTerms(source) ?? OfferTerms(), sourceText: source)

        // The numbers Meya passed along fill only what the on-device reading left out.
        let price = Self.number(args, "price_rupees").flatMap { $0.isFinite && $0 > 0 && $0 <= 10_000_000 ? $0 : nil }
        if let price {
            terms.currency = terms.currency ?? .inr
            terms.advertisedPrice = terms.advertisedPrice ?? price
        }
        if let months = Self.number(args, "months"), months >= 1, months <= 120, months == months.rounded() {
            terms.minimumCommitmentMonths = terms.minimumCommitmentMonths ?? Int(months)
        }
        if let tax = Self.number(args, "tax_percent"), tax.isFinite, tax >= 0, tax <= 100 {
            terms.taxExcludedPercent = terms.taxExcludedPercent ?? tax
        }
        if let fee = Self.number(args, "cancellation_fee"), fee.isFinite, fee >= 0, fee <= 10_000_000 {
            terms.cancellationFee = terms.cancellationFee ?? fee
        }

        if let earlier { terms = Self.filling(terms, from: earlier.record.terms) }
        // A price said with no period is taken as monthly, unless an earlier detail already named one.
        if price != nil { terms.billingPeriod = terms.billingPeriod ?? .monthly }

        let history = earlier.map { String("\($0.record.text). \(text)".suffix(4_000)) } ?? text
        let offer = stage(name: name, text: history, terms: terms, startDate: earlier?.startDate)
        return [
            "offer_name": .string(name),
            "real_cost_inr": .string(offer.cost.total.map { Money.format($0) } ?? "Needs user input"),
            "breakdown": .string(offer.breakdown),
            "tax_unknown": .bool(offer.cost.taxUnknown || terms.taxExcludedPercent == nil),
            "cancellation_fee": .string(terms.currency == .inr ? terms.cancellationFee.map { "₹\(Finance.plain($0))" } ?? "not stated" : "not stated"),
            "auto_renews": .string(terms.autoRenews.map { String($0) } ?? "not stated"),
            "missing_fields": .array(offer.cost.missing.map { .string($0) }),
            "prompt_for_user": .string("Read this back. To save it, the user taps Save as Subscription on screen."),
        ]
    }

    /// Spoken offers are read only on this phone, never by a second cloud call. Gives up after four seconds.
    private static func onDeviceTerms(_ text: String) async -> OfferTerms? {
        guard #available(iOS 26.0, *), case .available = AppleOnDeviceExtractor.status else { return nil }
        let (stream, continuation) = AsyncStream<OfferTerms?>.makeStream()
        let work = Task { continuation.yield(try? await AppleOnDeviceExtractor().extract(text: text).terms) }
        let timeout = Task {
            try? await Task.sleep(for: .seconds(4))
            continuation.yield(nil)
        }
        defer {
            work.cancel()
            timeout.cancel()
        }
        for await terms in stream { return terms }
        return nil
    }

    /// The unsaved offer on screen, if this call is more detail about it. A different name means a different offer,
    /// which must not borrow the last one's price or terms.
    private func earlierOffer(named name: String?) -> PendingLiveOffer? {
        guard let offer = pendingOffer, !offer.isSaved else { return nil }
        guard let name, name != "Spoken offer", offer.name != "Spoken offer" else { return offer }
        func words(_ text: String) -> Set<String> {
            Set(text.lowercased().split { !$0.isLetter && !$0.isNumber }.map(String.init))
        }
        return words(name).isDisjoint(with: words(offer.name)) ? nil : offer
    }

    /// What was just said wins. Anything left out keeps its earlier value.
    private static func filling(_ terms: OfferTerms, from earlier: OfferTerms) -> OfferTerms {
        var merged = terms
        merged.currency = terms.currency ?? earlier.currency
        merged.advertisedPrice = terms.advertisedPrice ?? earlier.advertisedPrice
        merged.billingPeriod = terms.billingPeriod ?? earlier.billingPeriod
        merged.minimumCommitmentMonths = terms.minimumCommitmentMonths ?? earlier.minimumCommitmentMonths
        merged.introPrice = terms.introPrice ?? earlier.introPrice
        merged.introMonths = terms.introMonths ?? earlier.introMonths
        merged.taxExcludedPercent = terms.taxExcludedPercent ?? earlier.taxExcludedPercent
        merged.cancellationFee = terms.cancellationFee ?? earlier.cancellationFee
        merged.autoRenews = terms.autoRenews ?? earlier.autoRenews
        return merged
    }

    private func stage(name: String, text: String, terms: OfferTerms, startDate: Date?) -> PendingLiveOffer {
        let cost = Finance.commitmentCost(terms)
        let record = ScanRecord(name: name, text: text, terms: terms, source: .onDevice, seconds: 0)
        let offer = PendingLiveOffer(name: name, record: record, cost: cost, breakdown: Finance.breakdownText(terms, cost),
                                     startDate: startDate)
        pendingOffer = offer
        return offer
    }

    /// Updates the card only. Saving waits for the tap.
    private func confirmSubscription(_ args: JSONObject) -> JSONObject {
        guard var offer = pendingOffer else { return ["status": .string("no_pending_offer")] }
        guard let total = offer.cost.total else {
            return ["status": .string("incomplete"), "missing_fields": .array(offer.cost.missing.map { .string($0) })]
        }
        if offer.isSaved { return ["status": .string("saved"), "name": .string(offer.name)] }
        offer.name = Self.text(args, "name") ?? offer.name
        offer.startDate = Self.startDate(Self.text(args, "start_date_iso")) ?? offer.startDate
        pendingOffer = offer
        return [
            "status": .string("awaiting_user_tap"),
            "name": .string(offer.name),
            "start_date": .string(LiveDayFormat.string(offer.startDate ?? .now)),
            "real_cost_inr": .string(Money.format(total)),
            "message": .string("Ask the user to tap Save as Subscription to save it."),
        ]
    }

    private static func startDate(_ raw: String?) -> Date? {
        guard let raw, let date = LiveDayFormat.date(raw),
              let years = Calendar.current.dateComponents([.year], from: .now, to: date).year, abs(years) <= 5 else { return nil }
        return date
    }

    /// Shows the expense on screen. Saving waits for the tap.
    private func logExpense(_ args: JSONObject) -> JSONObject {
        guard let amount = Self.number(args, "amount_rupees"), amount.isFinite, amount >= 0.01, amount <= 1_000_000_000 else {
            return ["status": .string("invalid_input")]
        }
        let note = Self.text(args, "note") ?? ""
        let category = Self.category(Self.text(args, "category")) ?? Self.category(note) ?? .other
        let expense = PendingLiveExpense(amountPaise: Int((amount * 100).rounded()), category: category, note: note)
        pendingExpense = expense
        return [
            "status": .string("awaiting_user_tap"),
            "amount_inr": .string(Money.format(expense.amountPaise, trimmed: true)),
            "category": .string(category.rawValue),
            "note": .string(note),
            "message": .string("Ask the user to tap Confirm & Log Expense to save it."),
        ]
    }

    private static func category(_ raw: String?) -> ExpenseCategory? {
        guard let raw else { return nil }
        let key = raw.lowercased()
        return ExpenseCategory.allCases.first { $0.rawValue.lowercased() == key } ?? ExpenseCategory.matches(in: key).first
    }

    private static func number(_ args: JSONObject, _ key: String) -> Double? {
        if case .number(let value)? = args[key] { return value }
        return nil
    }

    private static func text(_ args: JSONObject, _ key: String) -> String? {
        guard case .string(let value)? = args[key] else { return nil }
        let trimmed = value.trimmingCharacters(in: .whitespacesAndNewlines)
        return trimmed.isEmpty ? nil : trimmed
    }

    private static func flag(_ args: JSONObject, _ key: String) -> Bool {
        if case .bool(let value)? = args[key] { return value }
        return false
    }
}

/// Dates in Live tool results and arguments are plain YYYY-MM-DD in the device calendar.
enum LiveDayFormat {
    static func string(_ date: Date) -> String { formatter().string(from: date) }

    static func date(_ text: String) -> Date? { formatter().date(from: text) }

    private static func formatter() -> DateFormatter {
        let formatter = DateFormatter()
        formatter.calendar = Calendar(identifier: .gregorian)
        formatter.locale = Locale(identifier: "en_US_POSIX")
        formatter.dateFormat = "yyyy-MM-dd"
        return formatter
    }
}
