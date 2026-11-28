import SwiftUI

enum ScanRoute: Hashable {
    case trueCost, insights
    case audit(UUID?)
    case input(start: InputStart)
    case scanning(text: String, reviewAll: Bool)
    case confirm(reviewAll: Bool)
    case edit, reveal, evidence
    case fallback(text: String, reviewAll: Bool, reason: OnDeviceStatus.Reason?)
}

struct HomeView: View {
    @Environment(AppModel.self) private var model
    @State private var path: [ScanRoute] = []

    var body: some View {
        NavigationStack(path: $path) {
            MeyaHomeView(path: $path)
                .navigationDestination(for: ScanRoute.self, destination: destination)
        }
        .onAppear(perform: openPendingScan)
        .onChange(of: model.pendingScan) { _, requested in
            if requested { openPendingScan() }
        }
    }

    private var trueCostHome: some View {
        ScrollView {
            VStack(spacing: 12) {
                HStack(spacing: 12) {
                    RoundIconButton(systemImage: "chevron.left", label: "Back to Meya", size: 44) { path.removeAll() }
                    ScreenHeader(title: "TrueCost", subtitle: "Know the real price before you pay", titleSize: 26) { EmptyView() }
                }

                ScanArt().frame(height: 154)

                if let last = model.history.first {
                    lastReveal(last).padding(.top, -12)
                } else {
                    Button("Scan an offer", systemImage: "viewfinder") { openInput(.none) }
                        .buttonStyle(.tcPrimary)
                }

                Button("Audit a contract PDF", systemImage: "doc.text.magnifyingglass") { path.append(.audit(nil)) }
                    .buttonStyle(.tcGhost)

                HStack {
                    Text("Recently scanned").font(.headline)
                    Spacer()
                    Text("\(model.history.count) offer\(model.history.count == 1 ? "" : "s")")
                        .font(.footnote).foregroundStyle(.tcGrey)
                }
                .accessibilityAddTraits(.isHeader)

                if model.history.isEmpty {
                    Text("Offers you read will appear here.").foregroundStyle(.tcGrey)
                        .tcCard(radius: TCMetric.rowRadius, padding: 16)
                }

                ForEach(model.history) { record in
                    Button { open(record) } label: { ScanRow(record: record) }
                        .buttonStyle(.plain)
                        .contextMenu {
                            Button("Delete", systemImage: "trash", role: .destructive) {
                                model.history.removeAll { $0.id == record.id }
                            }
                        }
                }
            }
            .meyaPage()
        }
        .tcScreen()
        .toolbar(.hidden, for: .navigationBar)
    }

    private func openPendingScan() {
        guard model.pendingScan else { return }
        model.pendingScan = false
        model.mode = model.defaultMode
        path = [.trueCost, .input(start: .none)]
    }

    private func openInput(_ start: InputStart) {
        model.mode = model.defaultMode
        path.append(.input(start: start))
    }

    private func open(_ record: ScanRecord) {
        model.session.load(record)
        path.append(.reveal)
    }

    private func lastReveal(_ record: ScanRecord) -> some View {
        let hidden = hiddenCount(record)
        return HeroCard(trend: hidden > 0 ? "\(hidden) hidden" : nil) {
            VStack(alignment: .leading, spacing: 2) {
                Button { open(record) } label: {
                    Label("Last reveal · \(record.name)", systemImage: "chevron.right")
                        .font(.inter(13, relativeTo: .footnote))
                        .foregroundStyle(.tcGrey)
                }
                .buttonStyle(.plain)
                if let total = record.cost.total {
                    AmountText(Money.format(total), size: 38)
                        .padding(.top, 2)
                } else {
                    Text("Total needs your input")
                        .font(.display(22, relativeTo: .title3)).foregroundStyle(.tcAmber)
                        .padding(.vertical, 8)
                }
                (Text(record.terms.advertisedPrice.map { ScanSession.priceText(record.terms, $0) } ?? "Price not stated").strikethrough()
                 + Text(record.terms.minimumCommitmentMonths.map { " · \($0)-month lock-in" } ?? ""))
                    .font(.inter(13, relativeTo: .footnote)).foregroundStyle(.tcGrey)
                HStack(spacing: 12) {
                    RoundIconButton(systemImage: "photo", label: "Import screenshot") { openInput(.photo) }
                    RoundIconButton(systemImage: "doc.on.clipboard", label: "Paste text") { openInput(.paste) }
                    Button("+ Scan offer") { openInput(.none) }
                        .buttonStyle(.tcPrimary)
                }
                .padding(.top, 16)
            }
        }
        .zIndex(1)
    }

    private func hiddenCount(_ record: ScanRecord) -> Int {
        let session = ScanSession()
        session.terms = record.terms
        return session.hiddenCosts.count
    }

    // MARK: Flow

    private func submit(_ text: String, reviewAll: Bool) {
        if model.mode == .private && !model.useDebugAnswers {
            if model.simulateUnsupportedDevice {
                path.append(.fallback(text: text, reviewAll: reviewAll, reason: .deviceNotEligible))
                return
            }
            if case .unavailable(let reason) = OfferReader.onDeviceStatus {
                path.append(.fallback(text: text, reviewAll: reviewAll, reason: reason))
                return
            }
        }
        path.append(.scanning(text: text, reviewAll: reviewAll))
    }

