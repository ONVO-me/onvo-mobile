package me.onvo.feature.studio.handoff

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlin.time.Clock
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.delay
import me.onvo.core.format.OnvoFormat
import me.onvo.design.components.ActionRow
import me.onvo.design.components.ChipBar
import me.onvo.design.components.Choice
import me.onvo.design.components.ErrorState
import me.onvo.design.components.Hint
import me.onvo.design.components.HintTone
import me.onvo.design.components.SkeletonBox
import me.onvo.design.components.SkeletonText
import me.onvo.design.components.cardSurface
import me.onvo.design.components.skeleton
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.IconButton
import me.onvo.design.controls.IconButtonSurface
import me.onvo.design.controls.LocalSheetDismiss
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.SheetHeader
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.autoDirection
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoMotion
import me.onvo.design.theme.OnvoRadius
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.agents.AgentType
import me.onvo.feature.studio.SheetActions
import me.onvo.feature.studio.brandGlow
import me.onvo.feature.studio.readable

/**
 * Hands a brief to an AI agent. A connected agent gets the instructions. Everybody else gets one
 * message that also connects their agent, for this game only.
 */
@Composable
internal fun ColumnScope.HandoffSheet(
    state: HandoffState,
    hasPicture: Boolean,
    onIntent: (HandoffIntent) -> Unit,
    /** Plays the version that arrived. */
    onPlay: (Int) -> Unit,
    /** Shows the game after its first version arrived. Without it the sheet lies on the game already. */
    onOpen: (() -> Unit)?,
    clock: Clock = Clock.System,
) {
    val isConnected = state.stage == HandoffStage.Connected
    SheetHeader(tr(if (isConnected && !state.hasBrief) "agents.brief.title" else "agents.connect.title"))
    Column(
        Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        when (state.stage) {
            HandoffStage.Loading -> Loading(Modifier.readable())
            HandoffStage.Failed -> ErrorState(state.error, Modifier.padding(top = 60.dp), onRetry = { onIntent(HandoffIntent.Retry) })
            else ->
                Column(Modifier.readable().padding(bottom = OnvoSpacing.xl), Arrangement.spacedBy(OnvoSpacing.xl)) {
                    HandoffArt(isConnected, state.stage == HandoffStage.Waiting)
                    Lead(state, clock)
                    if (state.showsAgentPicker) {
                        ChipBar(
                            selection = state.agentType,
                            choices = AgentType.entries.map { Choice<AgentType?>(it, tr("agents.type." + it.wire)) }.toImmutableList(),
                            onSelect = { if (it != null) onIntent(HandoffIntent.ChooseAgent(it)) },
                            margin = 0.dp,
                            label = tr("agents.type.title"),
                        )
                    }
                    state.problem?.let { Hint(tr(it), icon = OnvoIcon.Alert, tone = HintTone.Danger) }
                    if (hasPicture && !state.hasBrief) {
                        Hint(tr(if (isConnected) "agents.brief.image" else "agents.connect.briefImage"), icon = OnvoIcon.Image)
                    }
                    Preview(state.instructions)
                    if (!isConnected) Notes(state, onIntent)
                }
        }
    }
    if (state.stage != HandoffStage.Loading && state.stage != HandoffStage.Failed) {
        SheetActions { Actions(state, onIntent, onPlay, onOpen) }
    }
}

@Composable
private fun Lead(
    state: HandoffState,
    clock: Clock,
) {
    val (title, text) =
        when (state.stage) {
            HandoffStage.Connected -> "agents.entry.connected" to if (state.hasBrief) "studio.agent.connected.note" else "agents.brief.text"
            HandoffStage.Waiting ->
                if (state.hasCopied) {
                    "agents.connect.sentTitle" to "agents.connect.sentText"
                } else {
                    "agents.entry.waiting" to "agents.connect.waitingText"
                }
            HandoffStage.Expired -> "agents.connect.expiredTitle" to "agents.connect.expiredText"
            else -> "agents.access.game" to if (state.hasOtherAgent) "agents.brief.needsBuilder" else "agents.connect.text"
        }
    Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm)) {
        Text(
            state.arrived?.let { tr("studio.agent.arrived.title", "version" to it) } ?: tr(title),
            Modifier.semantics {
                heading()
                liveRegion = LiveRegionMode.Polite
            },
            style = OnvoTheme.type.title,
            color = OnvoTheme.colors.text,
        )
        Text(
            tr(if (state.arrived == null) text else "studio.agent.arrived.note"),
            style = OnvoTheme.type.callout,
            color = OnvoTheme.colors.textSecondary,
        )
        if (state.stage == HandoffStage.Waiting && state.until != null) Countdown(state.until, clock)
    }
}

/** The page stays correct without a request every second. */
@Composable
private fun Countdown(
    until: Instant,
    clock: Clock,
) {
    var left by remember(until) { mutableStateOf(until - clock.now()) }
    LaunchedEffect(until) {
        while (left.isPositive()) {
            delay(250.milliseconds)
            left = until - clock.now()
        }
    }
    val seconds = ((left.inWholeMilliseconds + 999) / 1000).coerceAtLeast(0)
    val time = OnvoFormat.leftToRight("${seconds / 60}:" + (seconds % 60).toString().padStart(2, '0'))
    Hint(tr("agents.connect.expiresIn", "time" to time), icon = OnvoIcon.Clock)
}

