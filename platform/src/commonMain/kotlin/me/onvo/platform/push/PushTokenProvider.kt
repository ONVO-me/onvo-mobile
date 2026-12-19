package me.onvo.platform.push

import kotlinx.coroutines.flow.Flow

/**
 * Push-notification token + delivery handler.
 * - Android: FCM
 * - iOS: APNs -> FCM via Swift `AppDelegate`
 * - Desktop: no-op (returns null token; backend gets `platform: "desktop"`)
 */
interface PushTokenProvider {
    suspend fun currentToken(): String?

    fun tokenStream(): Flow<String?>

    /** Deletes the current push registration token on logout (best-effort). */
    suspend fun deleteToken() = Unit
}

interface PushHandler {
    /** Per-platform: foreground / background / cold-start handling routed to a common Flow. */
    fun incomingNotifications(): Flow<PushNotification>

    /** Peeks and consumes any buffered cold-start tapped notification, or null if none. */
    fun consumePendingNotification(): PushNotification? = null

    /** Clears delivered notifications from the OS notification tray (called on logout). */
    fun clearDeliveredNotifications() = Unit
}

/**
 * Tolerant payload — parses what's there, ignores what isn't.
 * Keys in [raw] include `type`, `post_id`, `target_id`, `recipient_id`, `message_id`,
 * `actor_id`, `kind`, `actor_username`.
 */
data class PushNotification(
    val title: String?,
    val body: String?,
    val type: String?,
    val route: String?,
    val entityId: String?,
    val raw: Map<String, String>,
)

expect class PushTokenProviderFactory() {
    fun create(): PushTokenProvider
}

expect class PushHandlerFactory() {
    fun create(): PushHandler
}
