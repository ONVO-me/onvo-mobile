package me.onvo.feature.studio.create

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import me.onvo.design.components.CharacterCount
import me.onvo.design.components.GrowingTextField
import me.onvo.design.components.Hint
import me.onvo.design.components.HintTone
import me.onvo.design.components.SkeletonLine
import me.onvo.design.components.cardSurface
import me.onvo.design.components.isLargeText
import me.onvo.design.components.skeleton
import me.onvo.design.controls.IconButton
import me.onvo.design.controls.IconButtonSurface
import me.onvo.design.controls.MenuEntry
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.OnvoMenu
import me.onvo.design.haptics.Haptic
import me.onvo.design.haptics.rememberHaptics
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.media.CoverImage
import me.onvo.design.media.artEdge
import me.onvo.design.text.autoDirection
import me.onvo.design.text.tr
import me.onvo.design.theme.LocalReduceMotion
import me.onvo.design.theme.OnvoMotion
import me.onvo.design.theme.OnvoRadius
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.build.GamePlan
import me.onvo.feature.studio.brandGlow
import me.onvo.feature.studio.plan.PlanIntent
import me.onvo.feature.studio.plan.PlanPicture
import me.onvo.feature.studio.plan.PlanState
import me.onvo.feature.studio.plan.ReferenceState

/** Where an idea is written down, with a game and a picture to go with it. */
@Composable
internal fun IdeaCard(
    state: PlanState,
    onIntent: (PlanIntent) -> Unit,
    onGame: () -> Unit,
    onPicture: () -> Unit,
    onStartOver: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val plan = state.plan
    val colors = OnvoTheme.colors
    val focus = remember { FocusRequester() }
    var isWriting by remember { mutableStateOf(false) }
    val edge by animateFloatAsState(if (isWriting) 1f else 0f, OnvoMotion.control(), label = "edge")
    Column(
        modifier
            .fillMaxWidth()
            .cardSurface()
            .clip(OnvoShape.card)
            .brandGlow(x = 1f, y = 1f)
            .border(1.5.dp, colors.accent.copy(alpha = colors.accent.alpha * edge), OnvoShape.card)
            // The whole card is the field.
            .pointerInput(Unit) { detectTapGestures { focus.requestFocus() } }
            .padding(OnvoSpacing.lg)
            .then(if (LocalReduceMotion.current) Modifier else Modifier.animateContentSize(OnvoMotion.layout())),
        verticalArrangement = Arrangement.spacedBy(OnvoSpacing.lg),
    ) {
        GrowingTextField(
            text = plan.idea,
            onTextChange = { onIntent(PlanIntent.Type(it)) },
            prompt = tr("studio.create.prompt"),
            modifier = Modifier.fillMaxWidth().onFocusChanged { isWriting = it.isFocused },
            minLines = 3,
            maxLines = 9,
            style = OnvoTheme.type.body,
            focusRequester = focus,
        )
        if (plan.reference != null || state.picture != null) Attachments(state, onIntent)
        if (state.hasPictureProblem) Hint(tr("studio.create.reference.imageError"), icon = OnvoIcon.Alert, tone = HintTone.Danger)
        if (plan.idea.length > GamePlan.IDEA_LIMIT - 120) {
            CharacterCount(plan.idea.length, GamePlan.IDEA_LIMIT, Modifier.align(Alignment.End))
        }
        val go = @Composable { isWide: Boolean ->
            OnvoButton(
                title = tr(if (plan.isStarted) "studio.create.resume" else "studio.create.continue"),
                onClick = { onIntent(PlanIntent.Open) },
                enabled = state.canPlan,
                fullWidth = isWide,
            )
        }
        if (isLargeText()) {
            Row { Tools(state, onIntent, onGame, onPicture, onStartOver) }
            go(true)
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Tools(state, onIntent, onGame, onPicture, onStartOver)
                Spacer(Modifier.weight(1f))
                go(false)
            }
        }
    }
}