@Composable
private fun Preview(instructions: String) {
    var isOpen by rememberSaveable { mutableStateOf(false) }
    val turn by animateFloatAsState(if (isOpen) 180f else 0f, OnvoMotion.control(), label = "chevron")
    Column(Modifier.fillMaxWidth().cardSurface(isRaised = true).clip(OnvoShape.card)) {
        ActionRow(
            tr("agents.brief.preview"),
            { isOpen = !isOpen },
            icon = OnvoIcon.Text,
            trailing = { Icon(OnvoIcon.ChevronDown, null, Modifier.rotate(turn), size = 18.dp, tint = OnvoTheme.colors.textTertiary) },
        )
        AnimatedVisibility(isOpen) {
            SelectionContainer {
                Text(
                    instructions,
                    Modifier.fillMaxWidth().padding(horizontal = OnvoSpacing.lg).padding(bottom = OnvoSpacing.lg),
                    style = OnvoTheme.type.meta.autoDirection(),
                    color = OnvoTheme.colors.textSecondary,
                )
            }
        }
    }
}

@Composable
private fun Notes(
    state: HandoffState,
    onIntent: (HandoffIntent) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md)) {
        Hint(tr("agents.access.gameText"), icon = OnvoIcon.Hammer)
        Hint(tr("studio.android.agent.computer"), icon = OnvoIcon.Computer)
        Hint(tr("agents.connect.private"), icon = OnvoIcon.Lock)
        if (state.stage == HandoffStage.Waiting) {
            OnvoButton(
                tr("agents.connect.cancelLink"),
                { onIntent(HandoffIntent.CancelLink) },
                kind = ButtonKind.Destructive,
                size = ButtonSize.Small,
                enabled = !state.isWorking,
            )
        }
    }
}

@Composable
private fun Loading(modifier: Modifier) {
    Column(modifier.skeleton().clearAndSetSemantics {}, Arrangement.spacedBy(OnvoSpacing.xl)) {
        SkeletonBox(Modifier.fillMaxWidth().height(140.dp), OnvoRadius.card)
        SkeletonText(lines = 3)
        SkeletonBox(Modifier.fillMaxWidth().height(56.dp), OnvoRadius.card)
    }
}

@Composable
private fun RowScope.Actions(
    state: HandoffState,
    onIntent: (HandoffIntent) -> Unit,
    onPlay: (Int) -> Unit,
    onOpen: (() -> Unit)?,
) {
    val dismiss = LocalSheetDismiss.current
    val isConnected = state.stage == HandoffStage.Connected
    val arrived = state.arrived
    if (arrived != null) {
        OnvoButton(
            tr("studio.android.preview", "version" to arrived),
            { onPlay(arrived) },
            Modifier.weight(1f),
            icon = OnvoIcon.Play,
            size = ButtonSize.Large,
            fullWidth = true,
        )
        IconButton(
            OnvoIcon.ArrowUpRight,
            tr("studio.agent.arrived.open"),
            { onOpen?.invoke() ?: dismiss?.invoke() },
            surface = IconButtonSurface.Fill,
            size = 52.dp,
        )
        return
    }
    if (state.hasBrief) {
        OnvoButton(tr("common.done"), { dismiss?.invoke() }, Modifier.weight(1f), size = ButtonSize.Large, fullWidth = true)
        return
    }
    val hasCopied = state.hasCopied && state.stage != HandoffStage.Expired
    OnvoButton(
        tr(
            if (hasCopied) {
                "agents.brief.copied"
            } else if (isConnected) {
                "agents.brief.copy"
            } else {
                "agents.connect.copy"
            },
        ),
        { onIntent(HandoffIntent.Copy) },
        Modifier.weight(1f),
        icon = if (hasCopied) OnvoIcon.Check else OnvoIcon.Copy,
        size = ButtonSize.Large,
        fullWidth = true,
        isLoading = state.isWorking,
    )
    IconButton(
        OnvoIcon.Share,
        tr(if (isConnected) "studio.brief.share" else "agents.connect.share"),
        { onIntent(HandoffIntent.Share) },
        surface = IconButtonSurface.Fill,
        enabled = !state.isWorking,
        size = 52.dp,
    )
}

/** The phone and the agent, with a line between them that lights up once they are connected. */
@Composable
private fun HandoffArt(
    isConnected: Boolean,
    isWaiting: Boolean,
) {
    val light by animateFloatAsState(if (isConnected) 1f else 0.5f, OnvoMotion.layout(), label = "light")
    Row(
        Modifier
            .fillMaxWidth()
            .clip(OnvoShape.card)
            .background(OnvoTheme.colors.card)
            .brandGlow(0.5f, 0.5f, radius = 190.dp, strength = light)
            .padding(vertical = OnvoSpacing.xl)
            .clearAndSetSemantics {},
        horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.lg, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Mark(OnvoIcon.Games, isLit = true)
        val dot by animateColorAsState(
            when {
                isConnected -> OnvoTheme.colors.accent
                isWaiting -> OnvoTheme.colors.textTertiary
                else -> OnvoTheme.colors.textTertiary.copy(alpha = 0.25f)
            },
            label = "dot",
        )
        Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) { repeat(5) { Box(Modifier.size(5.dp).background(dot, CircleShape)) } }
        Mark(OnvoIcon.Bot, isLit = isConnected)
    }
}

@Composable
private fun Mark(
    icon: OnvoIcon,
    isLit: Boolean,
) {
    val fill by animateColorAsState(
        if (isLit) OnvoTheme.colors.action else OnvoTheme.colors.fillPressed,
        OnvoMotion.layout(),
        label = "mark",
    )
    Box(Modifier.size(68.dp).background(fill, OnvoShape.xxl), contentAlignment = Alignment.Center) {
        Icon(icon, null, size = 30.dp, tint = if (isLit) OnvoTheme.colors.onAction else OnvoTheme.colors.text)
    }
}
