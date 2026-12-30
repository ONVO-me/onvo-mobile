import UserNotifications

/// Notification Service Extension dressing incoming ONVO pushes with sender avatars and attachments.
final class NotificationService: UNNotificationServiceExtension {
    private let lock = NSLock()
    private var show: ((UNNotificationContent) -> Void)?
    private var original: UNNotificationContent?
    private var work: Task<Void, Never>?

    override func didReceive(_ request: UNNotificationRequest, withContentHandler contentHandler: @escaping (UNNotificationContent) -> Void) {
        lock.lock()
        show = contentHandler
        original = request.content
        lock.unlock()
        work = Task { @MainActor [weak self] in
            let content = await PushAlert().dress(request.content)
            self?.finish(content)
        }
    }

    override func serviceExtensionTimeWillExpire() {
        work?.cancel()
        lock.lock()
        let fallback = original
        lock.unlock()
        if let fallback { finish(fallback) }
    }

    private func finish(_ content: UNNotificationContent) {
        lock.lock()
        let handler = show
        show = nil
        lock.unlock()
        handler?(content)
    }
}
