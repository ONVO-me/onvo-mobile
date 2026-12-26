package me.onvo.shared.cards.invite

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import me.onvo.core.format.OnvoFormat
import me.onvo.design.components.FactPill
import me.onvo.design.components.Hint
import me.onvo.design.components.PillSurface
import me.onvo.design.components.SkeletonGameCard
import me.onvo.design.components.cardSurface
import me.onvo.design.components.isLargeText
import me.onvo.design.components.skeleton
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.pressable
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.media.CoverImage
import me.onvo.design.text.Label
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.games.GameCardState.Action
import me.onvo.domain.games.GameCardState.Label as CardLabel
import me.onvo.domain.games.GameCardState.Place
import me.onvo.domain.games.GameShareKind
import me.onvo.domain.games.SharePlan

/** The card in a feed, a chat or a composer: art, what it is, and its button. */
@Composable
internal fun ShareCardBody(
    facts: ShareCardFacts,
    /** In a chat bubble the button goes below the text. */
    isCompact: Boolean,
    onAction: (Action) -> Unit,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isPreview = facts.place == Place.Draft
    val opens = if (isPreview) Modifier else Modifier.pressable(scale = 1f, onClick = onOpen)
    Column(modifier.cardShape(isCompact)) {
        // The title below opens the same page, so TalkBack does not need the art as well.
        CoverImage(facts.art, facts.gameTitle, opens.clearAndSetSemantics {}, radius = 0.dp) {
            val average = facts.game?.ratingAverage
            if (facts.state.label == CardLabel.None && average != null) {
                val place = Modifier.align(Alignment.BottomStart).padding(OnvoSpacing.md)
                FactPill(OnvoFormat.average(average), place, OnvoIcon.Star, PillSurface.OnArt)
            }
        }
        Column(Modifier.padding(if (isCompact) OnvoSpacing.md else OnvoSpacing.lg)) {
            val button: @Composable (Boolean) -> Unit = { isWide ->
                ShareCardButton(facts.state.action, onAction, fullWidth = isWide, isPlainGame = facts.ref.kind == GameShareKind.Game)
            }
            if (facts.state.action == Action.None) {
                ShareCardWords(facts, opens)
            } else if (isCompact || isLargeText()) {
                Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md)) {
                    ShareCardWords(facts, opens.fillMaxWidth())
                    button(true)
                }
            } else {
                BesideOrBelow(texts = { ShareCardWords(facts, opens) }, button)
            }
            val showsWait = facts.waits && (facts.state.action as? Action.Interest)?.isOn == true
            AnimatedVisibility(
                showsWait,
                enter = OnvoTheme.motion.unfold,
                exit = OnvoTheme.motion.fold,
            ) {
                Hint(tr("invite.wait"), Modifier.padding(top = OnvoSpacing.sm), OnvoIcon.Bell)
            }
        }
    }
}

@Composable
private fun ShareCardWords(
    facts: ShareCardFacts,
    modifier: Modifier = Modifier,
) {
    Column(modifier.semantics(mergeDescendants = true) {}, Arrangement.spacedBy(3.dp)) {
        facts.status?.let { ShareStatusLine(it.text, it.icon, facts.isOpen) }
        Text(facts.title, style = OnvoTheme.type.headline, maxLines = 2, overflow = TextOverflow.Ellipsis)
        facts.detail?.let {
            Text(
                it,
                style = OnvoTheme.type.meta,
                color = OnvoTheme.colors.textSecondary,
                maxLines = if (isLargeText()) 2 else 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * The button stands beside the words while they keep [least] of the width. "Request to join" in a
 * narrow thread would leave nothing for the title, so it goes below them there.
 */
@Composable
private fun BesideOrBelow(
    texts: @Composable () -> Unit,
    button: @Composable (isWide: Boolean) -> Unit,
    least: Dp = 130.dp,
    gap: Dp = OnvoSpacing.md,
) {
    Layout(contents = listOf(texts, { button(false) }, { button(true) })) { (words, small, wide), constraints ->
        val space = gap.roundToPx()
        val width = constraints.maxWidth
        val rest = width - small.first().maxIntrinsicWidth(constraints.maxHeight) - space
        if (rest >= least.roundToPx()) {
            val beside = small.first().measure(Constraints(maxWidth = width))
            val text = words.first().measure(Constraints(maxWidth = (width - beside.width - space).coerceAtLeast(0)))
            val height = maxOf(beside.height, text.height)
            layout(width, height) {
                text.placeRelative(0, (height - text.height) / 2)
                beside.placeRelative(width - beside.width, (height - beside.height) / 2)
            }
        } else {
            val text = words.first().measure(Constraints(maxWidth = width))
            val below = wide.first().measure(Constraints.fixedWidth(width))
            layout(width, text.height + space + below.height) {
                text.placeRelative(0, 0)
                below.placeRelative(0, text.height + space)
            }
        }
    }
}

/** "Play invite", "Room invite · 5/8", "Invite ended". */
@Composable
fun ShareStatusLine(
    text: String,
    icon: OnvoIcon,
    /** Something can still happen, so the line shines. */
    isOpen: Boolean,
    modifier: Modifier = Modifier,
) {
    val color = if (isOpen) OnvoTheme.colors.accent else OnvoTheme.colors.textSecondary
    Row(modifier.animateContentSize(OnvoTheme.motion.control()), Arrangement.spacedBy(5.dp), Alignment.CenterVertically) {
        Icon(icon, null, isSolid = true, size = 15.dp, tint = color)
        Label(text, style = OnvoTheme.type.caption, color = color, maxLines = 2)
    }
}

/** A pasted link whose game is not known yet, or can not be read. */
@Composable
internal fun UnreadShareCard(
    facts: ShareCardFacts,
    isCompact: Boolean,
    onRetry: () -> Unit,
    onOpenAddress: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier.cardShape(isCompact).padding(if (isCompact) OnvoSpacing.md else OnvoSpacing.lg),
        Arrangement.spacedBy(OnvoSpacing.md),
    ) {
        if (facts.state.action == Action.Loading) {
            ShareCardSkeleton()
        } else {
            ShareStatusLine(tr("invite.card.missing"), OnvoIcon.Alert, isOpen = false)
            val room = facts.ref.room?.let { SharePlan.RoomFacts(it) }
            val address = SharePlan(facts.ref.id, isMultiplayer = facts.ref.kind == GameShareKind.Invite, room = room).address()
            Text(
                OnvoFormat.leftToRight(address),
                Modifier.pressable({ onOpenAddress(address) }).heightIn(min = 32.dp),
                style = OnvoTheme.type.meta,
                color = OnvoTheme.colors.accent,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            OnvoButton(tr("rooms.retry"), onRetry, icon = OnvoIcon.Refresh, kind = ButtonKind.Secondary)
        }
    }
}

@Composable
private fun ShareCardSkeleton() {
    SkeletonGameCard(Modifier.fillMaxWidth().skeleton())
}

@Composable
private fun Modifier.cardShape(isCompact: Boolean): Modifier {
    val shape = if (isCompact) OnvoShape.bubble else OnvoShape.card
    return widthIn(max = if (isCompact) 280.dp else 480.dp).fillMaxWidth().cardSurface(shape, isRaised = isCompact).clip(shape)
}
