import SwiftUI

// MARK: - Badges and labels

enum BadgeKind {
    case onDevice, onDeviceOffline, cloud, unavailable

    var title: String {
        switch self {
        case .onDevice: "● On-device"
        case .onDeviceOffline: "● On-device · offline"
        case .cloud: "☁ Cloud"
        case .unavailable: "○ On-device unavailable"
        }
    }

    var isLime: Bool { self == .onDevice || self == .onDeviceOffline }
}

struct SourceBadge: View {
    let kind: BadgeKind

    var body: some View {
        Text(kind.title)
            .font(.inter(12, weight: .semibold, relativeTo: .caption))
            .foregroundStyle(kind.isLime ? Color.tcBlack : Color.tcWhite)
            .padding(.horizontal, 12)
            .padding(.vertical, 6)
            .background(kind.isLime ? Color.tcLime : Color.tcChar2, in: Capsule())
    }
}

struct StatusLabel: View {
    enum Kind { case matched, question }

    let text: String
    var kind: Kind = .matched

    var body: some View {
        Text(text)
            .font(.inter(11, weight: .semibold, relativeTo: .caption2))
            .foregroundStyle(kind == .matched ? Color.tcLime : Color.tcAmber)
            .padding(.horizontal, 9)
            .padding(.vertical, 4)
            .background((kind == .matched ? Color.tcLime : Color.tcAmber).opacity(0.14), in: Capsule())
            .fixedSize()
    }
}

struct MetaNote: View {
    var systemImage: String?
    let text: String

    var body: some View {
        HStack(spacing: 6) {
            if let systemImage {
                Image(systemName: systemImage).imageScale(.small)
            }
            Text(text)
        }
        .font(.inter(11, relativeTo: .caption2))
        .foregroundStyle(.tcGrey)
        .multilineTextAlignment(.center)
        .frame(maxWidth: .infinity)
    }
}

// MARK: - Icons and headers

struct IconCircle: View {
    let systemImage: String
    var size: CGFloat = 44
    var fill: Color = .tcChar2
    var tint: Color = .tcWhite

    var body: some View {
        Image(systemName: systemImage)
            .font(.system(size: size * 0.42, weight: .medium))
            .foregroundStyle(tint)
            .frame(width: size, height: size)
            .background(fill, in: Circle())
            .accessibilityHidden(true)
    }
}

struct RoundIconButton: View {
    let systemImage: String
    let label: String
    var size: CGFloat = 52
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            Image(systemName: systemImage)
                .font(.system(size: size * 0.38, weight: .semibold))
                .foregroundStyle(.tcWhite)
                .frame(width: size, height: size)
                .background(Color.tcChar2, in: Circle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel(label)
    }
}

struct ScreenHeader<Trailing: View>: View {
    let title: String
    var subtitle: String?
    var titleSize: CGFloat = 20
    @ViewBuilder var trailing: Trailing

    var body: some View {
        HStack(alignment: .top) {
            VStack(alignment: .leading, spacing: 2) {
                Text(title).font(.display(titleSize, relativeTo: .title2)).tracking(-0.02 * titleSize)
                if let subtitle {
                    Text(subtitle).font(.inter(13, relativeTo: .footnote)).foregroundStyle(.tcGrey)
                }
            }
            Spacer(minLength: 12)
            trailing
        }
    }
}

// MARK: - Numbers

/// A large money figure that scales with Dynamic Type.
struct AmountText: View {
    let text: String
    @ScaledMetric private var size: CGFloat

    init(_ text: String, size: CGFloat) {
        self.text = text
        _size = ScaledMetric(wrappedValue: size, relativeTo: .largeTitle)
    }

    var body: some View {
        Text(text)
            .font(.display(size, relativeTo: .largeTitle))
            .monospacedDigit()
            .minimumScaleFactor(0.6)
            .lineLimit(1)
            .contentTransition(.numericText())
    }
}

// MARK: - Quote and evidence

struct QuoteBlock: View {
    var before: String = ""
    let highlight: String
    var after: String = ""

