package me.onvo.feature.projects.project

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import me.onvo.design.components.FlowLayout
import me.onvo.design.components.Hint
import me.onvo.design.components.HintTone
import me.onvo.design.components.cardSurface
import me.onvo.design.components.isLargeText
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.Spinner
import me.onvo.design.controls.pressable
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.media.CoverBackdrop
import me.onvo.design.media.CoverImage
import me.onvo.design.media.CoverPlaceholder
import me.onvo.design.media.ImageAbsence
import me.onvo.design.media.RemoteImage
import me.onvo.design.text.tabular
import me.onvo.design.text.tr
import me.onvo.design.theme.LocalReduceMotion
import me.onvo.design.theme.OnvoRadius
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.build.Project
import me.onvo.feature.projects.StudioText
import me.onvo.feature.projects.list.ProjectStatusMark
import me.onvo.navigation.coverDestination

/** The cover behind the bar. It lets go of the page a little slower than the words. */
@Composable
internal fun ProjectArt(
    cover: String?,
    title: String,
    height: Dp,
    topInset: Dp,
    scrolled: () -> Float,
    onOpen: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val canvas = OnvoTheme.colors.canvas
    val isStill = LocalReduceMotion.current
    Box(
        modifier
            .fillMaxWidth()
            .height(height)
            .clipToBounds()
            .pressable({ onOpen?.invoke() }, tr("studio.section.artwork"), enabled = onOpen != null, scale = 1f, shape = RectangleShape),
    ) {
        Box(Modifier.fillMaxSize().graphicsLayer { translationY = if (isStill) 0f else scrolled() * 0.4f }) {
            CoverBackdrop(cover, title, Modifier.fillMaxSize())
            RemoteImage(
                cover,
                null,
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(height - topInset)
                    .coverDestination()
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    .drawWithCache {
                        val mask = Brush.verticalGradient(0f to Color.Transparent, 0.16f to Color.Black)
                        onDrawWithContent {
                            drawContent()
                            drawRect(mask, blendMode = BlendMode.DstIn)
                        }
                    },
                isCritical = true,
            ) { CoverPlaceholder(title, Modifier.fillMaxSize(), showsInitial = it == ImageAbsence.Missing) }
        }
        // The bar has no surface at rest, so its buttons need the color of the page behind them.
        Spacer(
            Modifier.fillMaxWidth().height(topInset + 20.dp).drawWithCache {
                val topScrim = Brush.verticalGradient(listOf(canvas.copy(alpha = 0.78f), canvas.copy(alpha = 0f)))
                onDrawBehind { drawRect(topScrim) }
            },
        )
        Spacer(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(72.dp).drawWithCache {
                val bottomScrim = Brush.verticalGradient(listOf(canvas.copy(alpha = 0f), canvas))
                onDrawBehind { drawRect(bottomScrim) }
            },
        )
    }
}

/** Compact horizontal studio header: cover beside status/title/facts, plus primary actions. */
@Composable
internal fun ProjectTitle(
    state: ProjectState,
    project: Project,
    onIntent: (ProjectIntent) -> Unit,
    isNarrow: Boolean,
    modifier: Modifier = Modifier,
    onCover: (() -> Unit)? = null,
    coverModifier: Modifier = Modifier,
) {
    val colors = OnvoTheme.colors
    val type = OnvoTheme.type
    val step = state.model.nextStep ?: return
    val coverWidth = if (isLargeText()) 96.dp else 128.dp
    Column(modifier.fillMaxWidth(), Arrangement.spacedBy(OnvoSpacing.lg)) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
            verticalAlignment = Alignment.Top,
        ) {
            CoverImage(
                url = project.listing.cover,
                title = StudioText.title(project),
                modifier =
                    coverModifier
                        .width(coverWidth)
                        .pressable({ onCover?.invoke() }, tr("studio.section.artwork"), enabled = onCover != null),
                radius = OnvoRadius.lg,
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                ProjectStatusMark(project.status, isOnArt = false)
                Text(StudioText.title(project), Modifier.semantics { heading() }, style = type.title2, color = colors.text, maxLines = 3)
                val isPrivate = project.latest > 0 && project.playId(project.latest) == null
                Text(
                    StudioText.joined(
                        StudioText.players(project.listing),
                        if (isPrivate) tr("studio.status.private", "version" to project.latest) else null,
                    ),
                    style = type.meta,
                    color = colors.textSecondary,
                )
            }
        }
        if (step == Project.NextStep.AddBuild) Text(tr("studio.next.addBuild.body"), style = type.callout, color = colors.text)
        val isAlwaysPossible = step == Project.NextStep.Share || step == Project.NextStep.UpdateStore
        val next = @Composable { place: Modifier ->
            OnvoButton(
                tr(stepTitle(step, state.model)),
                { onIntent(ProjectIntent.TakeStep) },
                place,
                stepIcon(step),
                size = ButtonSize.Large,
                fullWidth = true,
                enabled = isAlwaysPossible || state.canWrite,
            )
        }
        val preview = @Composable { place: Modifier, isFull: Boolean ->
            OnvoButton(
                tr("studio.project.preview"),
                { onIntent(ProjectIntent.Preview) },
                place,
                OnvoIcon.Play,
                ButtonKind.Secondary,
                ButtonSize.Large,
                fullWidth = isFull,
            )
        }
        when {
            project.latest == 0 -> next(Modifier)
            isNarrow || isLargeText() ->
                Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm)) {
                    next(Modifier)
                    preview(Modifier, true)
                }
            else ->
                Row(horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm)) {
                    next(Modifier.weight(1f))
                    preview(Modifier, false)
                }
        }
        WorkLine(state.model.work)
    }
}

