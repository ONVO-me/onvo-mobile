package me.onvo.feature.projects.project

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import me.onvo.design.components.Card
import me.onvo.design.components.FlowLayout
import me.onvo.design.components.Hairline
import me.onvo.design.components.Hint
import me.onvo.design.components.HintTone
import me.onvo.design.components.SectionHeader
import me.onvo.design.components.isLargeText
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.pressable
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.Label
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSize
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.build.GameReview
import me.onvo.domain.build.Project
import me.onvo.domain.build.Project.StoreStage
import me.onvo.domain.games.GamePlayerOptions
import me.onvo.feature.projects.StudioText
import me.onvo.feature.projects.release.Release

/** The way into the Store in three steps, what is still missing, and what the review said. */
@Composable
internal fun StoreSection(
    state: ProjectState,
    project: Project,
    onIntent: (ProjectIntent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val stage = state.model.storeStage ?: return
    val colors = OnvoTheme.colors
    Column(modifier.fillMaxWidth(), Arrangement.spacedBy(OnvoSpacing.md)) {
        SectionHeader(tr("studio.section.store"))
        Card(spacing = OnvoSpacing.lg) {
            StoreSteps(stage)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(tr(title(stage)), style = OnvoTheme.type.headline, color = colors.text)
                if (stage !=
                    StoreStage.ChangesRequested
                ) {
                    Text(tr(note(stage)), style = OnvoTheme.type.callout, color = colors.textSecondary)
                }
            }
            val review = project.review
            if (stage == StoreStage.ChangesRequested && review != null) {
                ReviewIssues(review) { onIntent(ProjectIntent.Repair(it)) }
            } else if (stage != StoreStage.Published && stage != StoreStage.Approved) {
                Checklist(project, onIntent)
            }
            if (state.model.hasEdits && stage != StoreStage.NeedsBuild && stage != StoreStage.Published) {
                Hint(tr("studio.build.saveFirst"), icon = OnvoIcon.Info, tone = HintTone.Warning)
            }
            state.storeFailure?.let { Hint(tr(it.textKey), icon = OnvoIcon.Alert, tone = HintTone.Danger) }
            StoreButtons(state, project, stage, onIntent)
            ReleaseDetails(state, project)
            if (project.live != null) {
                Hairline()
                OnvoButton(
                    tr("studio.store.remove"),
                    { onIntent(ProjectIntent.OpenRelease(Release.Unpublish)) },
                    kind = ButtonKind.Destructive,
                    size = ButtonSize.Small,
                    enabled = state.canWrite,
                )
            }
        }
    }
}

private fun title(stage: StoreStage): String = when (stage) {
    StoreStage.Published -> "studio.store.published"
    StoreStage.Approved -> "studio.store.approved"
    StoreStage.ChangesRequested -> "studio.store.changes"
    StoreStage.NeedsBuild, StoreStage.NeedsReview, StoreStage.NeedsUpdate -> "studio.store.required"
}

private fun note(stage: StoreStage): String = when (stage) {
    StoreStage.Published -> "studio.store.note.published"
    StoreStage.Approved -> "studio.store.note.approved"
    StoreStage.NeedsUpdate -> "studio.store.note.update"
    StoreStage.NeedsBuild, StoreStage.NeedsReview, StoreStage.ChangesRequested -> "studio.store.note.first"
}

@Composable
private fun StoreButtons(
    state: ProjectState,
    project: Project,
    stage: StoreStage,
    onIntent: (ProjectIntent) -> Unit,
) {
    if (stage == StoreStage.Published && project.live == null) return
    FlowLayout {
        when (stage) {
            StoreStage.Published -> Unit
            // The large button at the top adds the first files.
            StoreStage.NeedsBuild -> Unit
            StoreStage.Approved ->
                OnvoButton(
                    tr("studio.store.publish", "version" to project.latest),
                    { onIntent(ProjectIntent.OpenRelease(Release.Publish(project.latest))) },
                    icon = OnvoIcon.Store,
                    kind = ButtonKind.Inverse,
                    enabled = state.canWrite && !state.model.hasEdits,
                )
            StoreStage.ChangesRequested, StoreStage.NeedsReview, StoreStage.NeedsUpdate ->
                OnvoButton(
                    tr(if (stage == StoreStage.ChangesRequested) "studio.store.resubmit" else "studio.store.submit"),
                    { onIntent(ProjectIntent.Review()) },
                    kind = ButtonKind.Inverse,
                    isLoading = state.model.work == Work.Review,
                    enabled = state.canWrite && !state.model.hasEdits,
                )
        }
        if (project.live != null) {
            OnvoButton(
                tr("studio.store.view"),
                { onIntent(ProjectIntent.OpenStore()) },
                icon = OnvoIcon.ArrowUpRight,
                kind = ButtonKind.Secondary,
            )
        }
    }
}

