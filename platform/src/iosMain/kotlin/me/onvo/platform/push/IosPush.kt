package me.onvo.platform.push

import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import platform.UserNotifications.UNUserNotificationCenter

/**
 * Implemented by Swift `AppDelegate` so Kotlin can request FCM token deletion on logout.
 */
interface IosPushHost {
    fun deleteToken()
}

/**
 * Cold-start-safe Kotlin <-> Swift push bridge.
 * - `AppDelegate.swift` forwards FCM tokens via [onTokenReceived] and notification taps via
 *   [onNotificationTapped].
 * - Tapped payloads are buffered both in a conflated [Channel] (for Flow collectors) and in
 *   [consumePendingNotification] so a tap during cold start is never lost before `AppShell` mounts.
 */
object IosPushBridge {
    private val currentTokenState = MutableStateFlow<String?>(null)
    private val pendingNotification = MutableStateFlow<PushNotification?>(null)
    private val taps = Channel<PushNotification>(Channel.CONFLATED)

    internal var host: IosPushHost? = null
        private set

    /** Backwards-compatible alias kept for any existing callers. */
    val flow = MutableSharedFlow<PushNotification>(extraBufferCapacity = 16)

    fun registerHost(host: IosPushHost) {
        this.host = host
    }

    fun onTokenReceived(token: String) {
        val cleaned = token.trim()
        if (cleaned.isEmpty()) return
        currentTokenState.value = cleaned
    }

    fun onNotificationTapped(
        title: String?,
        body: String?,
        data: Map<String, String>,
    ) {
        val type = data["type"]?.takeIf(String::isNotBlank)
        val entityId =
            data["post_id"]?.takeIf(String::isNotBlank)
                ?: data["target_id"]?.takeIf(String::isNotBlank)
                ?: data["message_id"]?.takeIf(String::isNotBlank)
        val route = data["destination_type"]?.takeIf(String::isNotBlank)
        val notification =
            PushNotification(
                title = title,
                body = body,
                type = type,
                route = route,
                entityId = entityId,
                raw = data,
            )
        pendingNotification.value = notification
        taps.trySend(notification)
        flow.tryEmit(notification)
    }

    internal fun currentToken(): String? = currentTokenState.value

    internal fun tokenFlow(): Flow<String?> = currentTokenState.asStateFlow()

    internal fun tapFlow(): Flow<PushNotification> = taps.receiveAsFlow()

    internal fun consumePending(): PushNotification? {
        val current = pendingNotification.value ?: return null
        pendingNotification.value = null
        return current
    }

    internal fun clearToken() {
        currentTokenState.value = null
        host?.deleteToken()
    }
}

/** Backwards-compatible object name retained from baseline. */
object IosIncomingPushChannel {
    val flow: MutableSharedFlow<PushNotification>
        get() = IosPushBridge.flow
}

class IosPushTokenProvider : PushTokenProvider {
    override suspend fun currentToken(): String? = IosPushBridge.currentToken()

    override fun tokenStream(): Flow<String?> = IosPushBridge.tokenFlow()

    override suspend fun deleteToken() {
        IosPushBridge.clearToken()
    }
}

class IosPushHandler : PushHandler {
    override fun incomingNotifications(): Flow<PushNotification> = IosPushBridge.tapFlow()

    override fun consumePendingNotification(): PushNotification? = IosPushBridge.consumePending()

    override fun clearDeliveredNotifications() {
        IosPushBridge.consumePending()
        UNUserNotificationCenter.currentNotificationCenter().removeAllDeliveredNotifications()
    }
}

actual class PushTokenProviderFactory {
    actual fun create(): PushTokenProvider = IosPushTokenProvider()
}

actual class PushHandlerFactory {
    actual fun create(): PushHandler = IosPushHandler()
}
