package me.onvo.shared.people

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import me.onvo.design.controls.ConfirmDialog
import me.onvo.design.controls.IconButton
import me.onvo.design.controls.IconButtonSurface
import me.onvo.design.controls.MenuEntry
import me.onvo.design.controls.OnvoMenu
import me.onvo.design.controls.contextMenu
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.domain.people.Author
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.ReportKind
import me.onvo.navigation.Route
import me.onvo.navigation.Sheet
import me.onvo.navigation.SignInReason

/**
 * What a long press on a person offers in every list: follow, message, share, block and report.
 * TalkBack offers the same as actions of the row.
 *
 * @param onLeave closes the sheet the list is in, before another page opens.
 */
@Composable
fun Modifier.personMenu(
    person: Author,
    onLeave: () -> Unit = {},
): Modifier = if (person.isGuest) this else contextMenu(personMenuEntries(person, onLeave = onLeave))

/** The same menu behind a button with three dots, for a profile or the head of a chat. */
@Composable
fun PersonMenuButton(
    person: Author,
    modifier: Modifier = Modifier,
    surface: IconButtonSurface = IconButtonSurface.Plain,
    extra: List<MenuEntry> = emptyList(),
    onBlocked: () -> Unit = {},
) {
    if (person.isGuest) return
    var isOpen by remember { mutableStateOf(false) }
    Box(modifier) {
        IconButton(OnvoIcon.More, tr("people.menu", "name" to person.name), { isOpen = true }, surface = surface)
        OnvoMenu(isOpen, { isOpen = false }, personMenuEntries(person, extra, onBlocked = onBlocked))
    }
}

/**
 * The entries themselves, for a place that mixes them with its own. The questions before blocking
 * and unfollowing are part of it, so call it where it stays in the composition.
 *
 * @param extra stands between what is about both people and the ways to keep somebody away.
 */
@Composable
fun personMenuEntries(
    person: Author,
    extra: List<MenuEntry> = emptyList(),
    onLeave: () -> Unit = {},
    onBlocked: () -> Unit = {},
): List<MenuEntry> {
    val actions = rememberPeopleActions()
    val navigator = LocalNavigator.current
    val follow = rememberFollowControl(person)
    var isBlocking by remember(person.id) { mutableStateOf(false) }
    if (follow.isAsking) UnfollowDialog(person, onConfirm = follow::unfollow, onDismiss = follow::stopAsking)
    if (isBlocking) {
        BlockDialog(person, onDismiss = { isBlocking = false }) {
            actions.setBlocked(person, true) { if (it == PeopleOutcome.Done) onBlocked() }
        }
    }

    val relation = follow.relation
    val followEntry =
        when (relation) {
            Relation.None -> MenuEntry(tr("profile.follow.follow"), OnvoIcon.PersonPlus, onClick = follow::tap)
            Relation.Requested -> MenuEntry(tr("privacy.cancel"), OnvoIcon.PersonMinus, onClick = follow::tap)
            Relation.Following -> MenuEntry(tr("profile.unfollow.action"), OnvoIcon.PersonMinus, onClick = follow::tap)
            Relation.Self, Relation.Blocked -> null
        }
    val message =
        MenuEntry(tr("dm.message"), OnvoIcon.Chat) {
            navigator.asMember(SignInReason.Messages) {
                onLeave()
                navigator.open(Route.Direct(person.handle))
            }
        }
    val share =
        MenuEntry(tr("profile.share"), OnvoIcon.Share) {
            onLeave()
            navigator.present(Sheet.Share(actions.shareItem(person)))
        }
    val block =
        if (relation == Relation.Blocked) {
            MenuEntry(tr("profile.unblock"), OnvoIcon.Hand, startsSection = true) { actions.setBlocked(person, false) }
        } else {
            MenuEntry(tr("profile.block"), OnvoIcon.Ban, isDestructive = true, startsSection = true) {
                navigator.asMember(SignInReason.General) { isBlocking = true }
            }
        }
    val report =
        MenuEntry(tr("profile.report"), OnvoIcon.Flag, isDestructive = true) {
            // On top of the list, which can be a sheet itself.
            navigator.asMember(SignInReason.General) { navigator.present(Sheet.Report(ReportKind.User, person.id)) }
        }
    return buildList {
        followEntry?.let(::add)
        if (followEntry != null) add(message)
        add(share)
        addAll(extra)
        if (relation != Relation.Self) {
            add(block)
            add(report)
        }
    }
}

/** Asks before unfollowing a private account, because coming back needs an approval. */
@Composable
fun UnfollowDialog(
    person: Author,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) = ConfirmDialog(
    title = tr("profile.unfollow.title", "username" to person.username),
    message = tr("profile.unfollow.text"),
    confirmTitle = tr("profile.unfollow.action"),
    onConfirm = onConfirm,
    onDismiss = onDismiss,
    isDestructive = true,
)

@Composable
fun BlockDialog(
    person: Author,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) = ConfirmDialog(
    title = tr("confirm.blockTitle", "username" to person.username),
    message = tr("confirm.blockBody"),
    confirmTitle = tr("confirm.block"),
    onConfirm = onConfirm,
    onDismiss = onDismiss,
    isDestructive = true,
)

/** Asks before taking somebody out of the own followers. */
@Composable
fun RemoveFollowerDialog(
    person: Author,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) = ConfirmDialog(
    title = tr("privacy.removeTitle", "username" to person.username),
    message = null,
    confirmTitle = tr("privacy.remove"),
    onConfirm = onConfirm,
    onDismiss = onDismiss,
    isDestructive = true,
)