    private func finished(_ result: ExtractionResult, text: String, reviewAll: Bool) {
        model.session.load(result, text: text)
        if !reviewAll && model.session.questions.isEmpty {
            model.history.insert(model.session.record, at: 0)
            path = [.trueCost, .reveal]
        } else {
            path = [.trueCost, .confirm(reviewAll: reviewAll)]
        }
    }

    private func update(_ terms: OfferTerms) {
        model.session.terms = terms
        if let index = model.history.firstIndex(where: { $0.id == model.session.id }) {
            model.history[index].terms = terms
        } else {
            model.history.insert(model.session.record, at: 0)
        }
    }

    private func confirm(_ terms: OfferTerms) {
        update(terms)
        path = [.trueCost, .reveal]
    }

    @ViewBuilder
    private func destination(for route: ScanRoute) -> some View {
        switch route {
        case .trueCost:
            trueCostHome
        case .insights:
            InsightsView()
        case .audit(let id):
            DeepAuditView(compareID: id)
        case .input(let start):
            OfferInputView(start: start, onSubmit: submit)
        case .scanning(let text, let reviewAll):
            ScanningView(
                text: text,
                onClose: { path = [.trueCost] },
                onFinished: { finished($0, text: text, reviewAll: reviewAll) },
                onUnavailable: { reason in path = [.trueCost, .fallback(text: text, reviewAll: reviewAll, reason: reason)] }
            )
        case .confirm(let reviewAll):
            ConfirmDetailsView(reviewAll: reviewAll, onContinue: confirm)
        case .edit:
            ConfirmDetailsView(isEditing: true, onContinue: confirm)
        case .reveal:
            RevealView(
                onShowEvidence: { path.append(.evidence) },
                onEdit: { path.append(.edit) },
                onAudit: { path.append(.audit(model.session.id)) },
                onUpdateTerms: update
            )
        case .evidence:
            EvidenceView()
        case .fallback(let text, let reviewAll, let reason):
            NoOnDeviceAIView(
                reason: reason,
                cloudAllowed: model.cloudAllowed,
                onSmartScan: {
                    model.mode = .smart
                    path = [.trueCost, .scanning(text: text, reviewAll: reviewAll)]
                },
                onBack: { path = [.trueCost] }
            )
        }
    }
}

private struct ScanRow: View {
    let record: ScanRecord

    var body: some View {
        let session: ScanSession = {
            let s = ScanSession(); s.terms = record.terms; return s
        }()
        HStack(spacing: 14) {
            IconCircle(systemImage: "doc.text")
            VStack(alignment: .leading, spacing: 2) {
                Text(record.name).font(.inter(15, relativeTo: .subheadline)).lineLimit(1)
                Text(record.advertisedText).font(.inter(11, relativeTo: .caption2)).foregroundStyle(.tcGrey)
            }
            Spacer(minLength: 8)
            VStack(alignment: .trailing, spacing: 2) {
                Text(record.cost.total.map { Money.format($0) } ?? "Needs input")
                    .font(.inter(15, relativeTo: .subheadline)).monospacedDigit()
                if !session.hiddenCosts.isEmpty {
                    Text("\(session.hiddenCosts.count) hidden")
                        .font(.inter(11, relativeTo: .caption2)).foregroundStyle(.tcAmber)
                }
            }
        }
        .tcSubRow()
        .accessibilityElement(children: .combine)
    }
}

/// The tilted document with the scan line and corner marks.
private struct ScanArt: View {
    var body: some View {
        ZStack {
            VStack(alignment: .leading, spacing: 9) {
                Text("₹999/mo").font(.display(15, relativeTo: .subheadline)).foregroundStyle(.tcWhite)
                line(0.9); line(0.75); line(0.7, amber: true); line(0.85); line(0.55, amber: true); line(0.6)
                Spacer(minLength: 0)
            }
            .padding(.horizontal, 14).padding(.vertical, 16)
            .frame(width: 150, height: 170)
            .background(
                LinearGradient(colors: [Color(hex: 0x3A3C3D), Color(hex: 0x1E1F20)], startPoint: .topLeading, endPoint: .bottomTrailing),
                in: RoundedRectangle(cornerRadius: 18, style: .continuous)
            )
            .overlay(RoundedRectangle(cornerRadius: 18, style: .continuous).strokeBorder(Color(hex: 0x4A4C4D)))
            .rotationEffect(.degrees(-8))
            .shadow(color: .black.opacity(0.6), radius: 20, y: 18)

            ViewfinderCorners()
                .stroke(Color.tcLime, style: StrokeStyle(lineWidth: 3, lineCap: .round, lineJoin: .round))
                .frame(width: 200, height: 184)

            ScanLine()

            Image(systemName: "arrow.up.right")
                .font(.system(size: 20, weight: .semibold))
                .frame(width: 54, height: 54)
                .background(
                    LinearGradient(colors: [Color(hex: 0x4A4C4D), Color(hex: 0x1B1C1D)], startPoint: .topLeading, endPoint: .bottomTrailing),
                    in: Circle()
                )
                .overlay(Circle().strokeBorder(Color(hex: 0x5A5C5D)))
                .shadow(color: .black.opacity(0.5), radius: 12, y: 10)
                .offset(x: 100, y: -62)
        }
        .frame(maxWidth: .infinity)
        .accessibilityHidden(true)
    }

    private func line(_ fraction: CGFloat, amber: Bool = false) -> some View {
        GeometryReader { proxy in
            Capsule()
                .fill(amber ? Color.tcAmber : Color(hex: 0x5B5E5C))
                .frame(width: proxy.size.width * fraction, height: 7)
        }
        .frame(height: 7)
    }
}
