package me.onvo.domain.live

import kotlin.jvm.JvmInline
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/** Parts of an account that can change on the server. The numbers are the API's bit mask. */
@JvmInline
value class AccountTopics(
    val mask: Int,
) {
    val isEmpty: Boolean get() = mask == 0

    operator fun plus(other: AccountTopics) = AccountTopics(mask or other.mask)

    infix fun and(other: AccountTopics) = AccountTopics(mask and other.mask)

    operator fun contains(other: AccountTopics): Boolean = mask and other.mask == other.mask

    companion object {
        val DirectMessages = AccountTopics(1)
        val Groups = AccountTopics(2)

        /** Also likes, new followers, replies on games and rooms that opened. */
        val Notifications = AccountTopics(4)

        /** Received questions. */
        val Questions = AccountTopics(8)
        val FollowRequests = AccountTopics(16)

        val Chats = DirectMessages + Groups
        val All = Chats + Notifications + Questions + FollowRequests
    }
}

/** The numbers behind the badges. */
data class AccountCounts(
    /** Unseen questions with the unread messages of chats and groups that are not muted. */
    val unreadMessages: Int = 0,
    val unreadNotifications: Int = 0,
    val followRequests: Int = 0,
    /** Questions that wait for an answer, seen or not. */
    val questions: Int = 0,
    val archivedQuestions: Int = 0,
    val sentQuestions: Int = 0,
) {
    val inboxBadge: Int get() = unreadMessages.coerceAtLeast(0)
    val notificationBadge: Int get() = (unreadNotifications + followRequests).coerceAtLeast(0)

    /** One number for the icon of the app: everything that the badges inside it add up to. */
    val iconBadge: Int get() = inboxBadge + notificationBadge
}

/**
 * Tells screens when something of this account changed on the server.
 *
 * The server never sends content, only what to read again:
 *
 *     live.changes(AccountTopics.Groups).collect { groups.refresh() }
 *
 * Such a collector also runs once after every new connection, because nothing that happened
 * before it is repeated. While there is no connection it runs from time to time, so a screen
 * needs no polling of its own. While it works, everything that arrives becomes one update.
 * It goes on over the end of a login, and says nothing until the next one stands.
 */
interface LiveUpdates {
    val isConnected: StateFlow<Boolean>

    /** Null until the server has sent them. The last known numbers stay while offline. */
    val counts: StateFlow<AccountCounts?>

    fun changes(of: AccountTopics): Flow<AccountTopics>

    /** The app is in front. Does nothing when it already runs. */
    fun start()

    /** The app is in the background. Pushes tell about news there. */
    fun stop()

    /** The network is back: try now instead of after the pause. */
    fun retryNow()
}

/** The numbers on the tabs, on Home and on the app icon. There is one set of them. */
interface AccountBadges {
    val counts: StateFlow<AccountCounts>

    /** The list of notifications is on screen. The server counts them as seen when it is read. */
    fun notificationsSeen()

    fun followRequestsAre(count: Int)

    /** Something was read or answered here. The live connection tells the new numbers by itself. */
    fun mayHaveChanged()
}
