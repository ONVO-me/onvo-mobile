package me.onvo.feature.inbox.groups

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.onvo.core.error.text
import me.onvo.design.components.ActionRow
import me.onvo.design.components.EmptyArt
import me.onvo.design.components.EmptyState
import me.onvo.design.components.GroupedSection
import me.onvo.design.components.Hint
import me.onvo.design.components.PullToRefresh
import me.onvo.design.components.SkeletonRow
import me.onvo.design.components.ToggleRow
import me.onvo.design.components.skeleton
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ConfirmDialog
import me.onvo.design.controls.IconButton
import me.onvo.design.controls.LocalToasts
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.OnvoPage
import me.onvo.design.controls.OnvoTopBar
import me.onvo.design.controls.rememberTopBarState
import me.onvo.design.haptics.Haptic
import me.onvo.design.haptics.rememberHaptics
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.media.GroupAvatar
import me.onvo.design.text.tr
import me.onvo.design.text.trPlural
import me.onvo.design.theme.LocalLanguage
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.chats.ChatGroup
import me.onvo.domain.people.Author
import me.onvo.feature.inbox.list.column
import me.onvo.feature.inbox.list.leavingText
import me.onvo.navigation.AppTab
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.Route
import me.onvo.shared.people.PersonRow
import me.onvo.shared.people.handle
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/** Who is in a group, and what can be changed about it. */
@Composable
fun GroupInfoRoot(id: String) {
    val model = koinViewModel<GroupInfoViewModel>(key = id) { parametersOf(id) }
    val state by model.state.collectAsStateWithLifecycle()
    val navigator = LocalNavigator.current
    val toasts = LocalToasts.current
    val haptics = rememberHaptics()
    val language by rememberUpdatedState(LocalLanguage.current)
    LifecycleStartEffect(model) {
        model.onIntent(GroupInfoIntent.Visible(true))
        onStopOrDispose { model.onIntent(GroupInfoIntent.Visible(false)) }
    }
    LaunchedEffect(model) {
        model.effects.collect { effect ->
            when (effect) {
                GroupInfoEffect.OpenChat -> navigator.open(Route.Group(id))
                GroupInfoEffect.Left -> {
                    haptics.play(Haptic.Warning)
                    // The chat below this page is gone too, so the way back is the list.
                    navigator.open(null, AppTab.Inbox)
                }
                is GroupInfoEffect.Refused -> {
                    haptics.play(Haptic.Failure)
                    toasts.error(effect.error.text())
                }
            }
        }
    }
    GroupInfoScreen(
        state = state,
        onIntent = model::onIntent,
        onBack = navigator::back,
        onPerson = { navigator.open(Route.Profile(it.handle)) },
        onHome = { navigator.open(null, AppTab.Inbox) },
    )
    if (state.isAdding) GroupEditorSheet(id, onDismiss = { model.onIntent(GroupInfoIntent.SetAdding(false)) })
}

@Composable
internal fun GroupInfoScreen(
    state: GroupInfoState,
    onIntent: (GroupInfoIntent) -> Unit,
    onBack: () -> Unit,
    onPerson: (Author) -> Unit,
    onHome: () -> Unit,
    list: LazyListState = rememberLazyListState(),
) {
    val group = state.group
    OnvoPage(
        topBar = {
            OnvoTopBar(
                title = if (group == null) tr("inbox.group.members") else group.name,
                onBack = onBack,
                state = rememberTopBarState(list),
            )
        },
    ) { padding ->
        PullToRefresh(state.isRefreshing, { onIntent(GroupInfoIntent.Refresh) }, topInset = padding.calculateTopPadding()) {
            LazyColumn(
                Modifier.fillMaxSize(),
                state = list,
                contentPadding = padding,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                when (state.phase) {
                    GroupInfoState.Phase.Loading ->
                        items(7) { SkeletonRow(Modifier.column().skeleton().padding(vertical = 9.dp), avatar = 46.dp) }
                    GroupInfoState.Phase.Failed -> item { Failure { onIntent(GroupInfoIntent.Refresh) } }
                    GroupInfoState.Phase.Gone -> item { Gone(onHome) }
                    GroupInfoState.Phase.Ready -> if (group != null) page(state, group, onIntent, onPerson)
                }
            }
        }
    }
    Question(state.question, onIntent)
}

