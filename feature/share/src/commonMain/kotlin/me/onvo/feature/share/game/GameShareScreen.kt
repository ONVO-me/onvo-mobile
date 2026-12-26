package me.onvo.feature.share.game

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.launch
import me.onvo.core.state.LoadState
import me.onvo.design.components.Choice
import me.onvo.design.components.GrowingTextField
import me.onvo.design.components.Hint
import me.onvo.design.components.InfoNote
import me.onvo.design.components.InlineErrorState
import me.onvo.design.components.NoteTone
import me.onvo.design.components.SeatMeter
import me.onvo.design.components.SegmentedPills
import me.onvo.design.components.SkeletonList
import me.onvo.design.components.SkeletonRow
import me.onvo.design.components.isLargeText
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.LocalToasts
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.SheetHeader
import me.onvo.design.controls.pressable
import me.onvo.design.haptics.rememberHaptics
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.media.CoverImage
import me.onvo.design.text.Label
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoRadius
import me.onvo.design.theme.OnvoSize
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.games.Game
import me.onvo.domain.games.GameShareKind
import me.onvo.domain.games.SharePlan
import me.onvo.feature.share.CollectEffects
import me.onvo.feature.share.png
import me.onvo.feature.share.sheet.rememberCopied
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.ShareRoom
import me.onvo.shared.cards.game.GameWords
import me.onvo.shared.cards.invite.ShareStatusLine
import me.onvo.shared.cards.share.Parcel
import me.onvo.shared.cards.share.RecipientStrip
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/** Sends a game, an invitation or a room to people, or puts it into a post, a story or another app. */
@Composable
internal fun GameShareRoot(
    gameId: String,
    room: ShareRoom?,
) {
    val model = koinViewModel<GameShareViewModel>(key = "share.$gameId.${room?.id}") { parametersOf(gameId, room) }
    val state by model.state.collectAsStateWithLifecycle()
    val navigator = LocalNavigator.current
    val toasts = LocalToasts.current
    val haptics = rememberHaptics()
    val codeCopied = tr("invite.code.copied")
    val failed = tr("invite.linkFailed")
    CollectEffects(model.effects) { effect ->
        when (effect) {
            is GameShareEffect.Open -> {
                navigator.dismiss()
                navigator.present(effect.sheet)
            }
            GameShareEffect.CodeCopied -> {
                haptics.success()
                toasts.success(codeCopied)
            }
            GameShareEffect.NothingOpened -> toasts.error(failed)
            GameShareEffect.Leave -> navigator.dismiss()
        }
    }
    GameShareScreen(state, model::onIntent)
}

@Composable
internal fun GameShareScreen(
    state: GameShareState,
    onIntent: (GameShareIntent) -> Unit,
    recipients: @Composable (Parcel) -> Unit = { RecipientStrip(it, onFailure = { onIntent(GameShareIntent.Failed) }) },
) {
    Column(Modifier.fillMaxWidth()) {
        SheetHeader(tr(if (state.shared == null) "invite.title.game" else "invite.title.room"))
        val plan = state.plan
        val game = (state.game as? LoadState.Loaded)?.content
        when {
            plan != null && game != null -> Content(state, game, plan, onIntent, recipients)
            state.game is LoadState.Failed ->
                InlineErrorState((state.game as LoadState.Failed).problem, { onIntent(GameShareIntent.Retry) })
            else -> SkeletonList(4) { SkeletonRow() }
        }
    }
}

