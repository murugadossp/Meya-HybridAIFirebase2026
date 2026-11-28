import SwiftUI

struct AuditResultsView: View {
    let result: AuditResult
    let documentName: String
    let offer: ScanRecord?
    @Environment(AppModel.self) private var model
    @State private var showTrack = false
    @State private var saved = false
    @State private var playback = ReadAloudPlayback()
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                HStack(spacing: 12) {
                    RoundIconButton(systemImage: "chevron.left", label: "Back", size: 44) { dismiss() }
                    ScreenHeader(title: "Audit results") { SourceBadge(kind: result.source.badge) }
                }

                HeroCard {
                    VStack(alignment: .leading, spacing: 4) {
                        Text("\(documentName) · \(result.pageCount) page\(result.pageCount == 1 ? "" : "s")")
                            .font(.inter(13, relativeTo: .footnote)).foregroundStyle(.tcGrey).lineLimit(1)
                        Text(headline).font(.display(30, relativeTo: .title)).tracking(-0.6)
                        Text(offer.map { "Compared against the “\($0.name)” offer you scanned" } ?? "No scanned offer to compare with")
                            .font(.inter(13, relativeTo: .footnote)).foregroundStyle(.tcGrey)
                    }
                }

                ReadAloudControls(
                    script: SpeechScriptBuilder.forAuditResults(findingCount: result.findings.count, language: MeyaVoicePreferences.language),
                    isDictating: false, playback: playback, allowsCloud: result.source == .cloud)

                if !result.conflicts.isEmpty { conflictCard }

                if result.findings.isEmpty {
                    Text("No prices, fees, renewal or commitment terms were found in this document.")
                        .font(.inter(14, relativeTo: .subheadline)).foregroundStyle(.tcGrey).tcCard()
                }

                ForEach(result.findings) { finding in
                    FindingCard(borderColor: finding.isNewInformation ? .tcAmber : nil) {
                        HStack(alignment: .top) {
                            Text(finding.title).font(.inter(16, weight: .medium))
                            Spacer(minLength: 8)
                            if let page = finding.page {
                                Text("Page \(page)").font(.inter(11, relativeTo: .caption2)).foregroundStyle(.tcGrey)
                            }
                        }
                        comparisonLabel(finding.comparison)
                        Text(finding.detail).font(.inter(13, relativeTo: .footnote)).foregroundStyle(.tcGrey)
                        if !finding.quote.isEmpty { QuoteBlock(highlight: finding.quote) }
                    }
                }

                if let offer, offer.cost.total != nil && !result.findings.isEmpty {
                    saveButton(offer)
                }

                MetaNote(text: result.source == .onDevice
                    ? "Read on this phone by Apple Foundation Models · \(result.chunkCount) part\(result.chunkCount == 1 ? "" : "s") · nothing was sent"
                    : "Analysed in the cloud by Gemini · via Firebase AI Logic · sent with your approval")
                    .padding(.top, 8)
            }
            .padding(.horizontal, TCMetric.screenPadding)
            .padding(.vertical, 12)
        }
        .tcScreen()
        .toolbar(.hidden, for: .navigationBar)
        .toolbar(.hidden, for: .tabBar)
        .sheet(isPresented: $showTrack) {
            if let offer {
                TrackSheet(record: offer) { name, date, paid in
                    model.track(offer, name: name, startDate: date, confirmedPayments: paid)
                    showTrack = false
                    if let id = trackedID(offer) { saveAudit(to: id) }
                }
            }
        }
    }

    private func trackedID(_ offer: ScanRecord) -> UUID? {
        model.commitments.first { $0.text == offer.text && $0.terms == offer.terms }?.id
    }

    private func saveButton(_ offer: ScanRecord) -> some View {
        Button(saved ? "View subscription" : "Save audit to subscription", systemImage: saved ? "checkmark" : "tray.and.arrow.down") {
            if saved {
                model.selectedTab = .commitments
            } else if let id = trackedID(offer) {
                saveAudit(to: id)
            } else {
                showTrack = true
            }
        }
        .buttonStyle(.tcPrimary)
    }

    private func saveAudit(to id: UUID) {
        let evidence = result.findings.compactMap { finding -> CommitmentAudit.Evidence? in
            guard let page = finding.page, !finding.quote.isEmpty else { return nil }
            return CommitmentAudit.Evidence(title: finding.title, quote: finding.quote, page: page)
        }
        let audit = CommitmentAudit(documentName: documentName, source: result.source, notice: result.renewalNotice, findings: evidence)
        Task {
            await model.attachAudit(audit, to: id)
            saved = true
        }
    }

    private var headline: String {
        if offer == nil { return "\(result.findings.count) term\(result.findings.count == 1 ? "" : "s") found" }
        let n = result.newCount
        return n == 0 ? "Nothing new in the contract" : "\(n) term\(n == 1 ? "" : "s") not in the ad"
    }

    private var conflictCard: some View {
        VStack(alignment: .leading, spacing: 6) {
            Text("⚠ The contract disagrees with itself")
                .font(.inter(14, weight: .semibold, relativeTo: .subheadline)).foregroundStyle(.tcAmber)
            Text("Different parts give different values for: \(result.conflicts.map(label).joined(separator: ", ")). The first one found is shown. Check the contract before relying on it.")
                .font(.inter(13, relativeTo: .footnote)).foregroundStyle(.tcGrey)
        }
        .tcWarnCard()
    }

    private func label(_ field: TermField) -> String {
        switch field {
        case .currency: "currency"
        case .advertisedPrice: "price"
        case .billingPeriod: "billing period"
        case .minimumCommitmentMonths: "commitment length"
        case .introPrice: "intro price"
        case .introMonths: "intro period"
        case .taxExcludedPercent: "tax"
        case .cancellationFee: "cancellation fee"
        case .autoRenews: "renewal"
        }
    }

    @ViewBuilder
    private func comparisonLabel(_ comparison: AdComparison) -> some View {
        switch comparison {
        case .notInAd: StatusLabel(text: "Not in the ad", kind: .question)
        case .differs(let adSaid): StatusLabel(text: "Ad said: \(adSaid)", kind: .question)
        case .matchesAd: StatusLabel(text: "Matches the ad")
        case .noAd: EmptyView()
        }
    }
}
