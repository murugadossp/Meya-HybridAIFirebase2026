import SwiftUI

enum ScanRoute: Hashable {
    case input(start: InputStart)
    case scanning(text: String)
    case confirm, reveal, evidence
    case fallback(text: String, reason: OnDeviceStatus.Reason?)
}

struct HomeView: View {
    @Environment(AppModel.self) private var model
    @State private var path: [ScanRoute] = []

    var body: some View {
        NavigationStack(path: $path) {
            ScrollView {
                VStack(spacing: 12) {
                    ScreenHeader(title: "TrueCost", subtitle: "Know the real price before you pay", titleSize: 24) {
                        SourceBadge(kind: model.mode.badge)
                    }

                    ScanArt()
                        .frame(height: 190)

                    if let last = model.history.first {
                        lastReveal(last)
                            .padding(.top, -34)
                    }

                    HStack {
                        Text("Recently scanned").font(.inter(15, relativeTo: .subheadline))
                        Spacer()
                        Text("\(model.history.count) offer\(model.history.count == 1 ? "" : "s")")
                            .font(.inter(11, relativeTo: .caption2)).foregroundStyle(.tcGrey)
                    }

                    VStack(spacing: 8) {
                        ForEach(model.history) { record in
                            Button {
                                model.session.load(record)
                                path.append(.reveal)
                            } label: { ScanRow(record: record) }
                                .buttonStyle(.plain)
                                .contextMenu {
                                    Button("Delete", systemImage: "trash", role: .destructive) {
                                        model.history.removeAll { $0.id == record.id }
                                    }
                                }
                        }
                    }
                }
                .padding(.horizontal, TCMetric.screenPadding)
                .padding(.top, 8)
                .padding(.bottom, 24)
            }
            .tcScreen()
            .toolbar(.hidden, for: .navigationBar)
            .navigationDestination(for: ScanRoute.self, destination: destination)
            .onAppear {
                if model.pendingScan {
                    model.pendingScan = false
                    path.append(.input(start: .none))
                }
            }
        }
    }

    private func lastReveal(_ record: ScanRecord) -> some View {
        let hidden = hiddenCount(record)
        return HeroCard(trend: hidden > 0 ? "\(hidden) hidden" : nil) {
            VStack(alignment: .leading, spacing: 2) {
                Text("Last reveal · \(record.name)")
                    .font(.inter(13, relativeTo: .footnote)).foregroundStyle(.tcGrey)
                    .lineLimit(1)
                if let total = record.cost.total {
                    AmountText(Money.format(total, wholeRupees: true), size: 38)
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
                    RoundIconButton(systemImage: "photo", label: "Import screenshot") { path.append(.input(start: .photo)) }
                    RoundIconButton(systemImage: "doc.on.clipboard", label: "Paste text") { path.append(.input(start: .paste)) }
                    Button("+ Scan offer") { path.append(.input(start: .none)) }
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

    private func submit(_ text: String) {
        if model.mode == .private && !model.useDebugAnswers {
            if model.simulateUnsupportedDevice {
                path.append(.fallback(text: text, reason: .deviceNotEligible))
                return
            }
            if case .unavailable(let reason) = OfferReader.onDeviceStatus {
                path.append(.fallback(text: text, reason: reason))
                return
            }
        }
        path.append(.scanning(text: text))
    }

    private func finished(_ result: ExtractionResult, text: String) {
        model.session.load(result, text: text)
        model.history.insert(model.session.record, at: 0)
        path = [model.session.questions.isEmpty ? .reveal : .confirm]
    }

    @ViewBuilder
    private func destination(for route: ScanRoute) -> some View {
        switch route {
        case .input(let start):
            OfferInputView(start: start, onSubmit: submit)
        case .scanning(let text):
            ScanningView(
                text: text,
                onClose: { path.removeAll() },
                onFinished: { finished($0, text: text) },
                onUnavailable: { reason in path = [.fallback(text: text, reason: reason)] }
            )
        case .confirm:
            ConfirmDetailsView(onContinue: {
                // Keep the saved copy in step with what the user confirmed.
                if !model.history.isEmpty { model.history[0].terms = model.session.terms }
                path.append(.reveal)
            })
        case .reveal:
            RevealView(onShowEvidence: { path.append(.evidence) })
        case .evidence:
            EvidenceView()
        case .fallback(let text, let reason):
            NoOnDeviceAIView(
                reason: reason,
                onSmartScan: {
                    model.mode = .smart
                    path = [.scanning(text: text)]
                },
                onBack: { path.removeAll() }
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
                Text(record.cost.total.map { Money.format($0, wholeRupees: true) } ?? "Needs input")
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
