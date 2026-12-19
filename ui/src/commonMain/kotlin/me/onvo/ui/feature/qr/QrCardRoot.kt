package me.onvo.ui.feature.qr

import androidx.compose.runtime.Composable
import me.onvo.core.dispatcher.DispatcherProvider
import me.onvo.domain.repository.MessagingRepository
import me.onvo.domain.repository.UserRepository
import me.onvo.platform.system.Clipboard
import me.onvo.platform.system.ShareSheet
import org.koin.compose.koinInject

/**
 * Legacy compatibility entry point for [OnvoLinkRoot].
 * Replaces the RN-era QR card internals with the iOS-faithful [OnvoLinkRoot] while keeping
 * existing `OnvoNavHost` and screenshot-harness callers compiling cleanly.
 */
@Deprecated(
    message = "Use OnvoLinkRoot directly",
    replaceWith = ReplaceWith("OnvoLinkRoot(onBack = onClose)"),
)
@Composable
fun QrCardRoot(
    onClose: () -> Unit,
    userRepository: UserRepository = koinInject(),
    messagingRepository: MessagingRepository = koinInject(),
    dispatchers: DispatcherProvider = koinInject(),
    shareSheet: ShareSheet = koinInject(),
    clipboard: Clipboard = koinInject(),
) {
    OnvoLinkRoot(
        onBack = onClose,
        userRepository = userRepository,
        messagingRepository = messagingRepository,
        dispatchers = dispatchers,
        shareSheet = shareSheet,
        clipboard = clipboard,
    )
}
