import Foundation

enum ScanMode: String, CaseIterable, Identifiable {
    case `private` = "Private"
    case smart = "Smart"
    case cloud = "Cloud"

    var id: String { rawValue }

    var badge: BadgeKind { self == .private ? .onDevice : .cloud }

    var summary: String {
        switch self {
        case .private: "Reads the offer on this phone. Nothing is sent."
        case .smart: "Uses cloud AI when needed, after you review what is sent."
        case .cloud: "Always uses cloud AI, after you review what is sent."
        }
    }
}
