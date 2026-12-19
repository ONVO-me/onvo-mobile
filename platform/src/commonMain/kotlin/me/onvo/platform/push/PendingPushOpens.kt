package me.onvo.platform.push

import kotlin.time.ExperimentalTime
import kotlin.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull

/**
 * Holds one pending user push tap for subscription expiry reminders. Delivery alone never
 * auto-navigates, and raw URLs never become destinations. Cleared on logout.
 */
class PendingPushOpens {
    private val pending = MutableStateFlow<PushNotification?>(null)
    val events: Flow<PushNotification> = pending.filterNotNull()

    fun offer(data: Map<String, String>): Boolean {
        val notification = parseSubscriptionPushOpen(data) ?: return false
        pending.value = notification
        return true
    }

    fun consume(notification: PushNotification): Boolean = pending.compareAndSet(notification, null)

    fun clear() {
        pending.value = null
    }
}

@OptIn(ExperimentalTime::class)
fun parseSubscriptionPushOpen(data: Map<String, String>): PushNotification? {
    if (data["type"] != "subscription_expiring" || data["destination_type"] != "subscription") return null
    val invalidIdentity =
        listOf("notification_id", "recipient_id").any { key ->
            val value = data[key]
            value == null || value.isBlank() || value.length > 128 || value.any(Char::isISOControl)
        }
    if (invalidIdentity) return null
    val periodEnd = data["period_end"] ?: return null
    if (runCatching { Instant.parse(periodEnd) }.isFailure) return null

    val allowed =
        setOf(
            "type",
            "destination_type",
            "notification_id",
            "recipient_id",
            "period_end",
            "server_time",
            "remaining_seconds",
            "window",
        )
    return PushNotification(
        title = null,
        body = null,
        type = "subscription_expiring",
        route = "subscription",
        entityId = null,
        raw = data.filterKeys { it in allowed }.toMap(),
    )
}
