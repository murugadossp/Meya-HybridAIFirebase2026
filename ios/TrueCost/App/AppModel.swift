import SwiftUI

@Observable
final class AppModel {
    var mode: ScanMode = .private
    /// Preview switch for the "No on-device AI" screen.
    var simulateUnsupportedDevice = false
    /// Set by the welcome screen so Home starts a scan straight away.
    var pendingScan = false
    var selectedTab: AppTab = .home
    /// Debug builds only: answer from built-in examples instead of the AI, for simulators without Apple Intelligence.
    var useDebugAnswers = false

    /// The scan being read, confirmed and revealed.
    var session = ScanSession()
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
        history = Self.historyStore.load() ?? [.fitZoneSample]
        commitments = Self.commitmentStore.load() ?? []
    }

    func track(_ record: ScanRecord, name: String, startDate: Date) {
        commitments.append(TrackedCommitment(name: name, record: record, startDate: startDate))
    }

    /// Removes every saved scan and tracked commitment, and their reminders. Nothing else is kept anywhere.
    func deleteAllData() async {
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
    case commitments, home, audit, settings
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
