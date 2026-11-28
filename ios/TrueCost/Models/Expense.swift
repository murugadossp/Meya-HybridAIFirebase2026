import Foundation

struct Expense: Identifiable, Codable, Equatable {
    var id = UUID()
    var amountPaise: Int
    var category: ExpenseCategory
    var date: Date
    var note: String

    static func total(_ entries: [Expense]) -> Int {
        entries.reduce(0) { $0 + $1.amountPaise }
    }
}

enum ExpenseCategory: String, CaseIterable, Codable, Identifiable {
    case groceries = "Groceries"
    case transport = "Transport"
    case dining = "Eating out"
    case shopping = "Shopping"
    case bills = "Bills"
    case health = "Health"
    case entertainment = "Entertainment"
    case other = "Other"

    var id: Self { self }

    var symbol: String {
        switch self {
        case .groceries: "basket"
        case .transport: "car"
        case .dining: "fork.knife"
        case .shopping: "bag"
        case .bills: "bolt"
        case .health: "cross.case"
        case .entertainment: "play.rectangle"
        case .other: "ellipsis"
        }
    }

    private var keywords: [String] {
        switch self {
        case .groceries: ["groceries", "grocery", "vegetable", "vegetables", "veg", "fruit", "fruits", "milk", "supermarket", "kirana", "rice"]
        case .transport: ["transport", "taxi", "uber", "ola", "fuel", "petrol", "metro", "bus", "parking", "train", "toll", "cab"]
        case .dining: ["eating out", "dining", "restaurant", "lunch", "dinner", "breakfast", "coffee", "café", "pizza", "takeout", "swiggy", "zomato"]
        case .shopping: ["shopping", "clothing", "clothes", "shoes", "amazon", "gift"]
        case .bills: ["bill", "bills", "utilities", "electricity", "internet", "rent", "recharge", "water bill"]
        case .health: ["health", "doctor", "pharmacy", "medicine", "hospital", "medical"]
        case .entertainment: ["entertainment", "movie", "cinema", "concert", "netflix", "streaming"]
        case .other: ["other", "miscellaneous"]
        }
    }

    static func matches(in text: String) -> [Self] {
        let words = text.lowercased().split { !$0.isLetter }.joined(separator: " ")
        return allCases.filter { category in
            category.keywords.contains { (" " + words + " ").contains(" " + $0 + " ") }
        }
    }
}
