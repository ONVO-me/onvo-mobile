package me.onvo.data.session

import me.onvo.data.api.JsonRow
import me.onvo.domain.live.AccountCounts
import me.onvo.domain.people.Author
import me.onvo.domain.session.MemberPermissions
import me.onvo.domain.session.ServerNotice

/** `GET auth/status`: who is signed in, and the numbers of the badges. */
internal data class AccountStatus(
    val author: Author,
    val permissions: MemberPermissions,
    val counts: AccountCounts,
    val guestAvatarUrl: String?,
    val notice: ServerNotice?,
)

internal fun JsonRow.accountStatus(): AccountStatus? {
    val user = row("user") ?: return null
    val counts = row("counts")
    return AccountStatus(
        author =
            Author(
                id = user.id("id") ?: return null,
                username = user.string("username").orEmpty(),
                displayName = user.string("display_name"),
                avatarUrl = user.text("avatar_url"),
                avatarUrlLarge = user.text("avatar_url_large"),
                isVerified = user.flag("is_verified", or = false),
            ),
        permissions =
            MemberPermissions(
                isPlus = user.flag("plus_active", or = false),
                isEmailVerified = user.flag("email_verified", or = false),
            ),
        counts =
            AccountCounts(
                unreadMessages = counts?.int("unread_messages") ?: 0,
                unreadNotifications = counts?.int("unread_notifications") ?: 0,
                followRequests = counts?.int("pending_follow_requests") ?: 0,
                questions = counts?.int("pending_inbox") ?: 0,
                archivedQuestions = counts?.int("archived") ?: 0,
                sentQuestions = counts?.int("sent") ?: 0,
            ),
        guestAvatarUrl = text("guest_avatar_url"),
        notice = row("web_modal")?.webPage() ?: row("dialog")?.dialog(),
    )
}

private fun JsonRow.webPage(): ServerNotice? = ServerNotice.WebPage(
    id = id("id") ?: return null,
    url = text("url") ?: return null,
    title = text("title"),
    showsHeader = flag("show_header", or = false),
    closesByPage = flag("manual_close", or = false),
    closableAfter = (int("show_close_after") ?: 0).coerceIn(0, 60),
)

private fun JsonRow.dialog(): ServerNotice? = ServerNotice.Dialog(
    id = id("id") ?: return null,
    title = text("title"),
    body = text("body"),
    buttonLabel = text("button_label"),
    buttonUrl = text("button_url"),
    isDismissible = flag("dismissible", or = true),
)
