import SwiftUI

struct WelcomeView: View {
    let onFinish: () -> Void

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 22) {
                MeyaWordmark()
                    .padding(.bottom, 25)

                Text("Your money.\nMade clearer.")
                    .font(.display(52, relativeTo: .largeTitle))
                    .tracking(-2)
                    .fixedSize(horizontal: false, vertical: true)
                    .accessibilityAddTraits(.isHeader)

                Text("Check the real cost before you pay, keep track of what you sign up for, and understand where your money goes.")
                    .font(.body)
                    .foregroundStyle(MeyaDesign.muted)
                    .fixedSize(horizontal: false, vertical: true)

                VStack(spacing: 8) {
                    Button("Get started", action: onFinish).buttonStyle(.tcPrimary)
                    Button("Skip", action: onFinish).buttonStyle(.tcGhost)
                }
                .padding(.top, 20)
            }
            .meyaPage()
            .padding(.top, 34)
        }
        .foregroundStyle(.tcWhite)
        .background {
            ZStack {
                MeyaDesign.background
                RadialGradient(colors: [Color(hex: 0x245C38), Color.clear],
                               center: .topTrailing, startRadius: 0, endRadius: 430)
            }
            .ignoresSafeArea()
        }
    }
}
