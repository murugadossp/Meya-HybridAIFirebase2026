import SwiftUI

enum ScanRoute: Hashable {
    case scanning, confirm, reveal, evidence, fallback
}

struct HomeView: View {
    @Environment(AppModel.self) private var model
    @State private var path: [ScanRoute] = []
    @State private var filter = "All"

    private let scans = RecentScan.samples

    var body: some View {
        NavigationStack(path: $path) {
            ScrollView {
                VStack(spacing: 12) {
                    ScreenHeader(title: "TrueCost", subtitle: "Know the real price before you pay", titleSize: 24) {
                        SourceBadge(kind: model.mode.badge)
                    }

                    ScanArt()
                        .frame(height: 190)

                    lastReveal
                        .padding(.top, -34)

                    FilterTabs(items: filterItems, counts: counts, selection: $filter)

                    HStack {
                        Text("Recently scanned").font(.inter(15, relativeTo: .subheadline))
                        Spacer()
                        Text("Sample offers").font(.inter(11, relativeTo: .caption2)).foregroundStyle(.tcGrey)
                    }

                    VStack(spacing: 8) {
                        ForEach(visibleScans) { scan in
                            if scan.opensReveal {
                                Button { path.append(.reveal) } label: { ScanRow(scan: scan) }
                                    .buttonStyle(.plain)
                            } else {
                                ScanRow(scan: scan)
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
                    startScan()
                }
            }
        }
    }

    private var lastReveal: some View {
        HeroCard(trend: "2 hidden") {
            VStack(alignment: .leading, spacing: 2) {
                Text("Last reveal · FitZone Gym")
                    .font(.inter(13, relativeTo: .footnote)).foregroundStyle(.tcGrey)
                AmountText(Money.format(model.offer.totalPaise, wholeRupees: true), size: 38)
                    .padding(.top, 2)
                (Text("₹999/month").strikethrough() + Text(" · 12-month lock-in"))
                    .font(.inter(13, relativeTo: .footnote)).foregroundStyle(.tcGrey)
                HStack(spacing: 12) {
                    RoundIconButton(systemImage: "photo", label: "Import screenshot", action: startScan)
                    RoundIconButton(systemImage: "doc.on.clipboard", label: "Paste text", action: startScan)
                    Button("+ Scan offer", action: startScan)
                        .buttonStyle(.tcPrimary)
                }
                .padding(.top, 16)
            }
        }
        .zIndex(1)
    }

    private var filterItems: [String] {
        var seen: [String] = []
        for category in scans.map(\.category) where !seen.contains(category) { seen.append(category) }
        return ["All"] + seen
    }

    private var counts: [String: Int] {
        var result = ["All": scans.count]
        for scan in scans { result[scan.category, default: 0] += 1 }
        return result
    }

    private var visibleScans: [RecentScan] {
        filter == "All" ? scans : scans.filter { $0.category == filter }
    }

    private func startScan() {
        let unsupported = model.simulateUnsupportedDevice && model.mode == .private
        path.append(unsupported ? .fallback : .scanning)
    }

    @ViewBuilder
    private func destination(for route: ScanRoute) -> some View {
        switch route {
        case .scanning:
            ScanningView(onClose: { path.removeAll() }, onFinished: { path = [.confirm] })
        case .confirm:
            ConfirmDetailsView(onContinue: { path.append(.reveal) })
        case .reveal:
            RevealView(onShowEvidence: { path.append(.evidence) })
        case .evidence:
            EvidenceView()
        case .fallback:
            NoOnDeviceAIView(
                onSmartScan: {
                    model.mode = .smart
                    path = [.scanning]
                },
                onBack: { path.removeAll() }
            )
        }
    }
}

private struct ScanRow: View {
    let scan: RecentScan

    var body: some View {
        HStack(spacing: 14) {
            IconCircle(systemImage: scan.symbol)
            VStack(alignment: .leading, spacing: 2) {
                Text(scan.name).font(.inter(15, relativeTo: .subheadline))
                Text(scan.advertised).font(.inter(11, relativeTo: .caption2)).foregroundStyle(.tcGrey)
            }
            Spacer(minLength: 8)
            VStack(alignment: .trailing, spacing: 2) {
                Text(Money.format(scan.totalPaise, wholeRupees: true))
                    .font(.inter(15, relativeTo: .subheadline)).monospacedDigit()
                Text("\(scan.hiddenCount) hidden")
                    .font(.inter(11, relativeTo: .caption2)).foregroundStyle(.tcAmber)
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
