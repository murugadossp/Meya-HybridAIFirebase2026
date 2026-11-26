import SwiftUI

@Observable
final class AppModel {
    var mode: ScanMode = .private
    /// Preview switch for the "No on-device AI" screen.
    var simulateUnsupportedDevice = false
    /// Set by the welcome screen so Home starts a scan straight away.
    var pendingScan = false
    var selectedTab: AppTab = .home

    var autoRenews: Tri = .notStated
    var gstOnFee: Tri = .notStated

    let offer = Offer.fitZone
}

enum AppTab: Hashable {
    case commitments, home, audit, settings
}
