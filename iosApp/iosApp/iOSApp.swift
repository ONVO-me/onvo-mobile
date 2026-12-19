import ComposeApp
import SwiftUI

@main
struct iOSApp: App {
    @UIApplicationDelegateAdaptor(AppDelegate.self) private var appDelegate
    @Environment(\.scenePhase) private var scenePhase

    init() {
        // 1. Migrate legacy v3.1.1 Keychain (`me.onvo.app.tokens`) & UserDefaults (`onvo_theme`,
        //    `onvo_lang`) BEFORE Koin / AuthRepository checks for stored credentials.
        _ = LegacyIosSessionMigrator().migrateIfNeeded()

        // 2. Register app-scoped StoreKit 2 host so `Transaction.updates` listens from launch.
        IosBillingBridge.shared.registerHost(host: StoreKitBridge.shared)

        // 3. Bootstrap Koin DI graph.
        MainViewControllerKt.initializeKoin()
    }

    var body: some Scene {
        WindowGroup {
            ContentView()
                .onOpenURL { url in
                    PlatformDeepLinkBus.shared.onIncomingUrl(url: url.absoluteString)
                }
                .onContinueUserActivity(NSUserActivityTypeBrowsingWeb) { activity in
                    if let url = activity.webpageURL {
                        PlatformDeepLinkBus.shared.onIncomingUrl(url: url.absoluteString)
                    }
                }
                .onChange(of: scenePhase) { _, phase in
                    if phase == .active {
                        StoreKitBridge.shared.reconcileInBackground()
                    }
                }
        }
    }
}

struct ContentView: View {
    var body: some View {
        ComposeView()
            .ignoresSafeArea(.keyboard)
    }
}

struct ComposeView: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController {
        MainViewControllerKt.MainViewController()
    }

    func updateUIViewController(_ uiViewController: UIViewController, context: Context) {}
}
