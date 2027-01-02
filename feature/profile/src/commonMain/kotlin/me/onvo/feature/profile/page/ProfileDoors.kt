package me.onvo.feature.profile.page

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import me.onvo.core.format.ContentLink
import me.onvo.core.text.Strings
import me.onvo.design.controls.LocalToasts
import me.onvo.design.controls.ToastCenter
import me.onvo.design.haptics.Haptic
import me.onvo.design.haptics.Haptics
import me.onvo.design.haptics.rememberHaptics
import me.onvo.domain.games.Game
import me.onvo.domain.people.Author
import me.onvo.domain.people.Profile
import me.onvo.domain.play.PlayCenter
import me.onvo.domain.session.SessionStore
import me.onvo.domain.session.member
import me.onvo.feature.profile.page.ProfileContract.Presence
import me.onvo.navigation.ComposeDraft
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.Navigator
import me.onvo.navigation.PublicAddress
import me.onvo.navigation.Route
import me.onvo.navigation.ShareItem
import me.onvo.navigation.SharePerson
import me.onvo.navigation.Sheet
import me.onvo.navigation.SignInReason
import me.onvo.platform.system.Clipboard
import org.koin.compose.koinInject

/** Everything on a profile that leads somewhere else. The defaults do nothing, for pictures of the screen. */
@Stable
class ProfileDoors(
    val game: (Game) -> Unit = {},
    val story: (ProfileStories, Author) -> Unit = { _, _ -> },
    val room: (Presence) -> Unit = {},
    val content: (ContentLink) -> Unit = {},
    /** A link of the profile, or a mail address. */
    val address: (String) -> Unit = {},
    val web: (username: String) -> Unit = {},
    val share: (Profile) -> Unit = {},
    /** [says] is for places that do not show themselves that something was copied. */
    val copyLink: (username: String, says: Boolean) -> Unit = { _, _ -> },
    val copyHandle: (Author) -> Unit = {},
    val followers: (username: String) -> Unit = {},
    val following: (username: String) -> Unit = {},
    val requests: () -> Unit = {},
    val ask: () -> Unit = {},
    val write: () -> Unit = {},
    val photo: () -> Unit = {},
    /** The address that opens a profile everywhere. */
    val publicUrl: (username: String) -> String = { "https://onvo.me/$it" },
)

@Composable
internal fun rememberProfileDoors(
    clipboard: Clipboard,
    play: PlayCenter,
    address: PublicAddress,
    onAsk: () -> Unit,
    session: SessionStore = koinInject(),
): ProfileDoors {
    val navigator = LocalNavigator.current
    val toasts = LocalToasts.current
    val haptics = rememberHaptics()
    return remember(navigator, toasts, haptics, clipboard, play, address, session) {
        profileDoors(navigator, toasts, haptics, clipboard, play, address, session, onAsk)
    }
}

private fun profileDoors(
    navigator: Navigator,
    toasts: ToastCenter,
    haptics: Haptics,
    clipboard: Clipboard,
    play: PlayCenter,
    address: PublicAddress,
    session: SessionStore,
    onAsk: () -> Unit,
) = ProfileDoors(
    game = { navigator.open(Route.Game(it.id)) },
    story = { stories, person -> navigator.present(Sheet.Story(stories.first, stories.order, owner = person.username)) },
    room = { if (it.isInside) play.expand() else navigator.present(Sheet.RoomPreview(it.game.id, it.room.room.id)) },
    content = { link ->
        when (link) {
            is ContentLink.Mention -> navigator.open(Route.Profile(link.username))
            is ContentLink.Game -> navigator.open(Route.Game(link.game))
            is ContentLink.Web -> navigator.openUrl(link.url)
            // There is no page for a tag, so the bio leaves them as text.
            is ContentLink.Hashtag -> Unit
        }
    },
    address = navigator::openUrl,
    web = { navigator.present(Sheet.Page(address.profile(it))) },
    share = {
        val isOwn = session.state.value.member?.id == it.id
        navigator.present(Sheet.Share(it.shareItem(address.profile(it.username), isOwn = isOwn)))
    },
    copyLink = { username, says ->
        clipboard.copy(address.profile(username))
        haptics.play(Haptic.Success)
        if (says) toasts.success(Strings.text("share.copied"))
    },
    copyHandle = {
        clipboard.copy("@${it.username}")
        haptics.play(Haptic.Success)
        toasts.success(Strings.text("profile.handleCopied"))
    },
    followers = { username -> navigator.asMember(SignInReason.Follow) { navigator.open(Route.Followers(username)) } },
    following = { username -> navigator.asMember(SignInReason.Follow) { navigator.open(Route.Following(username)) } },
    requests = { navigator.open(Route.FollowRequests) },
    ask = onAsk,
    write = { navigator.present(Sheet.Compose(ComposeDraft())) },
    photo = { navigator.present(Sheet.Compose(ComposeDraft(startsWithPhotos = true))) },
    publicUrl = address::profile,
)

internal fun Profile.shareItem(
    url: String,
    isOwn: Boolean = false,
) = ShareItem(
    kind = ShareItem.Kind.Profile,
    author =
        SharePerson(
            username = username,
            name = name,
            avatarUrl = avatarUrl,
            avatarUrlLarge = avatarUrlLarge,
            isVerified = isVerified,
            membershipBadge = author.membershipBadge,
            creatorBadge = author.creatorBadge,
            badges = author.badges,
        ),
    url = url,
    text = bio?.trim()?.ifEmpty { null },
    isOwn = isOwn,
)