    var body: some View {
        Text(attributed)
            .font(.inter(13, relativeTo: .footnote))
            .lineSpacing(4)
            .foregroundStyle(Color.tcQuoteText)
            .padding(.horizontal, 14)
            .padding(.vertical, 12)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(Color.tcBlack, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
    }

    private var attributed: AttributedString {
        var start = AttributedString("“" + before)
        var mid = AttributedString(highlight)
        mid.backgroundColor = Color.tcAmber.opacity(0.35)
        mid.foregroundColor = Color.tcWhite
        start.append(mid)
        start.append(AttributedString(after + "”"))
        return start
    }
}

struct FindingCard<Content: View>: View {
    var borderColor: Color?
    @ViewBuilder var content: Content

    var body: some View {
        VStack(alignment: .leading, spacing: 10) { content }
            .tcCard(radius: 22, padding: 16)
            .overlay {
                if let borderColor {
                    RoundedRectangle(cornerRadius: 22, style: .continuous).strokeBorder(borderColor, lineWidth: 1.5)
                }
            }
    }
}

// MARK: - Yes / No / Not stated

enum Tri: String, CaseIterable, Identifiable {
    case yes = "Yes"
    case no = "No"
    case notStated = "Not stated"

    var id: String { rawValue }
}

struct TriSegment: View {
    let label: String
    @Binding var selection: Tri

    var body: some View {
        HStack(spacing: 6) {
            ForEach(Tri.allCases) { option in
                Button {
                    selection = option
                } label: {
                    Text(option.rawValue)
                        .font(.inter(13, weight: .medium, relativeTo: .footnote))
                        .foregroundStyle(selection == option ? Color.tcWhite : Color.tcGrey)
                        .frame(maxWidth: .infinity, minHeight: 38)
                        .background(selection == option ? Color.tcChar2 : Color.clear, in: Capsule())
                }
                .buttonStyle(.plain)
                .accessibilityAddTraits(selection == option ? .isSelected : [])
            }
        }
        .padding(4)
        .background(Color.tcBlack, in: Capsule())
        .accessibilityElement(children: .contain)
        .accessibilityLabel(label)
        .sensoryFeedback(.selection, trigger: selection)
    }
}

// MARK: - Filter tabs

struct FilterTabs: View {
    let items: [String]
    var counts: [String: Int] = [:]
    @Binding var selection: String

    var body: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 18) {
                ForEach(items, id: \.self) { item in
                    Button { selection = item } label: {
                        Text(counts[item].map { "\(item) (\($0))" } ?? item)
                            .font(.inter(14, relativeTo: .subheadline))
                            .foregroundStyle(selection == item ? Color.tcWhite : Color.tcMutedTab)
                    }
                    .buttonStyle(.plain)
                    .accessibilityAddTraits(selection == item ? .isSelected : [])
                }
            }
            .padding(.horizontal, 4)
            .frame(minHeight: 36)
        }
    }
}

// MARK: - Offer paper

/// The offer text on a paper card, with optional highlighted terms.
struct OfferPaper: View {
    let offer: Offer
    var highlighted: Set<TermKind> = []
    var emphasised: TermKind?

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            Text(offer.headline).font(.display(22, relativeTo: .title2))
            Text(attributed).font(.inter(13, relativeTo: .footnote)).lineSpacing(6)
        }
        .foregroundStyle(Color.tcPaperInk)
        .padding(16)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(Color.tcPaper, in: RoundedRectangle(cornerRadius: 18, style: .continuous))
        .animation(.smooth, value: highlighted)
        .accessibilityElement(children: .combine)
    }

    private var attributed: AttributedString {
        var result = AttributedString()
        for segment in offer.segments {
            var piece = AttributedString(segment.text)
            if let term = segment.term, highlighted.contains(term) {
                switch term {
                case .lockIn: piece.backgroundColor = Color.tcLime.opacity(0.45)
                default: piece.backgroundColor = Color.tcAmber.opacity(term == emphasised ? 0.6 : 0.4)
                }
            }
            result.append(piece)
        }
        return result
    }
}

// MARK: - Hero card

struct HeroCard<Content: View>: View {
    var trend: String?
    var trendIsAmber = false
    @ViewBuilder var content: Content

