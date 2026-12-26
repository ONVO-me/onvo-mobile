package me.onvo.feature.projects.release

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import me.onvo.core.format.OnvoFormat
import me.onvo.design.components.GroupedSection
import me.onvo.design.components.Hint
import me.onvo.design.components.HintTone
import me.onvo.design.components.ToggleRow
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.SheetHeader
import me.onvo.design.haptics.rememberHaptics
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.media.CoverImage
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoRadius
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.build.GameImpact
import me.onvo.domain.build.Project
import me.onvo.feature.projects.StudioText
import me.onvo.feature.projects.project.ProjectIntent
import me.onvo.feature.projects.project.ProjectModelState
import me.onvo.feature.projects.project.ProjectState
import me.onvo.feature.projects.project.linkTitle

/** Says what is about to happen, for whom, and with which version. */
@Composable
internal fun ColumnScope.ReleaseSheet(
    state: ProjectState,
    onIntent: (ProjectIntent) -> Unit,
) {
    val step = state.release ?: return
    val project = state.project ?: return
    val release = step.release
    val haptics = rememberHaptics()
    LaunchedEffect(release) { if (release.isDestructive) haptics.warning() }
    SheetHeader(title(release, project))
    Column(
        Modifier
            .fillMaxWidth()
            .weight(1f, fill = false)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = OnvoSpacing.page)
            .padding(top = OnvoSpacing.xs, bottom = OnvoSpacing.lg),
        Arrangement.spacedBy(OnvoSpacing.lg),
    ) {
        Subject(state, step, project)
        Text(sentence(release, project), style = OnvoTheme.type.callout, color = OnvoTheme.colors.textSecondary)
        val facts = facts(step, project, state.model)
        if (facts.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm)) { for ((text, icon) in facts) Hint(text, icon = icon) }
        }
        if (release.replaces(state.model)) AudiencePart(step, onIntent)
        step.failure?.let {
            Hint(tr(it.textKey), Modifier.semantics { liveRegion = LiveRegionMode.Assertive }, OnvoIcon.Alert, HintTone.Danger)
        }
        val work = state.model.work
        if (step.isRunning && work != null) Hint(StudioText.work(work), icon = OnvoIcon.Clock)
        Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm)) {
            OnvoButton(
                action(release, project, state.model),
                { onIntent(ProjectIntent.RunRelease) },
                kind = if (release.isDestructive) ButtonKind.Destructive else ButtonKind.Primary,
                size = ButtonSize.Large,
                fullWidth = true,
                isLoading = step.isRunning,
                enabled = step.isRunning || step.canRun(state.model, state.isOnline),
            )
            OnvoButton(
                tr("studio.confirm.cancel"),
                { onIntent(ProjectIntent.CloseSheet) },
                kind = ButtonKind.Plain,
                fullWidth = true,
                enabled = !step.isRunning,
            )
        }
    }
}

// Words

@Composable
private fun title(
    release: Release,
    project: Project,
): String {
    val live = project.live
    return when (release) {
        Release.Link -> tr(if (project.link == null) "studio.link.create" else "studio.link.update")
        is Release.LinkVersion -> tr(if (project.link == null) "studio.link.goLive" else "studio.link.setLive")
        Release.RemoveLink -> tr(if (live == null) "studio.link.offline" else "studio.link.retire")
        is Release.Publish -> if (live != null && release.version < live) tr("projects.rollback") else tr("studio.store.publishTitle")
        Release.Unpublish -> tr("studio.store.remove")
        is Release.Reuse -> tr("studio.build.reuse.title")
    }
}

@Composable
private fun sentence(
    release: Release,
    project: Project,
): String = when (release) {
    Release.Link, is Release.LinkVersion -> tr(if (project.link == null) "studio.confirm.link.create" else "studio.confirm.link.update")
    Release.RemoveLink -> tr("studio.confirm.link.remove")
    is Release.Publish -> tr("studio.confirm.store.publish")
    Release.Unpublish -> tr("studio.confirm.store.remove")
    is Release.Reuse -> tr("studio.build.reuse.body", "version" to release.version)
}

@Composable
private fun action(
    release: Release,
    project: Project,
    model: ProjectModelState,
): String = when (release) {
    Release.Link -> tr(linkTitle(model))
    is Release.Publish -> tr("studio.store.publish", "version" to release.version)
    is Release.Reuse -> tr("studio.build.reuse.action")
    else -> title(release, project)
}

