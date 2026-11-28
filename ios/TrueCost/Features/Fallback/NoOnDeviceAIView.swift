import SwiftUI

struct NoOnDeviceAIView: View {
    var reason: OnDeviceStatus.Reason?
    var cloudAllowed = true
    let onSmartScan: () -> Void
    let onBack: () -> Void

    private enum Choice { case smart, privateOnly }
    @State private var choice: Choice = .smart

    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            ScreenHeader(title: "TrueCost") { SourceBadge(kind: .unavailable) }

            VStack(alignment: .leading, spacing: 12) {
                IconCircle(systemImage: "iphone", fill: Color.tcAmber.opacity(0.14), tint: .tcAmber)
                Text("This device can't run the AI privately")
                    .font(.display(20, relativeTo: .title3)).tracking(-0.4)
                Text((reason?.message ?? "Your phone doesn't have an on-device model.") + (cloudAllowed ? " You can still read the offer using cloud AI." : " Cloud AI is turned off in Settings."))
                    .font(.inter(14, relativeTo: .subheadline)).lineSpacing(4).foregroundStyle(.tcGrey)
            }
            .tcCard()

            VStack(spacing: 10) {
                if cloudAllowed {
                    option(.smart, symbol: "cloud", title: "Smart scan",
                           note: "Cloud AI · you review and remove personal info before sending", badge: "Recommended")
                }
                option(.privateOnly, symbol: "lock", title: "Private scan only",
                       note: "Needs a supported phone or Chrome desktop", badge: nil)
            }

            Spacer(minLength: 0)

            Button(cloudAllowed && choice == .smart ? "Continue with Smart scan" : "Go back") {
                cloudAllowed && choice == .smart ? onSmartScan() : onBack()
            }
            .buttonStyle(.tcPrimary)

            MetaNote(text: "You'll see exactly what is sent before anything leaves")
        }
        .padding(.horizontal, TCMetric.screenPadding)
        .padding(.vertical, 12)
        .tcScreen()
        .toolbar(.hidden, for: .navigationBar)
        .toolbar(.hidden, for: .tabBar)
    }

    private func option(_ value: Choice, symbol: String, title: String, note: String, badge: String?) -> some View {
        Button {
            choice = value
        } label: {
            HStack(spacing: 14) {
                IconCircle(systemImage: symbol)
                VStack(alignment: .leading, spacing: 2) {
                    Text(title).font(.inter(15, relativeTo: .subheadline))
                    Text(note).font(.inter(11, relativeTo: .caption2)).foregroundStyle(.tcGrey)
                        .multilineTextAlignment(.leading)
                }
                Spacer(minLength: 8)
                if let badge { StatusLabel(text: badge) }
            }
            .tcSubRow(borderColor: choice == value ? .tcLime : Color(hex: 0x262728))
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(choice == value ? .isSelected : [])
    }
}