@Composable
private fun Tools(
    state: PlanState,
    onIntent: (PlanIntent) -> Unit,
    onGame: () -> Unit,
    onPicture: () -> Unit,
    onStartOver: () -> Unit,
) {
    var isOpen by rememberSaveable { mutableStateOf(false) }
    var turns by remember { mutableIntStateOf(0) }
    val turn by animateFloatAsState(turns * 180f, if (LocalReduceMotion.current) OnvoMotion.fade() else OnvoMotion.pop(), label = "dice")
    val haptics = rememberHaptics()
    Row(horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm)) {
        Box {
            IconButton(OnvoIcon.Plus, tr("studio.create.reference"), { isOpen = true }, surface = IconButtonSurface.Fill)
            OnvoMenu(
                isOpen,
                { isOpen = false },
                listOf(
                    MenuEntry(
                        tr(
                            if (state.plan.reference ==
                                null
                            ) {
                                "studio.create.reference.game"
                            } else {
                                "studio.create.reference.change"
                            },
                        ),
                        OnvoIcon.Games,
                        onClick = onGame,
                    ),
                    MenuEntry(tr("studio.create.reference.image"), OnvoIcon.ImagePlus, onClick = onPicture),
                ),
            )
        }
        if (state.plan.isStarted) {
            IconButton(OnvoIcon.Undo, tr("studio.create.startOver"), onStartOver, surface = IconButtonSurface.Fill)
        } else {
            AnimatedVisibility(state.canRoll) {
                IconButton(
                    OnvoIcon.Dice,
                    tr("studio.create.idea"),
                    {
                        haptics.play(Haptic.Tap)
                        turns += 1
                        onIntent(PlanIntent.Roll)
                    },
                    Modifier.graphicsLayer { rotationZ = turn },
                    surface = IconButtonSurface.Fill,
                )
            }
        }
    }
}

@Composable
private fun Attachments(
    state: PlanState,
    onIntent: (PlanIntent) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm)) {
        state.plan.reference?.let { reference ->
            val isMissing = state.reference == ReferenceState.Missing
            val title = reference.title ?: reference.id
            Attachment(
                art = {
                    CoverImage(
                        reference.cover,
                        title,
                        Modifier.width(64.dp).alpha(if (isMissing) 0.4f else 1f),
                        radius = OnvoRadius.md,
                    )
                },
                removeLabel = tr("studio.create.reference.remove"),
                onRemove = { onIntent(PlanIntent.RemoveReference) },
            ) {
                Text(tr("games.remix"), style = OnvoTheme.type.caption, color = OnvoTheme.colors.accent)
                if (state.reference == ReferenceState.Loading) {
                    SkeletonLine(Modifier.skeleton().padding(vertical = 4.dp), width = 110.dp)
                } else {
                    Text(title, style = OnvoTheme.type.label.autoDirection(), maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                if (isMissing) Text(tr("studio.create.reference.missing"), style = OnvoTheme.type.caption, color = OnvoTheme.colors.danger)
            }
        }
        state.picture?.let { picture ->
            Attachment(
                art = { PlanImage(picture, null, Modifier.size(width = 64.dp, height = 40.dp).clip(OnvoShape.md).artEdge(OnvoShape.md)) },
                removeLabel = tr("studio.create.reference.imageRemove"),
                onRemove = { onIntent(PlanIntent.RemovePicture) },
            ) {
                // It goes along with the brief when that is shared, and nowhere else.
                Text(tr("agents.connect.briefImage"), style = OnvoTheme.type.meta, color = OnvoTheme.colors.textSecondary)
            }
        }
        if (state.plan.reference != null) {
            Text(tr("studio.create.remix.note"), style = OnvoTheme.type.meta, color = OnvoTheme.colors.textTertiary)
        }
    }
}

@Composable
private fun Attachment(
    art: @Composable () -> Unit,
    removeLabel: String,
    onRemove: () -> Unit,
    text: @Composable () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(OnvoShape.xl)
            .background(OnvoTheme.colors.fill)
            .padding(OnvoSpacing.sm),
        horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        art()
        Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}) { text() }
        IconButton(OnvoIcon.Close, removeLabel, onRemove, size = 36.dp)
    }
}

@Composable
internal fun PlanImage(
    picture: PlanPicture,
    label: String?,
    modifier: Modifier = Modifier,
) = AsyncImage(picture.bytes, label, modifier, contentScale = ContentScale.Crop)