@Composable
private fun Content(
    state: GameShareState,
    game: Game,
    plan: SharePlan,
    onIntent: (GameShareIntent) -> Unit,
    recipients: @Composable (Parcel) -> Unit,
) {
    val cover = rememberGraphicsLayer()
    val suggested = plan.messageKey?.let { tr(it) }.orEmpty()
    Box(Modifier.fillMaxWidth(), Alignment.TopCenter) {
        Column(
            Modifier
                .widthIn(max = OnvoSize.readable)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(top = OnvoSpacing.sm, bottom = OnvoSpacing.xl)
                .animateContentSize(),
            Arrangement.spacedBy(OnvoSpacing.xl),
        ) {
            Column(Modifier.padding(horizontal = OnvoSpacing.page), Arrangement.spacedBy(OnvoSpacing.md)) {
                Header(state, game, plan.kind, cover)
                if (plan.offersInvite) KindChoice(state.wantsInvite) { onIntent(GameShareIntent.ShareAs(it)) }
                plan.note?.let { Note(it, state.code != null) { onIntent(GameShareIntent.CopyCode) } }
            }
            if (state.isMember) {
                Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md)) {
                    recipients(Parcel(state.text(suggested), state.card))
                    GrowingTextField(
                        state.written ?: suggested,
                        { onIntent(GameShareIntent.Write(it)) },
                        tr("invite.message.edit"),
                        Modifier.fillMaxWidth().padding(horizontal = OnvoSpacing.page),
                        maxLines = 4,
                    )
                }
            }
            Targets(state, game, plan, cover, onIntent)
        }
    }
}

/** What is being shared, small enough to leave the room to people. */
@Composable
private fun Header(
    state: GameShareState,
    game: Game,
    kind: GameShareKind,
    cover: GraphicsLayer,
) {
    val picture = @Composable {
        CoverImage(
            game.cover,
            GameWords.title(game),
            Modifier.width(128.dp).clearAndSetSemantics {}.drawWithContent {
                cover.record { this@drawWithContent.drawContent() }
                drawLayer(cover)
            },
            radius = OnvoRadius.lg,
        )
    }
    val words = @Composable { modifier: Modifier ->
        Column(modifier, Arrangement.spacedBy(3.dp)) {
            val (text, icon) =
                when (kind) {
                    GameShareKind.Game -> "invite.as.game" to OnvoIcon.Games
                    GameShareKind.Invite -> "invite.as.play" to OnvoIcon.PersonPlus
                    GameShareKind.Room -> "invite.as.room" to OnvoIcon.People
                }
            ShareStatusLine(tr(text), icon, isOpen = kind != GameShareKind.Game)
            val room = state.roomName
            Text(room ?: GameWords.title(game), style = OnvoTheme.type.headline, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                if (room == null) GameWords.handle(game.creator) else GameWords.title(game),
                style = OnvoTheme.type.meta,
                color = OnvoTheme.colors.textSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            state.room?.let { SeatMeter(it.occupied, it.capacity, Modifier.padding(top = 2.dp)) }
        }
    }
    if (isLargeText()) {
        Column(Modifier.semantics(mergeDescendants = true) {}, Arrangement.spacedBy(OnvoSpacing.md)) {
            picture()
            words(Modifier.fillMaxWidth())
        }
    } else {
        Row(
            Modifier.semantics(mergeDescendants = true) {},
            Arrangement.spacedBy(OnvoSpacing.lg),
            Alignment.CenterVertically,
        ) {
            picture()
            words(Modifier.weight(1f))
        }
    }
}

@Composable
private fun KindChoice(
    isInvite: Boolean,
    onChange: (Boolean) -> Unit,
) = Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm)) {
    SegmentedPills(
        isInvite,
        persistentListOf(
            Choice(true, tr("invite.as.play"), OnvoIcon.PersonPlus),
            Choice(false, tr("invite.as.game"), OnvoIcon.Games),
        ),
        onChange,
        fullWidth = true,
        label = tr("invite.as"),
    )
    AnimatedVisibility(isInvite, enter = OnvoTheme.motion.unfold, exit = OnvoTheme.motion.fold) { Hint(tr("invite.as.play.help")) }
}

