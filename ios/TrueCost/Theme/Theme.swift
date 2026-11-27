import SwiftUI

extension Color {
    init(hex: UInt32) {
        self.init(
            red: Double((hex >> 16) & 0xFF) / 255,
            green: Double((hex >> 8) & 0xFF) / 255,
            blue: Double(hex & 0xFF) / 255
        )
    }
}

/// Colour tokens from docs/DESIGN.md.
extension ShapeStyle where Self == Color {
    static var tcBlack: Color { Color(hex: 0x101112) }
    static var tcChar: Color { Color(hex: 0x202122) }
    static var tcChar2: Color { Color(hex: 0x2A2B2C) }
    static var tcLime: Color { Color(hex: 0x6BE65B) }
    /// Decorative only. Never put white text on it.
    static var tcGlow: Color { Color(hex: 0x43B768) }
    static var tcWhite: Color { Color(hex: 0xF7F8F7) }
    static var tcGrey: Color { Color(hex: 0x999D9A) }
    static var tcAmber: Color { Color(hex: 0xF2B84B) }
}

/// Extra values used by the mockup beyond the eight DESIGN.md tokens.
extension Color {
    static let tcPaper = Color(hex: 0xF4F1EA)
    static let tcPaperInk = Color(hex: 0x1A1A1A)
    static let tcInactive = Color(hex: 0x5C5F5D)
    static let tcMutedTab = Color(hex: 0x6F7370)
    static let tcQuoteText = Color(hex: 0xD9DCDA)
}


extension LinearGradient {
    /// Hero card: #2a2b2c to #1c1d1e to #161718 at 160 degrees.
    static let tcHero = LinearGradient(
        stops: [
            .init(color: Color(hex: 0x2A2B2C), location: 0),
            .init(color: Color(hex: 0x1C1D1E), location: 0.55),
            .init(color: Color(hex: 0x161718), location: 1),
        ],
        startPoint: UnitPoint(x: 0.3, y: 0),
        endPoint: UnitPoint(x: 0.7, y: 1)
    )
}

extension View {
    /// Dark screen background used by every screen.
    func tcScreen() -> some View {
        self
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .background(Color.tcBlack.ignoresSafeArea())
            .foregroundStyle(.tcWhite)
            .font(.inter(16))
            // Content scrolls under the status bar because the navigation bar is hidden. This keeps the clock readable.
            .overlay(alignment: .top) {
                GeometryReader { proxy in
                    Color.tcBlack
                        .frame(height: proxy.safeAreaInsets.top)
                        .ignoresSafeArea(edges: .top)
                        .allowsHitTesting(false)
                }
                .frame(height: 0)
                .accessibilityHidden(true)
            }
    }

    func tcCard(radius: CGFloat = 28, padding: CGFloat = 20, fill: Color = .tcChar) -> some View {
        self
            .padding(padding)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(fill, in: RoundedRectangle(cornerRadius: radius, style: .continuous))
    }

    func tcWarnCard(padding: CGFloat = 16) -> some View {
        self
            .padding(padding)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(Color.tcAmber.opacity(0.06), in: RoundedRectangle(cornerRadius: 28, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: 28, style: .continuous).strokeBorder(Color.tcAmber, lineWidth: 1.5))
    }
}