private fun LazyListScope.page(
    state: GroupInfoState,
    group: ChatGroup,
    onIntent: (GroupInfoIntent) -> Unit,
    onPerson: (Author) -> Unit,
) {
    val side = Modifier.padding(horizontal = OnvoSpacing.page)
    item("head") { Head(group, side.column()) }
    item("settings") { Settings(state, group, onIntent, side.column()) }
    if (state.shares.isNotEmpty()) {
        item("shares") { SharedGames(state.shares, { onIntent(GroupInfoIntent.OpenShare(it)) }, Modifier.column()) }
    }
    item("members-title") {
        Text(
            trPlural("inbox.group.memberCount", group.members.size),
            side.column().padding(top = OnvoSpacing.xl, bottom = OnvoSpacing.xs).semantics { heading() },
            style = OnvoTheme.type.title2,
        )
    }
    items(state.members, key = { it.id }, contentType = { "member" }) { person ->
        Member(
            person,
            state,
            { onPerson(person) },
            { onIntent(GroupInfoIntent.AskRemove(person)) },
            Modifier.animateItem().then(side).column(),
        )
    }
    item("leave") {
        OnvoButton(
            tr("inbox.group.leave"),
            { onIntent(GroupInfoIntent.AskLeave) },
            side.column().padding(vertical = OnvoSpacing.xl),
            icon = OnvoIcon.SignOut,
            kind = ButtonKind.Destructive,
            fullWidth = true,
            isLoading = state.isLeaving,
        )
    }
}

@Composable
private fun Head(
    group: ChatGroup,
    modifier: Modifier,
) {
    val quiet = OnvoTheme.colors.textSecondary
    Column(
        modifier.padding(vertical = OnvoSpacing.xl).semantics(mergeDescendants = true) {},
        verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        GroupAvatar(group.members.map { it.avatarUrl.orEmpty() }.filter { it.isNotEmpty() }, size = 104.dp)
        Text(
            group.name,
            Modifier.padding(top = OnvoSpacing.sm).semantics { heading() },
            style = OnvoTheme.type.largeTitle,
            textAlign = TextAlign.Center,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(OnvoIcon.Lock, null, size = 15.dp, tint = quiet)
            Text(tr("inbox.group.private"), style = OnvoTheme.type.meta, color = quiet)
        }
    }
}

@Composable
private fun Settings(
    state: GroupInfoState,
    group: ChatGroup,
    onIntent: (GroupInfoIntent) -> Unit,
    modifier: Modifier,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md)) {
        GroupedSection {
            ToggleRow(tr("inbox.row.mute"), group.muted, { onIntent(GroupInfoIntent.SetMuted(it)) }, icon = OnvoIcon.BellOff)
            if (state.canAdd) {
                ActionRow(tr("inbox.group.add"), { onIntent(GroupInfoIntent.SetAdding(true)) }, icon = OnvoIcon.PersonPlus)
            }
        }
        if (state.isOwner && state.isFull) Hint(tr("inbox.group.full", "max" to ChatGroup.MAX_MEMBERS), icon = OnvoIcon.People)
    }
}

@Composable
private fun Member(
    person: Author,
    state: GroupInfoState,
    onOpen: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier,
) {
    val isOwner = person.id == state.group?.ownerId
    PersonRow(person, modifier, onClick = onOpen, hasMenu = person.id != state.me) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            if (person.id == state.me) Label(tr("inbox.group.you"))
            if (isOwner) Label(tr("inbox.group.owner"))
            if (state.canRemove(person)) {
                IconButton(
                    OnvoIcon.PersonMinus,
                    tr("inbox.group.unpick", "name" to person.name),
                    onRemove,
                    tint = OnvoTheme.colors.textSecondary,
                )
            }
        }
    }
}

@Composable
private fun Label(text: String) {
    Text(
        text,
        Modifier.background(OnvoTheme.colors.fill, OnvoShape.pill).padding(horizontal = 10.dp, vertical = 4.dp),
        style = OnvoTheme.type.caption.copy(fontWeight = OnvoTheme.type.label.fontWeight),
        color = OnvoTheme.colors.textSecondary,
        maxLines = 1,
    )
}

@Composable
private fun Failure(onRetry: () -> Unit) {
    EmptyState(art = EmptyArt.Broken, title = tr("inbox.chat.loadFailed"), modifier = Modifier.padding(top = OnvoSpacing.xxl)) {
        OnvoButton(tr("dm.retry"), onRetry, icon = OnvoIcon.Refresh, kind = ButtonKind.Secondary)
    }
}

@Composable
private fun Gone(onHome: () -> Unit) {
    EmptyState(art = EmptyArt.Locked, title = tr("inbox.group.gone"), modifier = Modifier.padding(top = OnvoSpacing.xxl)) {
        OnvoButton(tr("inbox.question.back"), onHome, kind = ButtonKind.Secondary)
    }
}

@Composable
private fun Question(
    question: GroupInfoState.Question?,
    onIntent: (GroupInfoIntent) -> Unit,
) {
    if (question == null) return
    val title =
        when (question) {
            is GroupInfoState.Question.Leave -> tr("inbox.group.leave")
            is GroupInfoState.Question.Remove -> tr("inbox.group.remove")
        }
    ConfirmDialog(
        title = title,
        message =
            when (question) {
                is GroupInfoState.Question.Leave -> leavingText(question.meaning)
                is GroupInfoState.Question.Remove -> tr("inbox.group.removeText", "username" to question.person.username)
            },
        confirmTitle = title,
        onConfirm = { onIntent(GroupInfoIntent.Confirm) },
        onDismiss = { onIntent(GroupInfoIntent.Cancel) },
        isDestructive = true,
    )
}
