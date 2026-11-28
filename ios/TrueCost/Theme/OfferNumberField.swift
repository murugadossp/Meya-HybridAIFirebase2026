import SwiftUI

/// A decimal amount field that keeps the value `nil` while it is empty.
struct OfferNumberField: View {
    var prefix: String?
    var suffix: String?
    let placeholder: String
    @Binding var value: Double?
    @State private var text = ""

    var body: some View {
        HStack(spacing: 8) {
            if let prefix { Text(prefix).foregroundStyle(.tcGrey) }
            TextField(placeholder, text: $text)
                .keyboardType(.decimalPad)
                .onChange(of: text) { _, newValue in
                    let cleaned = newValue.replacingOccurrences(of: ",", with: "")
                    value = Double(cleaned).flatMap { $0.isFinite && $0 >= 0 ? $0 : nil }
                }
            if let suffix { Text(suffix).foregroundStyle(.tcGrey) }
        }
        .font(.inter(16))
        .padding(.horizontal, 16).frame(minHeight: 48)
        .background(Color.tcBlack, in: Capsule())
        .onAppear { if let value { text = Finance.plain(value) } }
    }
}