/** What is running, with its progress. */
@Composable
internal fun WorkLine(
    work: Work?,
    modifier: Modifier = Modifier,
) {
    val motion = OnvoTheme.motion
    AnimatedVisibility(work != null, modifier, motion.unfold, motion.fold) {
        // Keeps its words while it goes away.
        val shown = remember { mutableStateOf(work) }
        if (work != null) shown.value = work
        Row(
            Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
            Arrangement.spacedBy(OnvoSpacing.sm),
            Alignment.CenterVertically,
        ) {
            Spinner(size = 16.dp, color = OnvoTheme.colors.textSecondary)
            Text(
                shown.value?.let { StudioText.work(it) }.orEmpty(),
                style = OnvoTheme.type.meta.tabular(),
                color = OnvoTheme.colors.textSecondary,
            )
        }
    }
}

/** Edits of an earlier visit, or of a save that did not work. */
@Composable
internal fun KeptEdits(
    state: ProjectState,
    onIntent: (ProjectIntent) -> Unit,
) {
    Column(Modifier.fillMaxWidth().cardSurface(OnvoShape.xxl).padding(OnvoSpacing.lg), Arrangement.spacedBy(OnvoSpacing.md)) {
        Hint(
            tr(if (state.model.isRestored) "studio.edit.restored" else "studio.card.unsaved"),
            icon = OnvoIcon.Pencil,
            tone = HintTone.Warning,
        )
        FlowLayout {
            OnvoButton(
                tr("studio.edit.save"),
                { onIntent(ProjectIntent.Save) },
                kind = ButtonKind.Inverse,
                size = ButtonSize.Small,
                isLoading = state.model.work == Work.Saving,
                enabled = state.canWrite,
            )
            OnvoButton(
                tr("studio.edit.discard.confirm"),
                { onIntent(ProjectIntent.AskToDiscard) },
                kind = ButtonKind.Plain,
                size = ButtonSize.Small,
                enabled = state.model.work == null,
            )
        }
    }
}

/** The same words on the page and in the question before it happens. */
internal fun linkTitle(model: ProjectModelState): String = when {
    model.project?.link == null -> if (model.hasEdits) "studio.link.createSave" else "studio.link.create"
    else -> if (model.hasEdits) "studio.link.updateSave" else "studio.link.update"
}

private fun stepTitle(
    step: Project.NextStep,
    model: ProjectModelState,
): String = when (step) {
    Project.NextStep.AddBuild -> "studio.upload.intro"
    Project.NextStep.CreateLink, Project.NextStep.UpdateLink -> linkTitle(model)
    Project.NextStep.UpdateStore -> "studio.next.updateStore"
    Project.NextStep.Share -> "studio.next.share"
}

private fun stepIcon(step: Project.NextStep): OnvoIcon = when (step) {
    Project.NextStep.AddBuild -> OnvoIcon.Upload
    Project.NextStep.CreateLink, Project.NextStep.UpdateLink -> OnvoIcon.Link
    Project.NextStep.UpdateStore -> OnvoIcon.Store
    Project.NextStep.Share -> OnvoIcon.Share
}