@Composable
private fun versionLine(
    release: Release,
    project: Project,
    model: ProjectModelState,
): String {
    val before =
        when (release) {
            Release.Link, is Release.LinkVersion -> project.link?.version
            is Release.Publish -> project.live
            else -> null
        }
    val number = release.number(model) ?: return tr("studio.confirm.newVersion")
    if (before != null && before != number) return tr("studio.confirm.versionChange", "from" to before, "to" to number)
    return tr("studio.build.version", "version" to number)
}

@Composable
private fun facts(
    step: ReleaseState,
    project: Project,
    model: ProjectModelState,
): List<Pair<String, OnvoIcon>> {
    // Settings belong to a version, so the draft may say something else.
    val guests =
        when (step.release) {
            Release.Link -> model.form?.allowsGuests
            is Release.LinkVersion, is Release.Publish -> step.build?.manifest?.guests
            else -> null
        }
    val link = project.link
    val access =
        guests?.let {
            tr(if (it) "studio.confirm.guests" else "studio.confirm.account") to if (it) OnvoIcon.People else OnvoIcon.Lock
        }
    val other =
        when (step.release) {
            Release.Link, is Release.LinkVersion, Release.RemoveLink ->
                tr(if (project.live == null) "studio.confirm.storeHidden" else "studio.confirm.storeStays") to OnvoIcon.Store
            is Release.Publish, Release.Unpublish ->
                link?.let { tr("studio.confirm.linkStays", "version" to it.version) to OnvoIcon.Link }
            is Release.Reuse -> null
        }
    return listOfNotNull(access, other)
}

// Parts

@Composable
private fun Subject(
    state: ProjectState,
    step: ReleaseState,
    project: Project,
) {
    val name = step.build?.let { StudioText.title(it) } ?: state.form?.let { StudioText.title(it) } ?: StudioText.title(project)
    Row(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        Arrangement.spacedBy(OnvoSpacing.md),
        Alignment.CenterVertically,
    ) {
        val cover = step.build?.manifest?.cover ?: project.listing.cover
        CoverImage(cover, name, Modifier.width(112.dp).clearAndSetSemantics {}, radius = OnvoRadius.lg)
        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
            Text(name, style = OnvoTheme.type.headline, color = OnvoTheme.colors.text, maxLines = 3, overflow = TextOverflow.Ellipsis)
            Text(versionLine(step.release, project, state.model), style = OnvoTheme.type.meta, color = OnvoTheme.colors.textSecondary)
        }
    }
}

/** Who plays the version that is replaced, and what happens to them. */
@Composable
private fun AudiencePart(
    step: ReleaseState,
    onIntent: (ProjectIntent) -> Unit,
) = Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md)) {
    val motion = OnvoTheme.motion
    AnimatedContent(step.audience, transitionSpec = { motion.swap() }) { audience ->
        when (audience) {
            Audience.Checking -> Hint(tr("studio.impact.checking"), icon = OnvoIcon.People)
            Audience.Unknown -> Hint(tr("studio.impact.unavailable"), icon = OnvoIcon.People)
            is Audience.Known -> Hint(players(audience.impact), icon = OnvoIcon.People)
            Audience.Stale ->
                Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md)) {
                    Hint(tr("studio.impact.stale"), icon = OnvoIcon.Warning, tone = HintTone.Warning)
                    OnvoButton(
                        tr("studio.project.refresh"),
                        { onIntent(ProjectIntent.RecountPlayers) },
                        icon = OnvoIcon.Refresh,
                        kind = ButtonKind.Secondary,
                        size = ButtonSize.Small,
                    )
                }
        }
    }
    GroupedSection(isRaised = true) {
        ToggleRow(
            tr("studio.impact.restart"),
            step.restarts,
            { onIntent(ProjectIntent.RestartPlayers(it)) },
            detail = tr(if (step.restarts) "studio.impact.restart.note" else "studio.impact.notify.note"),
            enabled = !step.isRunning,
        )
    }
}

@Composable
private fun players(impact: GameImpact): String {
    val players = impact.players
    val rooms = impact.rooms
    return when {
        players == null || rooms == null -> tr("studio.impact.unavailable")
        players == 0 && rooms == 0 -> tr("studio.impact.none")
        else -> tr("studio.impact.now", "players" to OnvoFormat.grouped(players), "rooms" to OnvoFormat.grouped(rooms))
    }
}
