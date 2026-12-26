import ComposeApp
import UIKit
import UserNotifications
#if canImport(FirebaseCore)
import FirebaseCore
#endif
#if canImport(FirebaseMessaging)
import FirebaseMessaging
#endif

/// Wires iOS push notifications (APNs -> FCM -> Kotlin `IosPushBridge`) and cold-start-safe
/// notification tap routing.
///
/// - Firebase imports are guarded by `#if canImport(...)` AND a runtime `GoogleService-Info.plist`
///   bundle check so CI builds without Firebase secrets launch cleanly.
/// - App Tracking Transparency prompt was intentionally removed per ONVO 4.0 `REMAINING.md` (the
///   app never reads IDFA and declares no tracking in its privacy manifest).
final class AppDelegate: NSObject, UIApplicationDelegate, IosPushHost {
    func application(
        _ application: UIApplication,
        didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]? = nil
    ) -> Bool {
        #if canImport(FirebaseCore)
        if FirebaseApp.app() == nil,
           let path = Bundle.main.path(forResource: "GoogleService-Info", ofType: "plist"),
           let options = FirebaseOptions(contentsOfFile: path) {
            FirebaseApp.configure(options: options)
        }
        #endif

        IosPushBridge.shared.registerHost(host: self)
        UNUserNotificationCenter.current().delegate = self
        #if canImport(FirebaseMessaging)
        Messaging.messaging().delegate = self
        #endif

        requestPushAuthorizationIfConfigured()
        return true
    }

    private func requestPushAuthorizationIfConfigured() {
        let isDemo = ProcessInfo.processInfo.arguments.contains("--demo") ||
            ProcessInfo.processInfo.environment["ONVO_DEMO"] == "1"
        if isDemo {
            return
        }
        guard Bundle.main.path(forResource: "GoogleService-Info", ofType: "plist") != nil else {
            return
        }
        UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .sound, .badge]) { granted, _ in
            if granted {
                Task { @MainActor in
                    UIApplication.shared.registerForRemoteNotifications()
                }
            }
        }
    }

    func application(
        _ application: UIApplication,
        didRegisterForRemoteNotificationsWithDeviceToken deviceToken: Data
    ) {
        #if canImport(FirebaseMessaging)
        Messaging.messaging().apnsToken = deviceToken
        #endif
    }

    func application(
        _ application: UIApplication,
        didFailToRegisterForRemoteNotificationsWithError error: Error
    ) {
        // No-op: without a push token, remote notifications simply won't arrive.
    }

    // MARK: IosPushHost

    func deleteToken() {
        #if canImport(FirebaseMessaging)
        Messaging.messaging().deleteToken { _ in }
        #endif
    }
}

// MARK: Foreground presentation & tap routing

extension AppDelegate: UNUserNotificationCenterDelegate {
    func userNotificationCenter(
        _ center: UNUserNotificationCenter,
        willPresent notification: UNNotification
    ) async -> UNNotificationPresentationOptions {
        [.banner, .sound, .badge]
    }

    func userNotificationCenter(
        _ center: UNUserNotificationCenter,
        didReceive response: UNNotificationResponse
    ) async {
        let content = response.notification.request.content
        var data: [String: String] = [:]
        for (rawKey, rawValue) in content.userInfo {
            guard let key = rawKey as? String else { continue }
            if let value = rawValue as? String, !value.isEmpty {
                data[key] = value
            } else if let num = rawValue as? NSNumber {
                data[key] = num.stringValue
            }
        }
        let title = content.title.isEmpty ? nil : content.title
        let body = content.body.isEmpty ? nil : content.body
        await MainActor.run {
            IosPushBridge.shared.onNotificationTapped(title: title, body: body, data: data)
        }
    }
}

// MARK: FCM token forwarding

#if canImport(FirebaseMessaging)
extension AppDelegate: MessagingDelegate {
    func messaging(_ messaging: Messaging, didReceiveRegistrationToken fcmToken: String?) {
        guard let fcmToken, !fcmToken.isEmpty else { return }
        Task { @MainActor in
            IosPushBridge.shared.onTokenReceived(token: fcmToken)
        }
    }
}
#endif
