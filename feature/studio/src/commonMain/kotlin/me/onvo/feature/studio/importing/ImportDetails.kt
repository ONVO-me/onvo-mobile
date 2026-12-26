package me.onvo.feature.studio.importing

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import me.onvo.core.format.OnvoFormat
import me.onvo.design.components.ActionRow
import me.onvo.design.components.GroupedSection
import me.onvo.design.components.Hint
import me.onvo.design.components.HintTone
import me.onvo.design.components.OnvoTextField
import me.onvo.design.components.RowAccessory
import me.onvo.design.components.SkeletonBox
import me.onvo.design.components.SkeletonLine
import me.onvo.design.components.StepperRow
import me.onvo.design.components.cardSurface
import me.onvo.design.components.pressableRow
import me.onvo.design.components.skeleton
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.pressable
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.media.CoverImage
import me.onvo.design.media.artEdge
import me.onvo.design.text.autoDirection
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoRadius
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.build.GamePlan
import me.onvo.domain.build.Project
import me.onvo.domain.games.GameLimits
import me.onvo.feature.studio.create.PlanImage
import me.onvo.feature.studio.importing.ImportState.Target
import me.onvo.feature.studio.plan.CategoryChoice

/** Where the checked files go, and how a new game begins. */
@Composable
internal fun ImportDetails(
    state: ImportState,
    onIntent: (ImportIntent) -> Unit,
    onChooseProject: () -> Unit,
    onChooseCover: () -> Unit,
) {
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(OnvoSpacing.xl)) {
        when {
            state.canChoose -> TargetChoice(state.target, onChooseProject) { onIntent(ImportIntent.ChooseProject(null)) }
            state.target != Target.New -> FixedTarget(state.target) { onIntent(ImportIntent.RetryProject) }
        }
        if (state.target == Target.New) Listing(state.details, onIntent, onChooseCover)
        PrivateNote()
    }
}

@Composable
private fun TargetChoice(
    target: Target,
    onChooseProject: () -> Unit,
    onNew: () -> Unit,
) {
    GroupedSection(title = tr("studio.upload.target"), isRaised = true) {
        ActionRow(
            tr("studio.upload.target.new"),
            onNew,
            icon = OnvoIcon.PlusCircle,
            accessory = if (target == Target.New) RowAccessory.Check else RowAccessory.None,
        )
        if (target is Target.Existing) {
            ProjectLine(
                target.project,
                Modifier.pressableRow(onClick = onChooseProject).padding(horizontal = OnvoSpacing.lg, vertical = 10.dp),
                isChosen = true,
            )
        } else {
            ActionRow(tr("studio.list.title"), onChooseProject, icon = OnvoIcon.Hammer, accessory = RowAccessory.Chevron)
        }
    }
}

@Composable
private fun FixedTarget(
    target: Target,
    onRetry: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm)) {
        Text(tr("studio.upload.target"), style = OnvoTheme.type.headline, color = OnvoTheme.colors.text)
        Box(Modifier.fillMaxWidth().cardSurface(OnvoShape.xxl, isRaised = true).padding(OnvoSpacing.md)) {
            when (target) {
                Target.New -> Unit
                is Target.Existing -> ProjectLine(target.project)
                is Target.Unknown ->
                    if (target.hasFailed) {
                        Row(horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md), verticalAlignment = Alignment.CenterVertically) {
                            Hint(tr("studio.android.upload.project.error"), Modifier.weight(1f), OnvoIcon.Alert, HintTone.Danger)
                            OnvoButton(tr("common.retry"), onRetry, kind = ButtonKind.Secondary, size = ButtonSize.Small)
                        }
                    } else {
                        ProjectLineSkeleton()
                    }
            }
        }
    }
}

