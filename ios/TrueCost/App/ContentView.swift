import SwiftUI

struct ContentView: View {
    var body: some View {
        NavigationStack {
            ContentUnavailableView(
                "TrueCost",
                systemImage: "doc.text.magnifyingglass",
                description: Text("Know what you're agreeing to before you subscribe.")
            )
            .navigationTitle("TrueCost")
        }
    }
}
