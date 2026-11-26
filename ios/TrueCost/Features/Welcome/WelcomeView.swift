import SwiftUI

struct WelcomeView: View {
    @Environment(AppModel.self) private var model
    let onFinish: () -> Void
    @State private var page = 0

    private struct Page {
        let title: String
        let body: String
    }

    private let pages = [
        Page(title: "The real price is in the fine print.",
             body: "Scan any offer before you pay. TrueCost reads the terms privately on your phone and shows what you're really agreeing to."),
        Page(title: "Read privately, on your phone.",
             body: "The AI runs on this device. Your offer stays here unless you choose to send it, and you review what is sent first."),
        Page(title: "Every number shows its source.",
             body: "Each cost comes with the exact words from the offer, so you can check it yourself."),
    ]

    var body: some View {
        VStack(spacing: 0) {
            HStack(spacing: 8) {
                Image(systemName: "plus.magnifyingglass")
                    .font(.system(size: 30, weight: .semibold))
                    .foregroundStyle(.tcLime)
                Text("TrueCost").font(.display(22, relativeTo: .title2))
            }
            .padding(.top, 24)
            .accessibilityElement(children: .combine)

            Spacer(minLength: 0)

            VStack(alignment: .leading, spacing: 16) {
                TabView(selection: $page) {
                    ForEach(pages.indices, id: \.self) { index in
                        VStack(alignment: .leading, spacing: 16) {
                            Text(pages[index].title)
                                .font(.display(40, relativeTo: .largeTitle))
                                .tracking(-0.8)
                                .lineSpacing(0)
                                .fixedSize(horizontal: false, vertical: true)
                            Text(pages[index].body)
                                .font(.inter(14, relativeTo: .subheadline))
                                .lineSpacing(5)
                                .foregroundStyle(Color(hex: 0xD7E8D9))
                                .fixedSize(horizontal: false, vertical: true)
                            Spacer(minLength: 0)
                        }
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .tag(index)
                    }
                }
                .tabViewStyle(.page(indexDisplayMode: .never))
                .frame(height: 250)

                HStack(spacing: 6) {
                    ForEach(pages.indices, id: \.self) { index in
                        Capsule()
                            .fill(index == page ? Color.white : Color.white.opacity(0.4))
                            .frame(width: index == page ? 22 : 8, height: 4)
                    }
                }
                .animation(.snappy, value: page)
                .accessibilityHidden(true)

                Button("Scan an offer") {
                    model.pendingScan = true
                    onFinish()
                }
                .buttonStyle(.tcPrimary)

                Button("Skip", action: onFinish)
                    .buttonStyle(.tcGhost)
            }
        }
        .padding(.horizontal, TCMetric.screenPadding)
        .padding(.bottom, 12)
        .foregroundStyle(.tcWhite)
        .background(
            RadialGradient(
                stops: [
                    .init(color: .tcGlow, location: 0),
                    .init(color: Color(hex: 0x1F5A33), location: 0.4),
                    .init(color: .tcBlack, location: 0.78),
                ],
                center: UnitPoint(x: 0.5, y: 0.18),
                startRadius: 0,
                endRadius: 760
            )
            .ignoresSafeArea()
        )
    }
}
