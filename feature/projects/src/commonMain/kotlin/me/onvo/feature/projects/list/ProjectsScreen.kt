package me.onvo.feature.projects.list

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.collections.immutable.persistentListOf
import me.onvo.core.error.isOffline
import me.onvo.design.components.ActionRow
import me.onvo.design.components.ChipBar
import me.onvo.design.components.Choice
import me.onvo.design.components.EmptyState
import me.onvo.design.components.GroupedSection
import me.onvo.design.components.OfflineBanner
import me.onvo.design.components.PullToRefresh
import me.onvo.design.components.RowAccessory
import me.onvo.design.components.SearchField
import me.onvo.design.components.SkeletonBox
import me.onvo.design.components.SkeletonLine
import me.onvo.design.components.skeleton
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.MenuEntry
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.contextMenu
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoRadius
import me.onvo.design.theme.OnvoSize
import me.onvo.design.theme.OnvoSpacing
import me.onvo.domain.build.Project
import me.onvo.domain.build.ProjectBoardState
import me.onvo.feature.projects.StudioText
import me.onvo.navigation.AppLink.ProjectFilter

/** "My games": everything a creator is working on. The last game is large, the others are rows. */
@Composable
internal fun ProjectsScreen(
    state: ProjectsState,
    onIntent: (ProjectsIntent) -> Unit,
    padding: PaddingValues = PaddingValues(),
    grid: LazyGridState = rememberLazyGridState(),
    onAnalytics: () -> Unit = {},
    onOpenStore: () -> Unit = {},
    onOpenAgents: () -> Unit = {},
    onScrolled: (Float) -> Unit = {},
) {
    LaunchedEffect(grid) {
        snapshotFlow {
            if (grid.firstVisibleItemIndex >
                0
            ) {
                Float.MAX_VALUE
            } else {
                grid.firstVisibleItemScrollOffset.toFloat()
            }
        }.collect(onScrolled)
    }
    PullToRefresh(
        state.isRefreshing,
        { onIntent(ProjectsIntent.Refresh) },
        Modifier.fillMaxSize(),
        enabled = state.board.phase == ProjectBoardState.Phase.Loaded,
        topInset = padding.calculateTopPadding(),
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val side = ((maxWidth - OnvoSize.wide) / 2).coerceAtLeast(0.dp) + OnvoSpacing.page
            LazyVerticalGrid(
                columns = GridCells.Adaptive(TILE),
                state = grid,
                contentPadding =
                    PaddingValues(
                        start = side,
                        end = side,
                        top = padding.calculateTopPadding() + OnvoSpacing.sm,
                        bottom = padding.calculateBottomPadding() + OnvoSpacing.section,
                    ),
                horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.xl),
                verticalArrangement = Arrangement.spacedBy(OnvoSpacing.lg),
            ) {
                whole("offline") { OfflineBanner(Modifier.bleed(OnvoSpacing.page), tr("studio.list.offline")) }
                if (state.board.projects.isNotEmpty()) filters(state, onIntent)
                when (val phase = state.board.phase) {
                    ProjectBoardState.Phase.Idle, ProjectBoardState.Phase.Loading -> whole("skeleton") { ListSkeleton() }
                    is ProjectBoardState.Phase.Failed ->
                        whole("failed") {
                            EmptyState(
                                tr(if (phase.error.isOffline) "studio.list.offline.empty" else "studio.list.failed"),
                                icon = if (phase.error.isOffline) OnvoIcon.Offline else OnvoIcon.Alert,
                            ) {
                                OnvoButton(
                                    tr("timeline.retry"),
                                    { onIntent(ProjectsIntent.Refresh) },
                                    icon = OnvoIcon.Refresh,
                                    kind = ButtonKind.Secondary,
                                )
                            }
                        }
                    ProjectBoardState.Phase.Loaded ->
                        games(
                            state,
                            onIntent,
                            onAnalytics,
                            onOpenStore = onOpenStore,
                            onOpenAgents = onOpenAgents,
                            isWide = this@BoxWithConstraints.maxWidth >= WIDE,
                        )
                }
            }
        }
    }
}

private fun LazyGridScope.whole(
    key: String,
    content: @Composable () -> Unit,
) = item(key, { GridItemSpan(maxLineSpan) }, contentType = key) { content() }

private fun LazyGridScope.filters(
    state: ProjectsState,
    onIntent: (ProjectsIntent) -> Unit,
) {
    whole("filter") {
        ChipBar(
            state.filter,
            persistentListOf(
                Choice(ProjectFilter.All, tr("studio.list.filter.all"), count = state.count(ProjectFilter.All)),
                Choice(ProjectFilter.Drafts, tr("studio.list.filter.drafts"), count = state.count(ProjectFilter.Drafts)),
                Choice(ProjectFilter.Live, tr("studio.list.filter.link"), count = state.count(ProjectFilter.Live)),
                Choice(ProjectFilter.Published, tr("studio.list.filter.store"), count = state.count(ProjectFilter.Published)),
            ),
            { onIntent(ProjectsIntent.Show(it)) },
            Modifier.bleed(OnvoSpacing.page),
            tr("studio.list.filter"),
        )
    }
    if (state.inFilter.isNotEmpty()) {
        whole("search") { SearchField(state.search, { onIntent(ProjectsIntent.Search(it)) }, tr("studio.list.search")) }
    }
}