@Composable
private fun Listing(
    details: ImportState.Details,
    onIntent: (ImportIntent) -> Unit,
    onChooseCover: () -> Unit,
) {
    OnvoTextField(
        tr("studio.brief.name"),
        details.title,
        { onIntent(ImportIntent.Rename(it)) },
        prompt = tr("studio.new.untitled"),
        limit = GameLimits.title,
    )
    Cover(details, onChooseCover) { onIntent(ImportIntent.SetCover(null)) }
    CategoryChoice(details.category) { onIntent(ImportIntent.SetCategory(it)) }
    GroupedSection(isRaised = true) {
        StepperRow(
            tr("studio.players.capacity"),
            details.players,
            { onIntent(ImportIntent.SetPlayers(it)) },
            GamePlan.players,
            detail = tr(if (details.players == 1) "studio.players.mode.solo" else "studio.players.mode.multi"),
        )
    }
}

@Composable
private fun Cover(
    details: ImportState.Details,
    onChoose: () -> Unit,
    onRemove: () -> Unit,
) {
    val colors = OnvoTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm)) {
        Text(tr("studio.android.details.cover"), style = OnvoTheme.type.headline, color = colors.text)
        val cover = details.cover
        if (cover == null) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .pressable(onClick = onChoose)
                    .clip(OnvoShape.xxl)
                    .background(colors.fill)
                    .padding(vertical = OnvoSpacing.xl, horizontal = OnvoSpacing.lg),
                Arrangement.spacedBy(OnvoSpacing.sm),
                Alignment.CenterHorizontally,
            ) {
                Icon(OnvoIcon.ImagePlus, null, size = 26.dp, tint = colors.accent)
                Text(tr("studio.android.details.cover.add"), style = OnvoTheme.type.label, color = colors.text)
            }
        } else {
            PlanImage(
                cover,
                tr("studio.android.details.cover"),
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 10f)
                    .clip(OnvoShape.xxl)
                    .artEdge(OnvoShape.xxl),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm)) {
                OnvoButton(tr("studio.android.details.cover.change"), onChoose, kind = ButtonKind.Secondary, size = ButtonSize.Small)
                OnvoButton(tr("studio.android.details.cover.remove"), onRemove, kind = ButtonKind.Plain, size = ButtonSize.Small)
            }
        }
        Text(tr("studio.android.details.cover.note"), style = OnvoTheme.type.meta, color = colors.textTertiary)
    }
}

@Composable
private fun PrivateNote() {
    Row(Modifier.semantics(mergeDescendants = true) {}, Arrangement.spacedBy(OnvoSpacing.md)) {
        Icon(OnvoIcon.Lock, null, size = 20.dp, tint = OnvoTheme.colors.accent)
        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
            Text(tr("studio.upload.private"), style = OnvoTheme.type.label, color = OnvoTheme.colors.text)
            Text(tr("studio.upload.private.body"), style = OnvoTheme.type.meta, color = OnvoTheme.colors.textSecondary)
        }
    }
}

/** A project in one line: its cover, name and newest version. */
@Composable
internal fun ProjectLine(
    project: Project,
    modifier: Modifier = Modifier,
    isChosen: Boolean = false,
) {
    val title = project.title.ifBlank { tr("studio.new.untitled") }
    Row(
        modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        Arrangement.spacedBy(OnvoSpacing.md),
        Alignment.CenterVertically,
    ) {
        CoverImage(project.cover, title, Modifier.width(72.dp), radius = OnvoRadius.md)
        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
            Text(
                title,
                style = OnvoTheme.type.label.autoDirection(),
                color = OnvoTheme.colors.text,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                if (project.latest > 0) "v${project.latest}" else OnvoFormat.leftToRight(project.id),
                style = OnvoTheme.type.meta,
                color = OnvoTheme.colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (isChosen) Icon(OnvoIcon.Check, null, size = 20.dp, tint = OnvoTheme.colors.accent)
    }
}

@Composable
internal fun ProjectLineSkeleton(modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().skeleton(), Arrangement.spacedBy(OnvoSpacing.md), Alignment.CenterVertically) {
        SkeletonBox(Modifier.width(72.dp).aspectRatio(16f / 10f), OnvoRadius.md)
        SkeletonLine(width = 150.dp)
    }
}
