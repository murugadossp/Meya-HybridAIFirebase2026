import SwiftUI

@Observable
final class AppModel {
    var mode: ScanMode
    var defaultMode: ScanMode {
        didSet { UserDefaults.standard.set(defaultMode.rawValue, forKey: Self.defaultModeKey) }
    }
    var cloudAllowed: Bool {
        didSet {
            UserDefaults.standard.set(cloudAllowed, forKey: Self.cloudAllowedKey)
            if !cloudAllowed {
                defaultMode = .private
                mode = .private
            }
        }
    }
    var availableModes: [ScanMode] { cloudAllowed ? ScanMode.allCases : [.private] }
    /// Preview switch for the "No on-device AI" screen.
    var simulateUnsupportedDevice = false
    /// Set by the welcome screen so Home starts a scan straight away.
    var pendingScan = false
    var selectedTab: AppTab = .home
    /// Debug builds only: answer from built-in examples instead of the AI, for simulators without Apple Intelligence.
    var useDebugAnswers = false

    /// The scan being read, confirmed and revealed.
    var session = ScanSession()
    private(set) var expenses: [Expense]

    private static let defaultModeKey = "meya.defaultScanMode"
    private static let cloudAllowedKey = "meya.cloudAllowed"
    private static let expenseStore = LocalStore<Expense>(filename: "expenses.json")

    /// Finished scans, newest first. Saved on the phone.
    var history: [ScanRecord] {
        didSet { Self.historyStore.save(history) }
    }

    /// Offers the user is keeping an eye on.
    var commitments: [TrackedCommitment] {
        didSet { Self.commitmentStore.save(commitments) }
    }

    private static let historyStore = LocalStore<ScanRecord>(filename: "history.json")
    private static let commitmentStore = LocalStore<TrackedCommitment>(filename: "commitments.json")

    init() {
        let allowed = UserDefaults.standard.object(forKey: Self.cloudAllowedKey) as? Bool ?? true
        let storedMode = UserDefaults.standard.string(forKey: Self.defaultModeKey).flatMap(ScanMode.init(rawValue:)) ?? .private
        cloudAllowed = allowed
        defaultMode = allowed ? storedMode : .private
        mode = allowed ? storedMode : .private
        expenses = Self.expenseStore.load() ?? []
        history = Self.historyStore.load() ?? [.fitZoneSample]
        commitments = Self.commitmentStore.load() ?? []
    }

    /// The Talk to Meya session while its sheet is open. Owned here, so views only observe it.
    var liveTalk: MeyaLiveVoiceAgent?

    /// Live Talk sends audio to Gemini, so it needs cloud AI and Gemini voice both on, and the app's Gemini config.
    var liveTalkAllowed: Bool {
        cloudAllowed && MeyaVoicePreferences.allowCloudVoice && CloudConfig.isConfigured
    }

    @MainActor func startLiveTalk() {
        guard liveTalk == nil else { return }
        liveTalk = MeyaLiveVoiceAgent(model: self)
    }

    @MainActor func endLiveTalk() {
        liveTalk?.end()
        liveTalk = nil
    }

    func track(_ record: ScanRecord, name: String, startDate: Date, confirmedPayments: Int? = nil) {
        guard !isTracking(record) else { return }
        commitments.append(TrackedCommitment(name: name, record: record, startDate: Calendar.current.startOfDay(for: startDate),
                                             confirmedPayments: confirmedPayments))
    }

    func attachAudit(_ audit: CommitmentAudit, to id: UUID) async {
        guard let index = commitments.firstIndex(where: { $0.id == id }) else { return }
        commitments[index].audit = audit
        commitments[index].confirmedExpiry = nil
        await ReminderScheduler.schedule(commitments[index])
    }

    func saveExpense(_ expense: Expense) throws {
        var updated = expenses.filter { $0.id != expense.id }
        updated.insert(expense, at: 0)
        try Self.expenseStore.write(updated)
        expenses = updated
    }

    func deleteExpense(id: UUID) throws {
        let updated = expenses.filter { $0.id != id }
        try Self.expenseStore.write(updated)
        expenses = updated
    }

    func deleteAllData() async throws {
        try Self.expenseStore.write([])
        expenses = []
        for item in commitments { await ReminderScheduler.cancel(item) }
        commitments = []
        history = []
        session = ScanSession()
    }

    func isTracking(_ record: ScanRecord) -> Bool {
        commitments.contains { $0.text == record.text && $0.terms == record.terms }
    }
}

enum AppTab: Hashable {
    case home, activity, commitments, settings
}

extension ScanRecord {
    /// A built-in example so the app is never empty. Its terms pass through the same checks as a real scan.
    static let fitZoneSample: ScanRecord = {
        let text = "₹999/month. Start your fitness journey today. Membership requires a minimum commitment of 12 months. Prices are exclusive of 18% GST. Cancellation before the end of the commitment attracts an additional ₹2,000 fee. Plan may be renewed on expiry."
        let raw = OfferTerms(
            currency: .inr, advertisedPrice: 999, billingPeriod: .monthly, minimumCommitmentMonths: 12,
            taxExcludedPercent: 18, cancellationFee: 2000,
            evidence: [
                TermEvidence(field: "currency", quote: "₹999/month"),
                TermEvidence(field: "advertised_price", quote: "₹999/month"),
                TermEvidence(field: "billing_period", quote: "₹999/month"),
                TermEvidence(field: "minimum_commitment_months", quote: "minimum commitment of 12 months"),
                TermEvidence(field: "tax_excluded_percent", quote: "Prices are exclusive of 18% GST"),
                TermEvidence(field: "cancellation_fee", quote: "additional ₹2,000 fee"),
            ]
        )
        return ScanRecord(name: "FitZone Gym", text: text, terms: TermsSanitizer.sanitize(raw, sourceText: text), source: .onDevice, seconds: 0)
    }()
}