private fun LazyGridScope.games(
    state: ProjectsState,
    onIntent: (ProjectsIntent) -> Unit,
    onAnalytics: () -> Unit,
    onOpenStore: () -> Unit,
    onOpenAgents: () -> Unit,
    isWide: Boolean,
) {
    val games = state.found
    when {
        games.isNotEmpty() -> {
            val first = games.first()
            item("hero", { GridItemSpan(maxLineSpan) }, "hero") {
                ProjectHero(
                    first,
                    first.id in state.board.edits,
                    state.numbers[first.id],
                    taps(first, state, onIntent),
                    isWide,
                    Modifier.padding(bottom = OnvoSpacing.sm).animateItem(),
                )
            }
            items(games.drop(1), { "game/" + it.id }, contentType = { "game" }) { game ->
                ProjectTile(game, game.id in state.board.edits, state.numbers[game.id], taps(game, state, onIntent), Modifier.animateItem())
            }
        }
        state.inFilter.isNotEmpty() ->
            whole("nothing") {
                EmptyState(tr("studio.empty.search.title"), icon = OnvoIcon.Search, message = tr("studio.empty.search.body")) {
                    OnvoButton(tr("studio.empty.search.clear"), { onIntent(ProjectsIntent.Search("")) }, kind = ButtonKind.Secondary)
                }
            }
        else -> whole("empty") { ProjectsEmpty(state, onIntent, onOpenStore = onOpenStore, onOpenAgents = onOpenAgents) }
    }
    whole("more") { WaysToStart(onIntent, onAnalytics, showsNew = games.isNotEmpty()) }
}

@Composable
private fun WaysToStart(
    onIntent: (ProjectsIntent) -> Unit,
    onAnalytics: () -> Unit,
    showsNew: Boolean,
) {
    GroupedSection(Modifier.padding(top = OnvoSpacing.sm)) {
        if (showsNew) {
            ActionRow(tr("studio.list.new"), { onIntent(ProjectsIntent.NewGame) }, icon = OnvoIcon.Plus, accessory = RowAccessory.Chevron)
            ActionRow(
                tr("studio.tab.analytics"),
                onAnalytics,
                icon = OnvoIcon.Chart,
                accessory = RowAccessory.Chevron,
            )
        }
        ActionRow(
            tr("studio.list.builder.title"),
            { onIntent(ProjectsIntent.OpenBuilder) },
            detail = tr("studio.list.builder.body"),
            icon = OnvoIcon.Hammer,
            accessory = RowAccessory.Chevron,
        )
    }
}

@Composable
private fun taps(
    project: Project,
    state: ProjectsState,
    onIntent: (ProjectsIntent) -> Unit,
): ProjectTaps {
    val menu =
        buildList {
            if (project.latest > 0) add(MenuEntry(tr("studio.project.preview"), OnvoIcon.Play) { onIntent(ProjectsIntent.Play(project)) })
            if (project.link != null) add(MenuEntry(tr("studio.link.copy"), OnvoIcon.Copy) { onIntent(ProjectsIntent.CopyLink(project)) })
            if (project.link != null || project.live != null) {
                add(MenuEntry(tr("studio.next.share"), OnvoIcon.Share) { onIntent(ProjectsIntent.ShareGame(project)) })
            }
            if (project.live !=
                null
            ) {
                add(MenuEntry(tr("studio.store.view"), OnvoIcon.Store) { onIntent(ProjectsIntent.OpenStore(project)) })
            }
            add(MenuEntry(tr("studio.build.manage"), OnvoIcon.Sliders, startsSection = true) { onIntent(ProjectsIntent.Open(project)) })
        }
    return ProjectTaps(
        open = { onIntent(ProjectsIntent.Open(project)) },
        play = { onIntent(ProjectsIntent.Play(project)) },
        menu = Modifier.contextMenu(menu, StudioText.title(project)),
        isChosen = project.id == state.chosen,
    )
}

@Composable
private fun ListSkeleton() {
    val label = tr("studio.list.loading")
    Box(Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = label }) {
        Column(Modifier.widthIn(max = 520.dp).skeleton(), Arrangement.spacedBy(OnvoSpacing.md)) {
            SkeletonBox(Modifier.fillMaxWidth().aspectRatio(16f / 9), OnvoRadius.xxl)
            SkeletonLine(width = 180.dp, height = 18.dp)
            SkeletonLine(width = 130.dp)
            repeat(3) {
                Row(Modifier.padding(top = OnvoSpacing.sm), Arrangement.spacedBy(OnvoSpacing.md), Alignment.CenterVertically) {
                    SkeletonBox(Modifier.size(124.dp, 70.dp), OnvoRadius.lg)
                    Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                        SkeletonLine(width = 130.dp, height = 14.dp)
                        SkeletonLine(width = 80.dp)
                    }
                }
            }
        }
    }
}

/** Lets a row reach the edges of the screen, out of the margin of the list. */
internal fun Modifier.bleed(by: Dp): Modifier = layout { measurable, constraints ->
    val extra = by.roundToPx()
    val width = constraints.maxWidth + extra * 2
    val place = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
    layout(constraints.maxWidth, place.height) { place.place(-extra, 0) }
}

/** Room for the art, the longest status and the play button. On a phone it is one column. */
private val TILE = 380.dp
private val WIDE = 700.dp
