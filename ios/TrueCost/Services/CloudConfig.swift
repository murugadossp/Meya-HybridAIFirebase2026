import Foundation
import FirebaseCore
import FirebaseAppCheck

/// Starts Firebase only when this app's `GoogleService-Info.plist` is in the bundle.
/// Without it the app still works fully on the phone, and cloud features say they aren't set up.
enum CloudConfig {
    static let plistName = "GoogleService-Info"

    static var isConfigured: Bool {
        Bundle.main.url(forResource: plistName, withExtension: "plist") != nil
    }

    /// Same project as the web app. Models are tried in order: if one is busy it is retried, then the next is used.
    static let cloudModels = ["gemini-4-hydrogen", "gemini-3.8-flash", "gemini-3.5-flash-lite"]

    private static var started = false

    static func start() {
        guard isConfigured, !started else { return }
        started = true
        // App Check is enforced for Firebase AI Logic, so its provider must be set before configuring.
        AppCheck.setAppCheckProviderFactory(TrueCostAppCheckFactory())
        FirebaseApp.configure()
    }
}

/// Debug builds use a debug token (register it in Firebase console > App Check > Apps > Manage debug tokens).
/// Release builds use Apple App Attest.
final class TrueCostAppCheckFactory: NSObject, AppCheckProviderFactory {
    func createProvider(with app: FirebaseApp) -> AppCheckProvider? {
        #if DEBUG
        return AppCheckDebugProvider(app: app)
        #else
        return AppAttestProvider(app: app)
        #endif
    }
}
