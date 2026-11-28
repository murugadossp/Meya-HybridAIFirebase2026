import SwiftUI

struct MainTabView: View {
    @Environment(AppModel.self) private var model

    var body: some View {
        @Bindable var model = model
        TabView(selection: $model.selectedTab) {
            Tab("Home", systemImage: "house.fill", value: AppTab.home) {
                HomeView()
            }
            Tab("Activity", systemImage: "clock", value: AppTab.activity) {
                ActivityView()
            }
            Tab("Subscriptions", systemImage: "square.grid.2x2.fill", value: AppTab.commitments) {
                CommitmentsView()
            }
            Tab("Settings", systemImage: "gearshape", value: AppTab.settings) {
                SettingsView()
            }
        }
    }
}
