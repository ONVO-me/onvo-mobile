package me.onvo.data.session

import kotlinx.collections.immutable.toImmutableList
import me.onvo.data.api.JsonRow
import me.onvo.data.people.affiliation
import me.onvo.domain.live.AccountCounts
import me.onvo.domain.people.Author
import me.onvo.domain.session.MemberPermissions
import me.onvo.domain.session.ServerNotice
import me.onvo.domain.session.WebPresentation

/** `GET auth/status`: who is signed in, and the numbers of the badges. */
internal data class AccountStatus(
    val author: Author,
    val permissions: MemberPermissions,
    val counts: AccountCounts,
    val guestAvatarUrl: String?,
    val webPage: ServerNotice.WebPage?,
    val dialog: ServerNotice.Dialog?,
) {
    val notice: ServerNotice? get() = webPage ?: dialog
}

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
                membershipBadge = user.text("membership_badge"),
                creatorBadge = user.text("creator_badge"),
                storyRing = user.text("story_ring"),
                badges = user.texts("badges").toImmutableList(),
                isBusiness = user.text("account_type") == "business",
                affiliation = user.row("affiliation")?.let { try { it.affiliation() } catch (_: IllegalArgumentException) { null } },
            ),
        permissions =
            MemberPermissions(
                isPlus = user.flag("plus_active", or = false),
                isEmailVerified = user.flag("email_verified", or = false),
                profileSetupRequired = user.flag("profile_setup_required", or = false),
                hasLogin = user.flag("has_login", or = true),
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
        webPage = row("web_modal")?.webPage(),
        dialog = row("dialog")?.dialog(),
    )
}

internal fun JsonRow.webPage(): ServerNotice.WebPage? {
    val id = id("id") ?: return null
    val url =
        text("url")?.takeIf {
            it.startsWith("https://", ignoreCase = true) || it.startsWith("http://", ignoreCase = true)
        } ?: return null
    return ServerNotice.WebPage(
        id = id,
        url = url,
        title = text("title"),
        showsHeader = flag("show_header", or = false),
        closesByPage = flag("manual_close", or = false),
        closableAfter = (int("show_close_after") ?: 0).coerceIn(0, 15),
        presentation = WebPresentation.of(text("presentation")),
        heightPercent = int("height")?.takeIf { it in 20..95 },
        knowsViewer = flag("knows_viewer", or = false),
        maxImpressions = (int("max_impressions") ?: 1).coerceAtLeast(1),
    )
}

private fun JsonRow.dialog(): ServerNotice.Dialog? = ServerNotice.Dialog(
    id = id("id") ?: return null,
    title = text("title"),
    body = text("body"),
    buttonLabel = text("button_label"),
    buttonUrl = text("button_url"),
    isDismissible = flag("dismissible", or = true),
)
