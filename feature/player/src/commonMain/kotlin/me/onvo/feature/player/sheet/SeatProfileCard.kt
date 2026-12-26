package me.onvo.feature.player.sheet

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import me.onvo.core.format.OnvoFormat
import me.onvo.core.result.AppResult
import me.onvo.design.components.ActionRow
import me.onvo.design.components.EmptyState
import me.onvo.design.components.GroupedSection
import me.onvo.design.components.Hint
import me.onvo.design.components.SkeletonLine
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.IconButton
import me.onvo.design.controls.IconButtonSurface
import me.onvo.design.controls.MenuEntry
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.SheetHeader
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.media.Avatar
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.people.PeopleRepository
import me.onvo.domain.people.Profile
import me.onvo.feature.player.room.PersonName
import me.onvo.feature.player.room.SeatActions
import me.onvo.feature.player.room.seatMenu
import me.onvo.feature.player.session.PlayerPanel
import me.onvo.feature.player.ui.PlayerIntent
import me.onvo.feature.player.ui.PlayerReport
import me.onvo.feature.player.ui.PlayerState
import me.onvo.feature.player.ui.PlayerText
import me.onvo.feature.player.ui.author
import me.onvo.feature.player.ui.name
import me.onvo.feature.player.ui.photo
import me.onvo.play.contract.RoomChatTarget
import me.onvo.play.contract.RoomMember
import me.onvo.play.contract.RoomPerson
import me.onvo.shared.people.FollowButton
import me.onvo.shared.people.FollowStyle
import me.onvo.shared.people.rememberPeopleActions
import org.koin.mp.KoinPlatform

/** The public account behind a seat. */
internal sealed interface SeatAccount {
    data object Loading : SeatAccount

    data object Failed : SeatAccount

    data class Loaded(
        val profile: Profile,
    ) : SeatAccount
}

/** The person behind a seat, over the running game. */
@Composable
internal fun SeatProfileCard(
    state: PlayerState,
    seat: String,
    prompts: PanelPrompts,
    close: () -> Unit,
    onIntent: (PlayerIntent) -> Unit,
) {
    val person = state.person(seat)
    // They left the room, or hid themselves.
    val send by rememberUpdatedState(onIntent)
    LaunchedEffect(person == null) { if (person == null) send(PlayerIntent.Back) }
    Column(Modifier.fillMaxWidth()) {
        SheetHeader(
            tr("player.profile.title"),
            onClose = close,
            leading =
                if (state.chrome.back == null) {
                    null
                } else {
                    {
                        IconButton(
                            OnvoIcon.ChevronLeft,
                            tr("player.a11y.back"),
                            { onIntent(PlayerIntent.Back) },
                            surface = IconButtonSurface.Fill,
                            size = 34.dp,
                        )
                    }
                },
        )
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (person != null) {
                PanelPage { Card(state, seat, person, prompts, onIntent) }
            } else {
                Box(Modifier.verticalScroll(rememberScrollState())) {
                    EmptyState(tr("player.profile.unavailable"), icon = OnvoIcon.Person)
                }
            }
        }
        CommandError(state, onIntent)
    }
}

@Composable
private fun Card(
    state: PlayerState,
    seat: String,
    person: RoomPerson,
    prompts: PanelPrompts,
    onIntent: (PlayerIntent) -> Unit,
) {
    val member = state.room?.member(seat)
    // A guest, or hidden in this room. Nothing here may tell who is looking, so nothing is loaded.
    val isHidden = !state.session.hasAccount || state.room?.me?.anonymous == true
    val account = rememberAccount(person.id, isLoaded = !isHidden)
    val profile = (account.value as? SeatAccount.Loaded)?.profile
    val isBlocked = profile?.isBlocked == true || state.isBlocked(seat)
    val isMe = seat == state.room?.selfID
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(OnvoSpacing.md), Alignment.CenterHorizontally) {
        Avatar(person.photo, person.name, size = 92.dp)
        Column(verticalArrangement = Arrangement.spacedBy(3.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            PersonName(person.name, person, Modifier.semantics { heading() }, OnvoTheme.type.title, wraps = true)
            Text(PlayerText.handle(person.username), color = OnvoTheme.colors.textSecondary, style = OnvoTheme.type.callout)
            val room = state.room
            if (member != null && room != null) {
                Text(
                    PlayerText.seat(member, room),
                    color = OnvoTheme.colors.textTertiary,
                    style = OnvoTheme.type.meta,
                    textAlign = TextAlign.Center,
                )
            }
        }
        if (!isHidden) AccountDetails(account)
    }
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(OnvoSpacing.md), Alignment.CenterHorizontally) {
        MainActions(state, member, person, canFollow = profile != null && !isBlocked && !isMe, onIntent)
        when {
            isBlocked -> Unit
            isHidden -> Hint(tr("player.profile.hiddenNote"), icon = OnvoIcon.Incognito)
            else -> {
                OnvoButton(
                    tr("player.profile.openFull"),
                    { onIntent(PlayerIntent.OpenProfile(person)) },
                    kind = ButtonKind.Plain,
                    fullWidth = true,
                )
                Hint(tr("player.profile.leaveGame"))
            }
        }
    }
    if (member != null) RoomActions(state, member, person.name, prompts, onIntent)
    if (isMe) return
    Column(Modifier.fillMaxWidth()) {
        if (state.session.hasAccount) BlockButton(person, isBlocked, prompts)
        OnvoButton(
            tr("player.profile.report"),
            { prompts.report = PlayerReport.OfPlayer(person) },
            icon = OnvoIcon.Flag,
            kind = ButtonKind.Plain,
            fullWidth = true,
        )
    }
}

