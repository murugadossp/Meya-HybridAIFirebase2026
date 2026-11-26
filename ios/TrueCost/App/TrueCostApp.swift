import SwiftUI

@main
struct TrueCostApp: App {
    @State private var model = AppModel()

    init() {
        TCFont.register()
        CloudConfig.start()
    }

    var body: some Scene {
        WindowGroup {
            RootView()
                .environment(model)
                .preferredColorScheme(.dark)
                .tint(.tcLime)
        }
    }
}