@Composable
private fun Note(
    note: SharePlan.Note,
    hasCode: Boolean,
    onCopyCode: () -> Unit,
) = when (note) {
    SharePlan.Note.Locked -> InfoNote(tr("invite.locked"), icon = OnvoIcon.Lock, tone = NoteTone.Warning)
    SharePlan.Note.Full -> InfoNote(tr("invite.full"), icon = OnvoIcon.People, tone = NoteTone.Warning)
    SharePlan.Note.Unlisted -> InfoNote(tr("invite.unlisted"), icon = OnvoIcon.Link)
    SharePlan.Note.LinkOnly -> InfoNote(tr("invite.linkOnly"), icon = OnvoIcon.Link)
    SharePlan.Note.Code ->
        InfoNote(
            tr("invite.code"),
            icon = OnvoIcon.Key,
            actionTitle = if (hasCode) tr("invite.code.copy") else null,
            onAction = onCopyCode,
        )
    SharePlan.Note.AccountOnly -> InfoNote(tr("invite.accountOnly"), icon = OnvoIcon.Person)
}

/** Everywhere else: a post, a story, the link, other apps. */
@Composable
private fun Targets(
    state: GameShareState,
    game: Game,
    plan: SharePlan,
    cover: GraphicsLayer,
    onIntent: (GameShareIntent) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val haptics = rememberHaptics()
    val copied = rememberCopied()
    val title = state.roomName ?: GameWords.title(game)
    val isLarge = isLargeText()
    val items =
        buildList {
            if (state.isMember && plan.takesCard) {
                add(Target(tr("invite.post"), OnvoIcon.Compose) { onIntent(GameShareIntent.Post) })
                add(Target(tr("invite.story"), OnvoIcon.StoryAdd) { onIntent(GameShareIntent.Story) })
            }
            add(
                Target(tr(if (copied.isOn) "share.copied" else "share.copyLink"), if (copied.isOn) OnvoIcon.Check else OnvoIcon.Link) {
                    onIntent(GameShareIntent.Copy)
                    haptics.success()
                    copied.start()
                },
            )
            add(
                Target(tr("share.more"), OnvoIcon.ShareExternal) {
                    scope.launch {
                        val picture = if (cover.size.width > 0) cover.toImageBitmap().png() else null
                        onIntent(GameShareIntent.More(title, picture))
                    }
                },
            )
        }
    Column(Modifier.padding(horizontal = OnvoSpacing.page), Arrangement.spacedBy(OnvoSpacing.lg)) {
        if (isLarge) {
            Column { items.forEach { TargetLine(it) } }
        } else {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(OnvoSpacing.xs)) { items.forEach { TargetColumn(it) } }
        }
        if (state.isMember && plan.room?.isListed == false && !plan.isLinkGame) {
            Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm)) {
                Hint(tr("invite.unlisted.publish"))
                if (plan.room?.isMine == true) {
                    OnvoButton(
                        tr("invite.unlisted.action"),
                        { onIntent(GameShareIntent.OpenRoom) },
                        icon = OnvoIcon.Globe,
                        kind = ButtonKind.Secondary,
                    )
                }
            }
        }
    }
}

private class Target(
    val title: String,
    val icon: OnvoIcon,
    val onClick: () -> Unit,
)

@Composable
private fun TargetDisc(icon: OnvoIcon) =
    Box(Modifier.size(56.dp).background(OnvoTheme.colors.fill, CircleShape), Alignment.Center) { Icon(icon, null, size = 23.dp) }

@Composable
private fun RowScope.TargetColumn(target: Target) = Column(
    Modifier.weight(1f).pressable(onClick = target.onClick).semantics { liveRegion = LiveRegionMode.Polite },
    Arrangement.spacedBy(OnvoSpacing.sm),
    Alignment.CenterHorizontally,
) {
    TargetDisc(target.icon)
    Label(
        target.title,
        style = OnvoTheme.type.caption,
        color = OnvoTheme.colors.textSecondary,
        maxLines = 2,
        textAlign = TextAlign.Center,
    )
}

@Composable
private fun TargetLine(target: Target) = Row(
    Modifier.fillMaxWidth().pressable(onClick = target.onClick).padding(vertical = 6.dp),
    Arrangement.spacedBy(OnvoSpacing.md),
    Alignment.CenterVertically,
) {
    TargetDisc(target.icon)
    Label(target.title, Modifier.weight(1f), maxLines = 2)
}
