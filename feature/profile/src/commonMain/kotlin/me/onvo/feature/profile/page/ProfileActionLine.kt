package me.onvo.feature.profile.page

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import me.onvo.design.components.isLargeText
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.IconButton
import me.onvo.design.controls.IconButtonSurface
import me.onvo.design.controls.MenuEntry
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.OnvoMenu
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.domain.people.Author
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.ReportKind
import me.onvo.navigation.Route
import me.onvo.navigation.Sheet
import me.onvo.navigation.SignInReason
import me.onvo.shared.people.BlockDialog
import me.onvo.shared.people.FollowButton
import me.onvo.shared.people.FollowStyle
import me.onvo.shared.people.rememberPeopleActions

/** The buttons of the own profile. */
@Composable
internal fun OwnActions(modifier: Modifier = Modifier) {
    val navigator = LocalNavigator.current
    ActionLine(
        modifier,
        first = {
            OnvoButton(
                tr("profile.editShort"),
                { navigator.present(Sheet.EditProfile) },
                it,
                icon = OnvoIcon.Pencil,
                kind = ButtonKind.Secondary,
                fullWidth = true,
            )
        },
        second = {
            OnvoButton(
                tr("profile.share"),
                { navigator.present(Sheet.MyLink) },
                it,
                icon = OnvoIcon.Share,
                kind = ButtonKind.Secondary,
                fullWidth = true,
            )
        },
        end = null,
    )
}

/** What the menu of somebody else's profile offers besides following. */
internal class ProfileMenu(
    val onAsk: () -> Unit,
    val onShare: () -> Unit,
    val onCopyLink: () -> Unit,
    val onOpenPublic: (() -> Unit)? = null,
    /** Null without people like this one. */
    val suggestedTitle: String?,
    val onSuggested: () -> Unit,
    /** Null while a tap on the face shows the photo anyway. */
    val onPhoto: (() -> Unit)?,
)

/** The buttons on somebody else's profile. */
@Composable
internal fun OtherActions(
    person: Author,
    isBlocked: Boolean,
    isMember: Boolean,
    menu: ProfileMenu,
    onFollowed: () -> Unit,
    onGone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val navigator = LocalNavigator.current
    var isOpen by remember { mutableStateOf(false) }
    var isBlocking by remember { mutableStateOf(false) }
    val people = rememberPeopleActions()
    val followHint = guestHint(isMember, "profile.follow.signIn", person)
    val messageHint = guestHint(isMember, "profile.message.signIn", person)
    ActionLine(
        modifier,
        first = { FollowButton(person, it.then(followHint), FollowStyle.Profile, onFollow = onFollowed, onGone = onGone) },
        second =
            if (isBlocked) {
                null
            } else {
                {
                    OnvoButton(
                        tr("dm.message"),
                        { navigator.asMember(SignInReason.Messages) { navigator.open(Route.Direct(person.username)) } },
                        it.then(messageHint),
                        icon = OnvoIcon.Chat,
                        kind = ButtonKind.Inverse,
                        fullWidth = true,
                    )
                }
            },
        end = {
            Box {
                IconButton(OnvoIcon.More, tr("inbox.more"), { isOpen = true }, surface = IconButtonSurface.Fill)
                OnvoMenu(
                    isOpen,
                    { isOpen = false },
                    entries(
                        menu,
                        isBlocked,
                        isMember,
                        onGift = { navigator.present(Sheet.Gift(person.id, person.username, person.displayName, person.avatarUrl)) },
                        onBlock = { if (isBlocked) people.setBlocked(person, false) else isBlocking = true },
                        onReport = {
                            navigator.asMember(SignInReason.General) { navigator.present(Sheet.Report(ReportKind.User, person.id)) }
                        },
                    ),
                )
            }
        },
    )
    if (isBlocking) BlockDialog(person, onDismiss = { isBlocking = false }) { people.setBlocked(person, true) }
}

/** Tells TalkBack that a guest gets to the login first. */
@Composable
private fun guestHint(
    isMember: Boolean,
    key: String,
    person: Author,
): Modifier {
    if (isMember) return Modifier
    val hint = tr(key, "username" to person.username)
    return Modifier.semantics { stateDescription = hint }
}

@Composable
private fun entries(
    menu: ProfileMenu,
    isBlocked: Boolean,
    isMember: Boolean,
    onGift: () -> Unit,
    onBlock: () -> Unit,
    onReport: () -> Unit,
): List<MenuEntry> {
    val ask = MenuEntry(tr("profile.sendAnonymous"), OnvoIcon.Incognito, onClick = menu.onAsk)
    val gift = MenuEntry(tr("crew.gift"), OnvoIcon.Gift, onClick = onGift)
    val share = MenuEntry(tr("profile.share"), OnvoIcon.Share, onClick = menu.onShare)
    val copy = MenuEntry(tr("profile.copyLink"), OnvoIcon.Link, onClick = menu.onCopyLink)
    val openPublic = menu.onOpenPublic?.let { MenuEntry(tr("profile.openPublic"), OnvoIcon.Globe, onClick = it) }
    val suggested = menu.suggestedTitle?.let { MenuEntry(tr(it), OnvoIcon.People, onClick = menu.onSuggested) }
    val photo = menu.onPhoto?.let { MenuEntry(tr("profile.viewAvatar"), OnvoIcon.PersonCircle, onClick = it) }
    val block =
        MenuEntry(
            tr(if (isBlocked) "profile.unblock" else "profile.block"),
            if (isBlocked) OnvoIcon.Hand else OnvoIcon.Ban,
            isDestructive = !isBlocked,
            startsSection = true,
            onClick = onBlock,
        )
    val report = MenuEntry(tr("profile.report"), OnvoIcon.Flag, isDestructive = true, startsSection = !isMember, onClick = onReport)
    return listOfNotNull(
        ask.takeUnless { isBlocked },
        gift.takeIf { isMember && !isBlocked },
        share,
        copy,
        openPublic,
        suggested.takeUnless { isBlocked },
        photo,
    ) + if (isMember) listOf(block, report) else listOf(report)
}

/** Buttons that share a line, and a round one after them. Large text puts them below each other. */
@Composable
private fun ActionLine(
    modifier: Modifier,
    first: @Composable (Modifier) -> Unit,
    second: (@Composable (Modifier) -> Unit)?,
    end: (@Composable () -> Unit)?,
) {
    if (isLargeText()) {
        Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm)) {
            first(Modifier.fillMaxWidth())
            second?.invoke(Modifier.fillMaxWidth())
            end?.invoke()
        }
    } else {
        Row(
            modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            first(Modifier.weight(1f))
            second?.invoke(Modifier.weight(1f))
            end?.invoke()
        }
    }
}
