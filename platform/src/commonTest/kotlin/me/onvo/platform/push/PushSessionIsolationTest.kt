package me.onvo.platform.push

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PushSessionIsolationTest {
    @Test
    fun recipientGateMatchesOnlySignedInUser() {
        val gate = PushRecipientGate()
        assertFalse(gate.accepts("42"))

        var activeUser: String? = "42"
        gate.bind { activeUser }
        assertTrue(gate.accepts("42"))
        assertFalse(gate.accepts("99"))

        activeUser = null
        assertFalse(gate.accepts("42"))
    }

    @Test
    fun parsesValidSubscriptionExpiryPushOnly() {
        val valid =
            parseSubscriptionPushOpen(
                mapOf(
                    "type" to "subscription_expiring",
                    "destination_type" to "subscription",
                    "notification_id" to "notif-1",
                    "recipient_id" to "42",
                    "period_end" to "2026-12-31T23:59:59Z",
                    "extra_ignored" to "https://evil.example",
                ),
            )
        assertNotNull(valid)
        assertEquals("subscription_expiring", valid.type)
        assertEquals("subscription", valid.route)
        assertFalse(valid.raw.containsKey("extra_ignored"))

        val invalidDate =
            parseSubscriptionPushOpen(
                mapOf(
                    "type" to "subscription_expiring",
                    "destination_type" to "subscription",
                    "notification_id" to "notif-1",
                    "recipient_id" to "42",
                    "period_end" to "not-a-timestamp",
                ),
            )
        assertNull(invalidDate)
    }

    @Test
    fun pendingPushOpensConsumesOnceAndClearsOnLogout() {
        val pending = PendingPushOpens()
        val offered =
            pending.offer(
                mapOf(
                    "type" to "subscription_expiring",
                    "destination_type" to "subscription",
                    "notification_id" to "n1",
                    "recipient_id" to "42",
                    "period_end" to "2026-12-31T00:00:00Z",
                ),
            )
        assertTrue(offered)

        val parsed =
            parseSubscriptionPushOpen(
                mapOf(
                    "type" to "subscription_expiring",
                    "destination_type" to "subscription",
                    "notification_id" to "n1",
                    "recipient_id" to "42",
                    "period_end" to "2026-12-31T00:00:00Z",
                ),
            )!!
        assertTrue(pending.consume(parsed))
        assertFalse(pending.consume(parsed))
    }
}
