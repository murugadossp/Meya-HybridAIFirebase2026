import SwiftUI

/// Where a feature's data goes. The label is the promise the user reads in Settings.
enum DataRoute {
    case onPhone
    case cloud

    var title: String { self == .onPhone ? "On this phone" : "Cloud · Gemini" }
    var symbol: String { self == .onPhone ? "iphone" : "cloud" }
}

struct DataRouteRow: View {
    var feature: String
    var route: DataRoute
    var detail: String

    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            HStack(alignment: .firstTextBaseline, spacing: 8) {
                Text(feature).font(.headline)
                Spacer(minLength: 8)
                Label(route.title, systemImage: route.symbol)
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(route == .cloud ? Color.tcAmber : Color.tcLime)
            }
            Text(detail).font(.subheadline).foregroundStyle(MeyaDesign.muted)
        }
        .accessibilityElement(children: .combine)
    }
}
