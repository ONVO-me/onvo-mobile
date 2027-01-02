package me.onvo.feature.projects.list

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import me.onvo.design.components.EmptyArt
import me.onvo.design.components.EmptyState
import me.onvo.design.components.cardSurface
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.pressable
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.media.CoverImage
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoRadius
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSize
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.build.Project
import me.onvo.feature.projects.StudioText
import me.onvo.navigation.AppLink
import me.onvo.navigation.AppLink.ProjectFilter
import me.onvo.navigation.AppLink.ProjectSection
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.Route

/** For somebody who is not signed in. */
@Composable
internal fun ProjectsSignedOut(
    onSignIn: () -> Unit,
    modifier: Modifier = Modifier,
) = EmptyState(tr("studio.list.signedOut.title"), modifier, EmptyArt.Games, message = tr("studio.list.signedOut.body")) {
    OnvoButton(tr("studio.list.signedOut.action"), onSignIn)
}

/** What a filter without games says, with games that could be next there. */
@Composable
internal fun ProjectsEmpty(
    state: ProjectsState,
    onIntent: (ProjectsIntent) -> Unit,
) {
    val navigator = LocalNavigator.current
    val create = @Composable { OnvoButton(tr("studio.list.new"), { onIntent(ProjectsIntent.NewGame) }, icon = OnvoIcon.Plus) }
    when {
        state.board.projects.isEmpty() ->
            Column(
                Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(OnvoSpacing.xl),
            ) {
                EmptyState(tr("studio.empty.all.title"), art = EmptyArt.Games, message = tr("studio.empty.all.body"))
                Column(
                    Modifier.widthIn(max = OnvoSize.readable).fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
                ) {
                    StartWayCard(
                        title = tr("studio.list.builder.title"),
                        note = tr("studio.create.prompt"),
                        icon = OnvoIcon.Sparkles,
                        isMain = true,
                        onClick = { onIntent(ProjectsIntent.NewGame) },
                    )
                    StartWayCard(
                        title = tr("studio.create.remix.title"),
                        note = tr("studio.create.remix.note"),
                        icon = OnvoIcon.Shuffle,
                        onClick = { navigator.open(AppLink.Store(category = null)) },
                    )
                    StartWayCard(
                        title = tr("studio.create.upload"),
                        note = null,
                        icon = OnvoIcon.Upload,
                        onClick = { onIntent(ProjectsIntent.NewGame) },
                    )
                    StartWayCard(
                        title = tr("agents.connect.title"),
                        note = null,
                        icon = OnvoIcon.Plug,
                        onClick = { navigator.open(Route.Settings(AppLink.SettingsSection.Agents)) },
                    )
                }
            }
        state.filter == ProjectFilter.Drafts || state.filter == ProjectFilter.All ->
            EmptyState(tr("studio.empty.drafts.title"), icon = OnvoIcon.Pencil, message = tr("studio.empty.all.body"), action = create)
        else -> Suggestions(state, onIntent)
    }
}

@Composable
private fun StartWayCard(
    title: String,
    note: String?,
    icon: OnvoIcon,
    isMain: Boolean = false,
    onClick: () -> Unit,
) {
    val colors = OnvoTheme.colors
    Row(
        Modifier
            .fillMaxWidth()
            .pressable(onClick, shape = OnvoShape.xxl, scale = 0.98f)
            .semantics(mergeDescendants = true) {}
            .cardSurface(OnvoShape.xxl)
            .padding(OnvoSpacing.md),
        horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(44.dp)
                .background(if (isMain) colors.action else colors.fill, RoundedCornerShape(OnvoRadius.md)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, size = 22.dp, tint = if (isMain) colors.onAction else colors.text)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = OnvoTheme.type.label, color = colors.text)
            if (note != null) {
                Text(note, style = OnvoTheme.type.meta, color = colors.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        Icon(OnvoIcon.ChevronRight, null, size = 18.dp, tint = colors.textTertiary)
    }
}

@Composable
private fun Suggestions(
    state: ProjectsState,
    onIntent: (ProjectsIntent) -> Unit,
) {
    val isLink = state.filter == ProjectFilter.Live
    val suggested = state.suggested
    val message =
        when {
            !isLink -> "studio.empty.store.body"
            suggested.any { it.latest > 0 } -> "studio.empty.link.body"
            else -> "studio.empty.link.bodyNoBuild"
        }
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(OnvoSpacing.md), Alignment.CenterHorizontally) {
        EmptyState(
            tr(if (isLink) "studio.empty.link.title" else "studio.empty.store.title"),
            icon = if (isLink) OnvoIcon.Link else OnvoIcon.Store,
            message = tr(message),
        )
        for (project in suggested) {
            val section =
                if (project.latest == 0) {
                    null
                } else if (isLink) {
                    ProjectSection.Link
                } else {
                    ProjectSection.Review
                }
            Suggestion(project, isLink) { onIntent(ProjectsIntent.Open(project, section)) }
        }
        OnvoButton(tr("studio.empty.action.all"), { onIntent(ProjectsIntent.Show(ProjectFilter.All)) }, kind = ButtonKind.Plain)
    }
}

@Composable
private fun Suggestion(
    project: Project,
    isLink: Boolean,
    onOpen: () -> Unit,
) {
    val colors = OnvoTheme.colors
    val title = StudioText.title(project)
    val action =
        if (project.latest ==
            0
        ) {
            "studio.empty.action.draft"
        } else if (isLink) {
            "studio.empty.action.link"
        } else {
            "studio.empty.action.store"
        }
    Row(
        Modifier
            .widthIn(max = OnvoSize.readable)
            .fillMaxWidth()
            .pressable(onOpen, shape = OnvoShape.xxl, scale = 0.98f)
            .semantics(mergeDescendants = true) {}
            .cardSurface(OnvoShape.xxl)
            .padding(OnvoSpacing.md),
        Arrangement.spacedBy(OnvoSpacing.md),
        Alignment.CenterVertically,
    ) {
        CoverImage(project.listing.cover, title, Modifier.width(92.dp).clearAndSetSemantics {}, radius = OnvoRadius.md)
        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
            Text(title, style = OnvoTheme.type.label, color = colors.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(tr(action), style = OnvoTheme.type.meta, color = colors.accent)
        }
        Icon(OnvoIcon.ChevronRight, null, size = 18.dp, tint = colors.textTertiary)
    }
}