@Composable
private fun BlockButton(
    person: RoomPerson,
    isBlocked: Boolean,
    prompts: PanelPrompts,
) {
    val people = rememberPeopleActions()
    val relationships by people.relationships.collectAsStateWithLifecycle()
    OnvoButton(
        if (isBlocked) tr("profile.unblock") else tr("postMenu.block", "username" to person.username),
        { if (isBlocked) people.setBlocked(person.author, false) else prompts.blocking = person },
        icon = if (isBlocked) OnvoIcon.Hand else OnvoIcon.Ban,
        kind = ButtonKind.Plain,
        fullWidth = true,
        isLoading = relationships.isBusy(person.id),
    )
}

private class AccountHolder(
    val value: SeatAccount,
    val retry: () -> Unit,
)

@Composable
private fun rememberAccount(
    id: String,
    isLoaded: Boolean,
): AccountHolder {
    // Null in pictures of screens, where no app is running.
    val people = remember { KoinPlatform.getKoinOrNull()?.getOrNull<PeopleRepository>() }
    var hasFailed by remember(id) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val load =
        suspend {
            if (people != null) {
                hasFailed = false
                hasFailed = people.load(id) is AppResult.Failure
            }
        }
    LaunchedEffect(id, isLoaded) { if (isLoaded) load() }
    val profile by produceState(people?.peek(id), id, people) { people?.observe(id)?.collect { value = it } }
    val shown =
        when (val known = profile) {
            null -> if (hasFailed) SeatAccount.Failed else SeatAccount.Loading
            else -> SeatAccount.Loaded(known)
        }
    return AccountHolder(shown) { scope.launch { load() } }
}

@Composable
private fun AccountDetails(account: AccountHolder) {
    when (val shown = account.value) {
        SeatAccount.Loading -> SkeletonLine(width = 200.dp)
        SeatAccount.Failed ->
            Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(tr("player.profile.failed"), color = OnvoTheme.colors.textSecondary, style = OnvoTheme.type.meta)
                OnvoButton(
                    tr("player.profile.retry"),
                    account.retry,
                    icon = OnvoIcon.Refresh,
                    kind = ButtonKind.Secondary,
                    size = ButtonSize.Small,
                )
            }
        is SeatAccount.Loaded -> {
            val profile = shown.profile
            if (profile.isBlocked) {
                Text(tr("player.profile.unavailable"), color = OnvoTheme.colors.textSecondary, style = OnvoTheme.type.callout)
                return
            }
            profile.bio?.takeIf { it.isNotBlank() }?.let {
                Text(
                    it,
                    color = OnvoTheme.colors.text,
                    style = OnvoTheme.type.callout.copy(textDirection = TextDirection.Content),
                    textAlign = TextAlign.Center,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.xl)) {
                Count(profile.counts.followers, tr("player.profile.followers"))
                Count(profile.counts.following, tr("player.profile.followingTab"))
            }
        }
    }
}

@Composable
private fun Count(
    value: Int,
    label: String,
) = Column(Modifier.semantics(mergeDescendants = true) {}, horizontalAlignment = Alignment.CenterHorizontally) {
    Text(OnvoFormat.compact(value), color = OnvoTheme.colors.text, style = OnvoTheme.type.headline)
    Text(label, color = OnvoTheme.colors.textSecondary, style = OnvoTheme.type.caption)
}

@Composable
private fun MainActions(
    state: PlayerState,
    member: RoomMember?,
    person: RoomPerson,
    canFollow: Boolean,
    onIntent: (PlayerIntent) -> Unit,
) {
    val room = state.room
    val canMessage =
        member != null &&
            room != null &&
            !room.audience.managed &&
            SeatActions.of(member, room, hasProfile = true, isBlocked = state.isBlocked(member.id)).message
    if (!canFollow && !canMessage) return
    AdaptiveRow(if (canFollow && canMessage) 2 else 1) { index, modifier ->
        if (canFollow && index == 0) {
            FollowButton(person.author, modifier, FollowStyle.Profile)
        } else if (member != null) {
            OnvoButton(
                tr("player.profile.message"),
                {
                    onIntent(PlayerIntent.Conversation(RoomChatTarget.Direct(member.id)))
                    onIntent(PlayerIntent.Show(PlayerPanel.Chat))
                },
                modifier,
                OnvoIcon.Chat,
                ButtonKind.Secondary,
                ButtonSize.Large,
            )
        }
    }
}

/** What the menu of the seat offers in the room, as rows. */
@Composable
private fun RoomActions(
    state: PlayerState,
    member: RoomMember,
    name: String,
    prompts: PanelPrompts,
    onIntent: (PlayerIntent) -> Unit,
) {
    val room = state.room ?: return
    val entries = seatMenu(state, room, member, name, prompts, onIntent, isCard = true)
    for (section in entries.sections()) {
        GroupedSection(isRaised = true) {
            for (entry in section) {
                ActionRow(entry.title, entry.onClick, icon = entry.icon, isDestructive = entry.isDestructive, enabled = entry.isEnabled) {
                    if (entry.isChecked == true) Icon(OnvoIcon.Check, null, size = 18.dp, tint = OnvoTheme.colors.accent)
                }
            }
        }
    }
}

private fun List<MenuEntry>.sections(): List<List<MenuEntry>> {
    val sections = mutableListOf<MutableList<MenuEntry>>()
    for (entry in this) {
        if (entry.startsSection || sections.isEmpty()) sections += mutableListOf<MenuEntry>()
        sections.last() += entry
    }
    return sections
}
