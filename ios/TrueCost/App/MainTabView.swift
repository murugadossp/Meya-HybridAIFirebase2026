import SwiftUI

struct MainTabView: View {
    @Environment(AppModel.self) private var model

    var body: some View {
        @Bindable var model = model
        TabView(selection: $model.selectedTab) {
            Tab("Commitments", systemImage: "square.grid.2x2.fill", value: AppTab.commitments) {
                CommitmentsView()
            }
            Tab("Home", systemImage: "house.fill", value: AppTab.home) {
                HomeView()
            }
            Tab("Deep audit", systemImage: "doc.fill", value: AppTab.audit) {
                DeepAuditView()
            }
            Tab("Settings", systemImage: "gearshape.fill", value: AppTab.settings) {
                SettingsView()
            }
        }
    }
}
