import SwiftUI

struct RootView: View {
    @AppStorage("hasSeenWelcome") private var hasSeenWelcome = false

    var body: some View {
        if hasSeenWelcome {
            MainTabView()
        } else {
            WelcomeView { hasSeenWelcome = true }
        }
    }
}
