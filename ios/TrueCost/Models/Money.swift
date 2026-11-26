import Foundation

/// All money is integer paise, as in the web app.
enum Money {
    /// "₹14,145.84". With `trimmed`, whole rupees drop the decimals: "₹999".
    static func format(_ paise: Int, trimmed: Bool = false, wholeRupees: Bool = false) -> String {
        let formatter = NumberFormatter()
        formatter.numberStyle = .currency
        formatter.locale = Locale(identifier: "en_IN")
        formatter.currencyCode = "INR"
        formatter.currencySymbol = "₹"
        let digits = wholeRupees || (trimmed && paise % 100 == 0) ? 0 : 2
        formatter.minimumFractionDigits = digits
        formatter.maximumFractionDigits = digits
        let rupees = Decimal(paise) / 100
        return formatter.string(from: rupees as NSDecimalNumber) ?? "₹\(paise / 100)"
    }
}
