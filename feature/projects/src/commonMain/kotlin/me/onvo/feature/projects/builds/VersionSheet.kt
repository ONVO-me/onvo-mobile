package me.onvo.feature.projects.builds

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import me.onvo.core.format.OnvoFormat
import me.onvo.design.components.ActionRow
import me.onvo.design.components.EmptyState
import me.onvo.design.components.FlowLayout
import me.onvo.design.components.GroupedSection
import me.onvo.design.components.Hint
import me.onvo.design.components.HintTone
import me.onvo.design.components.OnvoRow
import me.onvo.design.components.RowAccessory
import me.onvo.design.components.SkeletonBox
import me.onvo.design.components.SkeletonLine
import me.onvo.design.components.skeleton
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.SheetHeader
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.media.CoverImage
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoRadius
import me.onvo.design.theme.OnvoSize
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.build.GameBuild
import me.onvo.domain.build.GameReview
import me.onvo.domain.build.Project
import me.onvo.domain.games.GamePlayerOptions
import me.onvo.feature.projects.StudioText
import me.onvo.feature.projects.project.ProjectIntent
import me.onvo.feature.projects.project.ProjectState
import me.onvo.feature.projects.project.ReviewIssues
import me.onvo.feature.projects.project.VersionState
import me.onvo.feature.projects.project.Work
import me.onvo.feature.projects.release.Release

/** One version: play it, hand it out, bring it into the Store, or build on it. */
@Composable
internal fun ColumnScope.VersionSheet(
    state: ProjectState,
    onIntent: (ProjectIntent) -> Unit,
) {
    val version = state.version ?: return
    val project = state.project ?: return
    // The list has the newer review.
    val build =
        state.model.builds.items
            .firstOrNull { it.version == version.number } ?: version.build
    SheetHeader(tr("studio.build.details"))
    Column(
        Modifier
            .fillMaxWidth()
            .weight(1f)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = OnvoSpacing.page)
            .padding(bottom = OnvoSpacing.xl),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        when {
            build != null -> Details(state, version, build, project, onIntent)
            version.problem != null ->
                EmptyState(tr(version.problem.textKey), icon = OnvoIcon.Alert) {
                    OnvoButton(
                        tr("timeline.retry"),
                        { onIntent(ProjectIntent.RetryVersion) },
                        icon = OnvoIcon.Refresh,
                        kind = ButtonKind.Secondary,
                    )
                }
            else ->
                Column(Modifier.widthIn(max = OnvoSize.readable).fillMaxWidth().skeleton(), Arrangement.spacedBy(OnvoSpacing.lg)) {
                    SkeletonBox(Modifier.fillMaxWidth().aspectRatio(16f / 9), OnvoRadius.xxl)
                    SkeletonLine(width = 180.dp, height = 20.dp)
                    SkeletonLine(width = 120.dp)
                }
        }
    }
}

@Composable
private fun Details(
    state: ProjectState,
    version: VersionState,
    build: GameBuild,
    project: Project,
    onIntent: (ProjectIntent) -> Unit,
) {
    val colors = OnvoTheme.colors
    Column(Modifier.widthIn(max = OnvoSize.readable).fillMaxWidth(), Arrangement.spacedBy(OnvoSpacing.xl)) {
        Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md)) {
            val images = build.manifest.images
            // The second picture shows the game itself. The cover is on the page already.
            CoverImage(
                images.getOrNull(1) ?: build.manifest.cover,
                StudioText.title(build),
                Modifier.clearAndSetSemantics {},
                radius = OnvoRadius.xxl,
            )
            FlowLayout {
                Text(
                    tr("studio.build.version", "version" to build.version),
                    Modifier.align(Alignment.CenterVertically),
                    style = OnvoTheme.type.meta,
                    color = colors.textSecondary,
                )
                BuildStateMark(project.state(build), Modifier.align(Alignment.CenterVertically))
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(StudioText.title(build), Modifier.semantics { heading() }, style = OnvoTheme.type.title, color = colors.text)
                Text(
                    StudioText.joined(StudioText.players(build.manifest), StudioText.access(build.manifest.guests)),
                    style = OnvoTheme.type.callout,
                    color = colors.textSecondary,
                )
            }
            OnvoButton(
                tr("studio.preview.play"),
                { onIntent(ProjectIntent.PlayVersion(build.version)) },
                icon = OnvoIcon.Play,
                size = ButtonSize.Large,
                fullWidth = true,
            )
            if (project.live != build.version) Hint(tr("studio.preview.note"), icon = OnvoIcon.Lock)
        }
        version.failure?.let { Hint(tr(it.textKey), icon = OnvoIcon.Alert, tone = HintTone.Danger) }
        GroupedSection(isRaised = true) {
            LinkRow(state, build, project, onIntent)
            StoreRow(state, build, project, onIntent)
            ActionRow(
                tr("studio.build.reuse"),
                { onIntent(ProjectIntent.OpenRelease(Release.Reuse(build.version))) },
                detail = if (state.model.hasEdits) tr("studio.build.saveFirst") else null,
                icon = OnvoIcon.Layers,
                enabled = state.canWrite && !state.model.hasEdits,
            )
        }
        val review = build.review
        if (review?.decision == GameReview.Decision.ChangesRequested) {
            Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.xs)) {
                Text(tr("studio.store.changes"), style = OnvoTheme.type.headline, color = colors.text)
                ReviewIssues(review) { onIntent(ProjectIntent.Repair(it)) }
            }
        }
        Facts(build, onIntent)
    }
}