/** Deployment, review, publish. The bars fill with what is done. */
@Composable
private fun StoreSteps(stage: StoreStage) {
    val done =
        when (stage) {
            StoreStage.NeedsBuild -> 0
            StoreStage.NeedsReview, StoreStage.NeedsUpdate, StoreStage.ChangesRequested -> 1
            StoreStage.Approved -> 2
            StoreStage.Published -> 3
        }
    val isRefused = stage == StoreStage.ChangesRequested
    val steps = listOf("studio.store.step.build", "studio.store.step.review", "studio.store.step.publish")
    if (isLargeText()) {
        Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm)) {
            steps.forEachIndexed { index, step -> StoreStep(tr(step), index, done, isRefused, Modifier.fillMaxWidth()) }
        }
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm)) {
            steps.forEachIndexed { index, step -> StoreStep(tr(step), index, done, isRefused, Modifier.weight(1f)) }
        }
    }
}

@Composable
private fun StoreStep(
    title: String,
    index: Int,
    done: Int,
    isRefused: Boolean,
    modifier: Modifier,
) {
    val colors = OnvoTheme.colors
    val isDone = index < done
    val isBad = isRefused && index == 1
    val fill by animateFloatAsState(if (isDone || isBad) 1f else 0f, OnvoTheme.motion.layout())
    val ink =
        if (isBad) {
            colors.danger
        } else if (isDone || index == done) {
            colors.text
        } else {
            colors.textTertiary
        }
    val spoken = tr("projects.step.done")
    Column(modifier.semantics(mergeDescendants = true) { if (isDone) stateDescription = spoken }, Arrangement.spacedBy(6.dp)) {
        Box(Modifier.fillMaxWidth().height(4.dp).background(colors.fill, OnvoShape.pill)) {
            Box(Modifier.fillMaxWidth(fill).height(4.dp).background(if (isBad) colors.danger else colors.ring, OnvoShape.pill))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            if (isDone) {
                Icon(OnvoIcon.Check, null, size = 14.dp, tint = ink)
            } else if (isBad) {
                Icon(OnvoIcon.Alert, null, size = 14.dp, tint = ink)
            }
            val weight = if (isDone || index == done) FontWeight.SemiBold else FontWeight.Medium
            Label(title, style = OnvoTheme.type.caption.copy(fontWeight = weight), color = ink)
        }
    }
}

/** What the review looks for. A tap on something that is missing goes where it is added. */
@Composable
private fun Checklist(
    project: Project,
    onIntent: (ProjectIntent) -> Unit,
) {
    val hasText = project.listing.description.isNotBlank()
    val pictures = project.listing.images.size
    Column {
        Check(
            project.latest > 0,
            if (project.latest > 0) tr("studio.build.version", "version" to project.latest) else tr("studio.store.addBuild"),
        ) { onIntent(ProjectIntent.AddFiles) }
        Check(hasText, tr(if (hasText) "projects.check.description" else "studio.store.details.addDescription")) {
            onIntent(ProjectIntent.Open(ProjectSheet.Editor(EditorKind.Details)))
        }
        Check(pictures > 0, artworkFact(pictures)) { onIntent(ProjectIntent.Open(ProjectSheet.Editor(EditorKind.Artwork))) }
    }
}

@Composable
private fun Check(
    isDone: Boolean,
    text: String,
    onAdd: () -> Unit,
) {
    val colors = OnvoTheme.colors
    val row = if (isDone) Modifier else Modifier.pressable(onAdd, shape = OnvoShape.md, scale = 0.99f)
    Row(
        row.fillMaxWidth().semantics(mergeDescendants = true) {}.heightIn(min = if (isDone) 36.dp else OnvoSize.touch),
        Arrangement.spacedBy(OnvoSpacing.md),
        Alignment.CenterVertically,
    ) {
        Icon(
            if (isDone) OnvoIcon.CheckCircle else OnvoIcon.PlusCircle,
            null,
            isSolid = isDone,
            size = 21.dp,
            tint = if (isDone) colors.accent else colors.warning,
        )
        Text(text, Modifier.weight(1f), style = OnvoTheme.type.callout, color = colors.text)
        if (!isDone) Icon(OnvoIcon.ChevronRight, null, size = 18.dp, tint = colors.textTertiary)
    }
}

