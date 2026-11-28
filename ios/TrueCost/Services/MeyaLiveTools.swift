import FirebaseAILogic
import Foundation
import Observation

/// The seven Swift functions Live talk can call. Every amount comes from `Finance` or the saved data, never from the model.
/// Saving needs a clear "yes" from the user after Meya has read the details back.
@MainActor
@Observable
final class MeyaLiveTools {
    private weak var model: AppModel?
    private(set) var pendingOffer: PendingLiveOffer?
    private var awaitingConfirmation = false
    private var userWordsSinceAsk = ""
    /// The expense Meya read back. A save writes exactly this, never the model's later arguments.
    private var stagedExpense: StagedExpense?

    struct StagedExpense: Equatable {
        var paise: Int
        var category: ExpenseCategory
        var note: String
        var summary: String
    }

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
            description: "Total cost of a monthly plan from a rupee price and a commitment length. Use only numbers the user said.",
            parameters: [
                "price_rupees": .double(description: "Price per month in rupees"),
                "months": .integer(description: "Commitment length in whole months"),
                "tax_percent": .double(description: "Tax not included in the price, as a percent"),
                "cancellation_fee": .double(description: "Fee for cancelling early, in rupees"),
            ],
            optionalParameters: ["tax_percent", "cancellation_fee"]
        ),
        FunctionDeclaration(
            name: "analyze_spoken_offer",
            description: "Checks an offer the user described and stages it on screen for confirmation. Returns the exact breakdown to read back.",
            parameters: [
                "offer_name": .string(description: "Short name for the offer"),
                "offer_text": .string(description: "The offer's terms as the user described them"),
            ]
        ),
        FunctionDeclaration(
            name: "confirm_save_subscription",
            description: "Saves the staged offer exactly as read back. Set user_confirmed to true only after the user clearly says yes.",
            parameters: [
                "user_confirmed": .boolean(description: "True only after the user confirmed"),
            ]
        ),
        FunctionDeclaration(
            name: "log_spoken_expense",
            description: "Saves an expense the user dictated. The first call asks for confirmation. Call again with user_confirmed true after a clear yes.",
            parameters: [
                "amount_rupees": .double(description: "Amount in rupees"),
                "category": .string(description: "One of the app's expense categories, such as Groceries"),
                "note": .string(description: "Optional note"),
                "user_confirmed": .boolean(description: "True only after the user confirmed"),
            ],
            optionalParameters: ["note"]
        ),
    ]

    /// What the user said since Meya last asked for confirmation. A save needs a yes from this text.
    func noteUserSpeech(_ text: String) {
        guard awaitingConfirmation else { return }
        userWordsSinceAsk += " " + text
    }

    /// The user tapped "Confirm & Save". A tap is a clear yes, so no spoken word is needed.
    func savePendingOfferFromTap() async {
        guard let offer = pendingOffer, !offer.isSaved else { return }
        _ = await save(offer, start: Calendar.current.startOfDay(for: .now))
    }

    func run(name: String, args: JSONObject) async -> JSONObject {
        switch name {
        case "get_spending_summary": return spendingSummary(query: Self.text(args, "query"))
        case "get_active_subscriptions": return subscriptions()
        case "get_recent_offer_scans": return recentScans()
        case "calculate_offer_cost": return calculate(args)
        case "analyze_spoken_offer": return await analyze(args)
        case "confirm_save_subscription": return await confirmSubscription(args)
        case "log_spoken_expense": return logExpense(args)
        default: return ["status": .string("unknown_tool")]
        }
    }

    private func spendingSummary(query: String?) -> JSONObject {
        guard let model else { return [:] }
        let entries = model.expenses
        if let query {
            // A specific question gets only its own answer, never the whole breakdown.
            guard let answer = SpendingQuestion.answer(query, from: entries) else {
                return ["query_status": .string("not_understood")]
            }
            return [
                "currency": .string("INR"),
                "query_label": .string(answer.detail),
                "query_paise": .number(Double(answer.total)),
                "query_expenses": .number(Double(answer.entries.count)),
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
                "paise": .number(Double(pair.value)),
                "percent": .number(percent),
            ])
        }

        return [
            "currency": .string("INR"),
            "this_week_paise": .number(Double(week?.total ?? 0)),
            "this_week_expenses": .number(Double(week?.entries.count ?? 0)),
            "last_four_weeks_paise": .number(Double(total)),
            "last_four_weeks_expenses": .number(Double(spent.count)),
            "category_share": .array(shares),
        ]
    }

    /// Only cloud-read offers go to the Live session, the same rule as recent scans.
    private func subscriptions() -> JSONObject {
        guard let model else { return [:] }
        let items: [JSONValue] = model.commitments.filter { $0.source == .cloud }.map { item in
            var entry: JSONObject = ["name": .string(item.name), "category": .string(item.category.rawValue)]
            if let schedule = item.schedule {
                entry["finished"] = .bool(schedule.isFinished)
                if let monthly = schedule.monthlyPaise { entry["monthly_paise"] = .number(Double(monthly)) }
                if let next = schedule.nextPayment() {
                    entry["next_payment_date"] = .string(LiveDayFormat.string(next.date))
                    entry["next_payment_paise"] = .number(Double(next.paise))
                }
                if let cancelBy = schedule.cancelBy { entry["cancel_by_date"] = .string(LiveDayFormat.string(cancelBy)) }
            }
            return .object(entry)
        }
        return ["subscriptions": .array(items)]
    }

    /// Only cloud scans go to the Live session, and without their titles: a title can echo the user's own text.
    private func recentScans() -> JSONObject {
        guard let model else { return [:] }
        let items: [JSONValue] = model.history
            .filter { $0.source == .cloud }
            .prefix(5)
            .map { record in
                var entry: JSONObject = ["source": .string("cloud")]
                if let total = record.cost.total { entry["total_paise"] = .number(Double(total)) }
                if let period = record.terms.billingPeriod { entry["billing"] = .string(period.rawValue) }
                return .object(entry)
            }
        return ["scans": .array(items)]
    }

    private func calculate(_ args: JSONObject) -> JSONObject {
        guard let price = Self.number(args, "price_rupees"), price.isFinite, price > 0, price <= 10_000_000,
              let months = Self.number(args, "months"), months >= 1, months <= 120, months == months.rounded() else {
            return ["status": .string("invalid_input")]
        }
        let tax = Self.number(args, "tax_percent")
        let fee = Self.number(args, "cancellation_fee")
        guard tax.map({ $0.isFinite && $0 >= 0 && $0 <= 100 }) ?? true,
              fee.map({ $0.isFinite && $0 >= 0 && $0 <= 10_000_000 }) ?? true else {
            return ["status": .string("invalid_input")]
        }
        let terms = OfferTerms(
            currency: .inr, advertisedPrice: price, billingPeriod: .monthly,
            minimumCommitmentMonths: Int(months), taxExcludedPercent: tax, cancellationFee: fee, evidence: []
        )
        let cost = Finance.commitmentCost(terms)
        var result: JSONObject = ["status": .string(cost.total == nil ? "incomplete" : "ok")]
        if let total = cost.total {
            result["total_paise"] = .number(Double(total))
            result["base_paise"] = .number(Double(cost.base))
            result["tax_paise"] = .number(Double(cost.tax))
            result["breakdown"] = .string(Finance.breakdownText(terms, cost))
        }
        if !cost.missing.isEmpty {
            result["missing"] = .array(cost.missing.map { .string($0) })
        }
        if let early = Finance.earlyCancelCost(terms, afterMonths: 1) {
            result["early_cancel_after_1_month_paise"] = .number(Double(early))
        }
        return result
    }

    private func analyze(_ args: JSONObject) async -> JSONObject {
        guard let name = Self.text(args, "offer_name"), let text = Self.text(args, "offer_text"), text.count <= 4_000 else {
            return ["status": .string("invalid_input")]
        }
        let needsReview: JSONObject = [
            "status": .string("needs_review"),
            "instruction": .string("Tell the user to type or scan this offer in TrueCost so the terms can be checked on screen."),
        ]
        guard #available(iOS 26.0, *), case .available = AppleOnDeviceExtractor.status else { return needsReview }
        let terms: OfferTerms
        do {
            terms = try await AppleOnDeviceExtractor().extract(text: text).terms
        } catch {
            return needsReview
        }
        let sanitized = TermsSanitizer.sanitize(terms, sourceText: text)
        let cost = Finance.commitmentCost(sanitized)
        let record = ScanRecord(name: name, text: text, terms: sanitized, source: .onDevice, seconds: 0)
        let breakdown = Finance.breakdownText(sanitized, cost)
        pendingOffer = PendingLiveOffer(name: name, record: record, cost: cost, breakdown: breakdown)
        // The first yes after the read-back counts, so start listening for it now.
        askForConfirmation()

        var result: JSONObject = ["status": .string("staged"), "name": .string(name)]
        if let total = cost.total { result["total_paise"] = .number(Double(total)) }
        if !breakdown.isEmpty { result["breakdown"] = .string(breakdown) }
        if !cost.missing.isEmpty { result["missing"] = .array(cost.missing.map { .string($0) }) }
        result["instruction"] = .string("Read the breakdown aloud, then ask whether to save it as a subscription.")
        return result
    }

    /// The subscription saves exactly the offer that was read back. The model can't change its name or date.
    private func confirmSubscription(_ args: JSONObject) async -> JSONObject {
        guard let offer = pendingOffer, !offer.isSaved else { return ["status": .string("no_pending_offer")] }
        guard offer.cost.total != nil else {
            return ["status": .string("incomplete"), "missing": .array(offer.cost.missing.map { .string($0) })]
        }
        guard Self.flag(args, "user_confirmed"), userAffirmed() else {
            askForConfirmation()
            return [
                "status": .string("awaiting_confirmation"),
                "instruction": .string("Ask the user to confirm saving this subscription out loud."),
            ]
        }
        return await save(offer, start: Calendar.current.startOfDay(for: .now))
    }

    private func save(_ offer: PendingLiveOffer, start: Date) async -> JSONObject {
        guard let model else { return [:] }
        guard offer.cost.total != nil else {
            return ["status": .string("incomplete"), "missing": .array(offer.cost.missing.map { .string($0) })]
        }
        guard !model.isTracking(offer.record) else {
            // Already saved: leave the existing record and its reminder setting untouched.
            pendingOffer?.isSaved = true
            awaitingConfirmation = false
            return ["status": .string("already_saved"), "name": .string(offer.name)]
        }
        model.track(offer.record, name: offer.name, startDate: start)
        guard let index = model.commitments.lastIndex(where: { $0.text == offer.record.text && $0.terms == offer.record.terms }) else {
            return ["status": .string("save_failed")]
        }
        model.commitments[index].remindersOn = true
        let saved = model.commitments[index]
        // Mark the offer saved before waiting, so a newer offer staged meanwhile isn't marked by mistake.
        if pendingOffer?.record.text == offer.record.text && pendingOffer?.record.terms == offer.record.terms {
            pendingOffer?.isSaved = true
        }
        awaitingConfirmation = false
        await ReminderScheduler.schedule(saved)
        return ["status": .string("saved"), "name": .string(offer.name)]
    }

    /// Stages the expense on the first call. A confirmed call saves only the staged amount, category and note.
    /// If the model changed any of them, the change is read back again instead of saved.
    private func logExpense(_ args: JSONObject) -> JSONObject {
        guard let model else { return [:] }
        guard let amount = Self.number(args, "amount_rupees"), amount.isFinite, amount > 0, amount <= 1_000_000_000 else {
            return ["status": .string("invalid_input")]
        }
        let paise = Int((amount * 100).rounded())
        let category = Self.category(Self.text(args, "category")) ?? .other
        let note = Self.text(args, "note") ?? ""
        let requested = StagedExpense(paise: paise, category: category, note: note,
                                      summary: "\(Money.format(paise)) for \(category.rawValue)")
        let confirmed = Self.flag(args, "user_confirmed")
        guard confirmed, stagedExpense == requested, userAffirmed(), let staged = stagedExpense else {
            if stagedExpense != requested { stagedExpense = requested }
            askForConfirmation()
            return [
                "status": .string("awaiting_confirmation"),
                "summary": .string(requested.summary),
                "instruction": .string("Read this back and ask the user to confirm."),
            ]
        }
        do {
            try model.saveExpense(Expense(amountPaise: staged.paise, category: staged.category, date: .now, note: staged.note))
        } catch {
            return ["status": .string("save_failed")]
        }
        stagedExpense = nil
        awaitingConfirmation = false
        return ["status": .string("saved"), "summary": .string(staged.summary)]
    }

    private func askForConfirmation() {
        awaitingConfirmation = true
        userWordsSinceAsk = ""
    }

    /// A yes counts only when the user said one and nothing negating it, such as "don't save it".
    private func userAffirmed() -> Bool {
        guard awaitingConfirmation else { return false }
        let words = userWordsSinceAsk.lowercased()
            .components(separatedBy: CharacterSet.whitespacesAndNewlines.union(.punctuationCharacters))
        if words.contains(where: { Self.negations.contains($0) }) { return false }
        return words.contains { Self.affirmations.contains($0) }
    }

    private static let affirmations: Set<String> = [
        "yes", "yeah", "yep", "yup", "confirm", "confirmed", "sure", "ok", "okay", "correct", "save",
        "haan", "ha", "avunu", "sare", "hauda", "ஆம்", "ஆமா", "సరే", "అవును", "हाँ", "हां", "ठीक", "ಹೌದು", "ಸರಿ",
    ]

    private static let negations: Set<String> = [
        "no", "not", "dont", "don't", "never", "cancel", "stop", "wait", "nahi", "vendam", "illa", "kadu", "లేదు", "వద్దు",
        "नहीं", "ना", "இல்லை", "வேண்டாம்", "ಇಲ್ಲ", "ಬೇಡ",
    ]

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
