import SwiftUI
import CoreText

/// Mockup type: Space Grotesk 600 for headings and numbers, Inter for body and UI.
/// Sizes come from docs/mockup-ui/mobile/TrueCost_screens.html and scale with Dynamic Type.
enum TCFont {
    /// Registers the bundled fonts. Call once at launch.
    static func register() {
        guard let enumerator = FileManager.default.enumerator(at: Bundle.main.bundleURL, includingPropertiesForKeys: nil) else { return }
        for case let url as URL in enumerator where url.pathExtension == "ttf" {
            CTFontManagerRegisterFontsForURL(url as CFURL, .process, nil)
        }
    }
}

extension Font {
    /// Space Grotesk, weight 600. Headings and numbers.
    static func display(_ size: CGFloat, relativeTo style: Font.TextStyle = .title) -> Font {
        .custom("Space Grotesk", size: size, relativeTo: style).weight(.semibold)
    }

    /// Inter. Body and UI.
    static func inter(_ size: CGFloat, weight: Font.Weight = .regular, relativeTo style: Font.TextStyle = .body) -> Font {
        .custom("Inter", size: size, relativeTo: style).weight(weight)
    }
}

/// Radii and spacing from DESIGN.md section 4.
enum TCMetric {
    static let screenPadding: CGFloat = 22
    static let cardPadding: CGFloat = 20
    static let cardRadius: CGFloat = 28
    static let rowRadius: CGFloat = 22
    static let heroRadius: CGFloat = 32
    static let buttonHeight: CGFloat = 52
}