@Composable
private fun LinkRow(
    state: ProjectState,
    build: GameBuild,
    project: Project,
    onIntent: (ProjectIntent) -> Unit,
) {
    if (project.link?.version == build.version) {
        ActionRow(
            tr("studio.link.copy"),
            { onIntent(ProjectIntent.CopyLink) },
            detail = tr("studio.link.isLive", "version" to build.version),
            icon = OnvoIcon.Link,
        )
    } else {
        ActionRow(
            tr(if (project.link == null) "studio.link.goLive" else "studio.link.setLive"),
            { onIntent(ProjectIntent.OpenRelease(Release.LinkVersion(build.version))) },
            icon = OnvoIcon.Link,
            enabled = state.canWrite,
        )
    }
}

@Composable
private fun StoreRow(
    state: ProjectState,
    build: GameBuild,
    project: Project,
    onIntent: (ProjectIntent) -> Unit,
) {
    val isReviewing = state.model.work == Work.Review
    when {
        project.live == build.version ->
            ActionRow(
                tr("studio.store.view"),
                { onIntent(ProjectIntent.OpenStore()) },
                icon = OnvoIcon.Store,
                accessory = RowAccessory.Chevron,
            )
        build.review?.decision == GameReview.Decision.Approved ->
            ActionRow(
                // An older version than the one in the Store: this is the way back.
                if (build.version < (project.live ?: 0)) tr("projects.rollback") else tr("studio.build.publish"),
                { onIntent(ProjectIntent.OpenRelease(Release.Publish(build.version))) },
                icon = if (build.version < (project.live ?: 0)) OnvoIcon.Undo else OnvoIcon.Store,
                enabled = state.canWrite,
            )
        else ->
            ActionRow(
                tr("studio.build.review"),
                { onIntent(ProjectIntent.Review(build.version)) },
                icon = OnvoIcon.Store,
                isLoading = isReviewing,
                enabled = state.canWrite || isReviewing,
            )
    }
}

@Composable
private fun Facts(
    build: GameBuild,
    onIntent: (ProjectIntent) -> Unit,
) = GroupedSection(isRaised = true) {
    StudioText.time(build.createdAt)?.let { OnvoRow(tr("studio.build.deployed"), detail = it) }
    StudioText.time(build.review?.reviewedAt)?.let { OnvoRow(tr("studio.build.reviewed"), detail = it) }
    if (build.manifest.isMultiplayer) {
        val isFromHost = build.manifest.player.roomStart == GamePlayerOptions.RoomStart.Solo
        OnvoRow(tr("projects.progress"), value = tr(if (isFromHost) "projects.progress.host" else "projects.progress.fresh"))
    }
    ActionRow(
        tr("studio.build.checksum"),
        { onIntent(ProjectIntent.CopyChecksum(build.sha256)) },
        value = OnvoFormat.leftToRight(build.sha256.take(CHECKSUM)),
    )
}

private const val CHECKSUM = 12