    var body: some View {
        content
            .padding(22)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(LinearGradient.tcHero, in: RoundedRectangle(cornerRadius: TCMetric.heroRadius, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: TCMetric.heroRadius, style: .continuous).strokeBorder(Color(hex: 0x2C2D2E)))
            .overlay(alignment: .topTrailing) {
                if let trend {
                    Text(trend)
                        .font(.inter(12, relativeTo: .caption))
                        .foregroundStyle(trendIsAmber ? Color.tcAmber : Color.tcWhite)
                        .padding(.horizontal, 11)
                        .padding(.vertical, 6)
                        .background(trendIsAmber ? Color.tcAmber.opacity(0.16) : Color(hex: 0x2F3031), in: Capsule())
                        .padding(18)
                }
            }
            .shadow(color: .black.opacity(0.45), radius: 20, y: 20)
    }
}

extension View {
    /// List row used on Home and Commitments (the mockup's `.sub`).
    func tcSubRow(borderColor: Color = Color(hex: 0x262728)) -> some View {
        self
            .padding(.horizontal, 16)
            .padding(.vertical, 14)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(
                LinearGradient(colors: [Color(hex: 0x1F2021), Color(hex: 0x1A1B1C)], startPoint: .top, endPoint: .bottom),
                in: RoundedRectangle(cornerRadius: 24, style: .continuous)
            )
            .overlay(RoundedRectangle(cornerRadius: 24, style: .continuous).strokeBorder(borderColor))
    }
}

// MARK: - Wrapping layout for chips

struct FlowLayout: Layout {
    var spacing: CGFloat = 6

    func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) -> CGSize {
        let maxWidth = proposal.width ?? .infinity
        var x: CGFloat = 0, y: CGFloat = 0, rowHeight: CGFloat = 0, width: CGFloat = 0
        for sub in subviews {
            let size = sub.sizeThatFits(.unspecified)
            if x > 0 && x + size.width > maxWidth {
                x = 0
                y += rowHeight + spacing
                rowHeight = 0
            }
            x += size.width + spacing
            rowHeight = max(rowHeight, size.height)
            width = max(width, x - spacing)
        }
        return CGSize(width: width, height: y + rowHeight)
    }

    func placeSubviews(in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) {
        var x = bounds.minX, y = bounds.minY, rowHeight: CGFloat = 0
        for sub in subviews {
            let size = sub.sizeThatFits(.unspecified)
            if x > bounds.minX && x + size.width > bounds.maxX {
                x = bounds.minX
                y += rowHeight + spacing
                rowHeight = 0
            }
            sub.place(at: CGPoint(x: x, y: y), proposal: ProposedViewSize(size))
            x += size.width + spacing
            rowHeight = max(rowHeight, size.height)
        }
    }
}

// MARK: - Viewfinder

struct ViewfinderCorners: Shape {
    var length: CGFloat = 26

    func path(in rect: CGRect) -> Path {
        var p = Path()
        p.move(to: CGPoint(x: rect.minX, y: rect.minY + length))
        p.addLine(to: CGPoint(x: rect.minX, y: rect.minY))
        p.addLine(to: CGPoint(x: rect.minX + length, y: rect.minY))
        p.move(to: CGPoint(x: rect.maxX - length, y: rect.minY))
        p.addLine(to: CGPoint(x: rect.maxX, y: rect.minY))
        p.addLine(to: CGPoint(x: rect.maxX, y: rect.minY + length))
        p.move(to: CGPoint(x: rect.maxX, y: rect.maxY - length))
        p.addLine(to: CGPoint(x: rect.maxX, y: rect.maxY))
        p.addLine(to: CGPoint(x: rect.maxX - length, y: rect.maxY))
        p.move(to: CGPoint(x: rect.minX + length, y: rect.maxY))
        p.addLine(to: CGPoint(x: rect.minX, y: rect.maxY))
        p.addLine(to: CGPoint(x: rect.minX, y: rect.maxY - length))
        return p
    }
}

/// The glowing lime line that sweeps over the document. Holds still under Reduce Motion.
struct ScanLine: View {
    var width: CGFloat = 200
    var travel: CGFloat = 65
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var sweeping = false

    var body: some View {
        Capsule()
            .fill(Color.tcLime)
            .frame(width: width, height: 3)
            .shadow(color: Color.tcLime.opacity(0.55), radius: 9)
            .offset(y: reduceMotion ? 0 : (sweeping ? travel : -travel))
            .onAppear {
                guard !reduceMotion else { return }
                withAnimation(.easeInOut(duration: 2.6).repeatForever(autoreverses: true)) { sweeping = true }
            }
            .accessibilityHidden(true)
    }
}
