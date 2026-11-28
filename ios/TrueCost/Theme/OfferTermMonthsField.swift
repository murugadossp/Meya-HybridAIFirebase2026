import SwiftUI

struct OfferTermMonthsField: View {
    var suffix: String
    @Binding var value: Int?
    @State private var text = ""

    var body: some View {
        HStack(spacing: 8) {
            TextField("Number", text: $text)
                .keyboardType(.numberPad)
                .accessibilityLabel("Number of months")
                .onChange(of: text) { _, newValue in
                    value = Int(newValue.filter(\.isNumber))
                }
            Text(suffix).foregroundStyle(.tcGrey)
        }
        .font(.inter(16))
        .padding(.horizontal, 16).frame(minHeight: 48)
        .background(Color.tcBlack, in: Capsule())
        .onAppear { if let value { text = String(value) } }
    }
}