/** What the review asks for. Each line opens the place where it is repaired. */
@Composable
internal fun ReviewIssues(
    review: GameReview,
    onRepair: (GameReview.Issue) -> Unit,
) {
    val colors = OnvoTheme.colors
    Column {
        if (review.issues.isEmpty()) Text(tr("studio.issue.unknown"), style = OnvoTheme.type.callout, color = colors.textSecondary)
        for (issue in review.issues) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .pressable({ onRepair(issue) }, shape = OnvoShape.md, scale = 0.99f)
                    .semantics(mergeDescendants = true) {}
                    .heightIn(min = OnvoSize.touch)
                    .padding(vertical = 10.dp),
                Arrangement.spacedBy(OnvoSpacing.md),
                Alignment.CenterVertically,
            ) {
                Icon(OnvoIcon.Alert, null, size = 20.dp, tint = colors.danger)
                Text(StudioText.issue(issue), Modifier.weight(1f), style = OnvoTheme.type.callout, color = colors.text)
                Icon(OnvoIcon.ChevronRight, null, size = 18.dp, tint = colors.textTertiary)
            }
        }
    }
}

// Details

@Composable
private fun artworkFact(pictures: Int): String = when (pictures) {
    0 -> tr("studio.store.details.addCover")
    1 -> tr("studio.store.details.coverOnly")
    else -> tr("studio.store.details.coverPlus", "count" to pictures - 1)
}

@Composable
private fun ReleaseDetails(
    state: ProjectState,
    project: Project,
) {
    var isOpen by rememberSaveable { mutableStateOf(false) }
    val listing = project.listing
    Column {
        Disclosure(tr("studio.store.details"), isOpen) { isOpen = !isOpen }
        AnimatedVisibility(isOpen, enter = OnvoTheme.motion.unfold, exit = OnvoTheme.motion.fold) {
            Column(Modifier.padding(top = OnvoSpacing.sm), Arrangement.spacedBy(OnvoSpacing.md)) {
                Fact(tr("studio.store.details.listing"), StudioText.title(project))
                Fact(tr("studio.store.details.artwork"), artworkFact(listing.images.size))
                Fact(tr("studio.store.details.languages"), StudioText.languages(listing.languages))
                Fact(tr("studio.store.details.players"), StudioText.players(listing))
                Fact(tr("studio.store.details.access"), StudioText.access(listing.guests))
                if (listing.isMultiplayer) {
                    val isFromHost = listing.player.roomStart == GamePlayerOptions.RoomStart.Solo
                    Fact(tr("projects.progress"), tr(if (isFromHost) "projects.progress.host" else "projects.progress.fresh"))
                }
                if (!state.model.isCurrent && project.latest > 0) {
                    Hint(tr("studio.store.details.new"), icon = OnvoIcon.Info)
                }
            }
        }
    }
}

/** A line that opens what is below it. */
@Composable
internal fun Disclosure(
    title: String,
    isOpen: Boolean,
    isHeadline: Boolean = false,
    onToggle: () -> Unit,
) {
    val colors = OnvoTheme.colors
    val turn by animateFloatAsState(if (isOpen) 180f else 0f, OnvoTheme.motion.control())
    val state = tr(if (isOpen) "projects.expanded" else "projects.collapsed")
    Row(
        Modifier
            .fillMaxWidth()
            .pressable(onToggle, shape = OnvoShape.md, scale = 0.99f)
            .semantics(mergeDescendants = true) { stateDescription = state }
            .heightIn(min = OnvoSize.touch),
        Arrangement.spacedBy(OnvoSpacing.md),
        Alignment.CenterVertically,
    ) {
        Text(title, Modifier.weight(1f), style = if (isHeadline) OnvoTheme.type.headline else OnvoTheme.type.label, color = colors.text)
        Icon(OnvoIcon.ChevronDown, null, Modifier.graphicsLayer { rotationZ = turn }, size = 18.dp, tint = colors.textTertiary)
    }
}

/** A name and its value on one line, or below each other when the text is large. */
@Composable
private fun Fact(
    name: String,
    value: String,
) {
    val colors = OnvoTheme.colors
    val style = OnvoTheme.type.meta
    if (isLargeText()) {
        Column(Modifier.semantics(mergeDescendants = true) {}) {
            Text(name, style = style, color = colors.textSecondary)
            Text(value, style = style, color = colors.text)
        }
    } else {
        Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, Arrangement.spacedBy(OnvoSpacing.lg)) {
            Text(name, style = style, color = colors.textSecondary)
            Text(value, Modifier.weight(1f), style = style, color = colors.text, textAlign = TextAlign.End)
        }
    }
}
