package me.onvo.feature.projects.project

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.collections.immutable.toImmutableList
import me.onvo.core.error.isOffline
import me.onvo.design.components.ActionRow
import me.onvo.design.components.EmptyArt
import me.onvo.design.components.EmptyState
import me.onvo.design.components.GroupedSection
import me.onvo.design.components.OfflineBanner
import me.onvo.design.components.PullToRefresh
import me.onvo.design.components.RowAccessory
import me.onvo.design.components.SkeletonBox
import me.onvo.design.components.SkeletonLine
import me.onvo.design.components.skeleton
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.IconButton
import me.onvo.design.controls.MenuEntry
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.OnvoMenu
import me.onvo.design.controls.OnvoPage
import me.onvo.design.controls.OnvoTopBar
import me.onvo.design.controls.TopBarState
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.media.MediaItem
import me.onvo.design.media.mediaViewerSource
import me.onvo.design.media.rememberMediaViewer
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoRadius
import me.onvo.design.theme.OnvoSize
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.build.BuildSessionsLookup
import me.onvo.domain.build.Project
import me.onvo.domain.build.ProjectFailure
import me.onvo.feature.projects.StudioText
import me.onvo.feature.projects.list.bleed

/** Where the parts of the page are, for links that lead to one of them. */
@Stable
internal class ProjectPlaces(
    val scroll: ScrollState,
) {
    private var page: LayoutCoordinates? = null
    private val parts = mutableMapOf<ProjectPlace, LayoutCoordinates>()
    internal var bars = 0f

    internal fun page(): Modifier = Modifier.onPlaced { page = it }

    internal fun part(place: ProjectPlace): Modifier = Modifier.onPlaced { parts[place] = it }

    /** The part ends up below the bar, which the page runs behind. */
    suspend fun show(place: ProjectPlace) {
        val page = page?.takeIf { it.isAttached } ?: return
        val part = parts[place]?.takeIf { it.isAttached } ?: return
        scroll.animateScrollTo((page.localPositionOf(part).y - bars).toInt().coerceAtLeast(0))
    }
}

@Composable
internal fun rememberProjectPlaces(): ProjectPlaces {
    val scroll = rememberScrollState()
    return remember(scroll) { ProjectPlaces(scroll) }
}

/** One game of the creator: what comes next, who can play it, and everything on its page. */
@Composable
internal fun ProjectScreen(
    state: ProjectState,
    onIntent: (ProjectIntent) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    places: ProjectPlaces = rememberProjectPlaces(),
    onAnalytics: (String) -> Unit = {},
    buildSessions: BuildSessionsLookup? = null,
    onOpenBuildChat: (String) -> Unit = {},
) {
    val phase = state.model.phase
    // Also when it was here a moment ago.
    val project = state.project.takeIf { phase != ProjectModelState.Phase.Missing }
    var titleEnd by remember { mutableFloatStateOf(Float.MAX_VALUE) }
    val hasPage = project != null
    val bar = remember(places, hasPage) { TopBarState { if (hasPage) places.scroll.value - titleEnd else places.scroll.value.toFloat() } }
    OnvoPage(
        modifier,
        topBar = {
            OnvoTopBar(
                tr("games.owner.manage"),
                onBack = onBack,
                state = bar,
                titleContent = { BarTitle(project?.let { StudioText.title(it) } ?: tr("games.owner.manage"), bar) },
            ) {
                if (project != null) {
                    IconButton(OnvoIcon.Chart, tr("studio.tab.analytics"), { onAnalytics(project.id) })
                    ProjectMenu(project, onIntent)
                }
            }
        },
    ) { padding ->
        PullToRefresh(
            state.isRefreshing,
            { onIntent(ProjectIntent.Refresh) },
            Modifier.fillMaxSize(),
            enabled = project != null,
            topInset = padding.calculateTopPadding(),
        ) {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val width = maxWidth
                Column(Modifier.fillMaxSize().verticalScroll(places.scroll)) {
                    if (project != null) {
                        Content(
                            state,
                            project,
                            width,
                            padding,
                            places,
                            onIntent,
                            onTitleEnd = { titleEnd = it },
                            buildSessions = buildSessions,
                            onOpenBuildChat = onOpenBuildChat,
                        )
                    } else {
                        Waiting(phase, padding, onIntent, onBack)
                    }
                }
            }
        }
    }
}

@Composable
private fun BarTitle(
    title: String,
    bar: TopBarState,
) {
    val isGone by remember(bar) { derivedStateOf { bar.scrolled > 0.5f } }
    Text(
        if (isGone) title else tr("games.owner.manage"),
        Modifier.clearAndSetSemantics {},
        style = OnvoTheme.type.headline,
        color = OnvoTheme.colors.text,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun Content(
    state: ProjectState,
    project: Project,
    width: Dp,
    padding: PaddingValues,
    places: ProjectPlaces,
    onIntent: (ProjectIntent) -> Unit,
    onTitleEnd: (Float) -> Unit,
    buildSessions: BuildSessionsLookup?,
    onOpenBuildChat: (String) -> Unit,
) {
    val sessions = buildSessions?.sessions?.collectAsStateWithLifecycle()?.value.orEmpty()
    val buildChat = sessions.firstOrNull { it.game == project.id }
    LaunchedEffect(buildSessions) { buildSessions?.load() }

    val images = project.listing.images
    val viewer = rememberMediaViewer()
    val items = remember(images) { images.map { MediaItem(it) }.toImmutableList() }
    val isWide = width >= TWO_COLUMNS
    val density = LocalDensity.current
    val inset = padding.calculateTopPadding()
    places.bars = with(density) { (inset + OnvoSpacing.md).toPx() }
    val titleEnd = with(density) { 96.dp.toPx() }
    SideEffect { onTitleEnd(titleEnd) }
    Column(
        places
            .page()
            .fillMaxWidth()
            .padding(top = inset + OnvoSpacing.md, bottom = padding.calculateBottomPadding() + OnvoSpacing.section),
    ) {
        val top = @Composable {
            Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(OnvoSpacing.lg)) {
                OfflineBanner(Modifier.bleed(OnvoSpacing.page), tr("studio.project.offline"))
                ProjectTitle(
                    state,
                    project,
                    onIntent,
                    isNarrow = width < NARROW,
                    onCover = if (items.isEmpty()) null else ({ viewer.open(items) }),
                    coverModifier = if (items.isEmpty()) Modifier else Modifier.mediaViewerSource(viewer, items.first().id),
                )
                AnimatedVisibility(
                    state.model.hasEdits,
                    enter = OnvoTheme.motion.unfold,
                    exit = OnvoTheme.motion.fold,
                ) { KeptEdits(state, onIntent) }
            }
        }
        val editWithAi = @Composable {
            buildChat?.let { chat ->
                GroupedSection {
                    ActionRow(
                        title = tr("studio.project.edit"),
                        onClick = { onOpenBuildChat(chat.id) },
                        detail = tr("studio.project.edit.note"),
                        icon = OnvoIcon.Sparkles,
                        accessory = RowAccessory.Chevron,
                    )
                }
            }
        }
        val link = @Composable { LinkSection(state, project, onIntent, places.part(ProjectPlace.Link)) }
        val store = @Composable { StoreSection(state, project, onIntent, places.part(ProjectPlace.Store)) }
        val page = @Composable { PageSection(state, project, onIntent, places.part(ProjectPlace.Page)) }
        val builds = @Composable { BuildsSection(state, project, onIntent, places.part(ProjectPlace.Builds)) }
        val agent = @Composable { AgentSection(state, project, onIntent) }
        val stats = @Composable { StatsSection(state, project, onIntent) }
        val gap = Arrangement.spacedBy(OnvoSpacing.section)
        if (isWide) {
            Row(
                Modifier
                    .align(Alignment.CenterHorizontally)
                    .widthIn(max = OnvoSize.wide)
                    .fillMaxWidth()
                    .padding(horizontal = OnvoSpacing.page),
                Arrangement.spacedBy(OnvoSpacing.xxl),
            ) {
                Column(Modifier.weight(1f), gap) {
                    top()
                    page()
                    editWithAi()
                    link()
                    store()
                    builds()
                }
                Column(Modifier.width(SIDE), gap) {
                    stats()
                    agent()
                }
            }
        } else {
            Column(
                Modifier
                    .align(Alignment.CenterHorizontally)
                    .widthIn(max = ONE_COLUMN)
                    .fillMaxWidth()
                    .padding(horizontal = OnvoSpacing.page),
                gap,
            ) {
                top()
                page()
                editWithAi()
                link()
                store()
                builds()
                agent()
                stats()
            }
        }
    }
}

@Composable
private fun ProjectMenu(
    project: Project,
    onIntent: (ProjectIntent) -> Unit,
) {
    var isOpen by remember { mutableStateOf(false) }
    val hasPage = project.live != null || project.link != null
    Box {
        IconButton(OnvoIcon.More, tr("studio.project.more"), { isOpen = true })
        OnvoMenu(
            isOpen,
            { isOpen = false },
            listOfNotNull(
                MenuEntry(tr("studio.project.openPage"), OnvoIcon.ArrowUpRight) { onIntent(ProjectIntent.OpenGame) }.takeIf { hasPage },
                MenuEntry(tr("studio.next.share"), OnvoIcon.Share) { onIntent(ProjectIntent.Share) }.takeIf { hasPage },
                MenuEntry(tr("studio.project.copyId"), OnvoIcon.Copy) { onIntent(ProjectIntent.CopyId) },
                MenuEntry(tr("studio.project.refresh"), OnvoIcon.Refresh) { onIntent(ProjectIntent.RefreshVersions) },
            ),
        )
    }
}

/** Before there is a project, or when there is none. */
@Composable
private fun Waiting(
    phase: ProjectModelState.Phase,
    padding: PaddingValues,
    onIntent: (ProjectIntent) -> Unit,
    onBack: () -> Unit,
) {
    val place = Modifier.padding(top = padding.calculateTopPadding() + OnvoSpacing.xxl)
    when (phase) {
        ProjectModelState.Phase.Loading, ProjectModelState.Phase.Ready -> {
            val label = tr("studio.project.loading")
            Column(
                Modifier
                    .skeleton()
                    .padding(top = padding.calculateTopPadding() + OnvoSpacing.md)
                    .padding(horizontal = OnvoSpacing.page)
                    .clearAndSetSemantics { contentDescription = label },
                Arrangement.spacedBy(OnvoSpacing.lg),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md), verticalAlignment = Alignment.Top) {
                    SkeletonBox(Modifier.width(128.dp).height(72.dp), OnvoRadius.lg)
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SkeletonLine(width = 90.dp, height = 18.dp)
                        SkeletonLine(width = 170.dp, height = 24.dp)
                    }
                }
                SkeletonBox(Modifier.fillMaxWidth().height(52.dp), 26.dp)
                SkeletonBox(Modifier.fillMaxWidth().height(170.dp), OnvoRadius.card)
            }
        }
        ProjectModelState.Phase.Missing ->
            EmptyState(tr("studio.error.missing"), place, EmptyArt.Broken) {
                OnvoButton(tr("studio.project.back"), onBack, kind = ButtonKind.Secondary)
            }
        is ProjectModelState.Phase.Failed ->
            EmptyState(
                tr("studio.project.failed"),
                place,
                icon = if (phase.error.isOffline) OnvoIcon.Offline else OnvoIcon.Alert,
                message = tr(ProjectFailure.of(phase.error).textKey),
            ) {
                OnvoButton(tr("timeline.retry"), { onIntent(ProjectIntent.Retry) }, icon = OnvoIcon.Refresh, kind = ButtonKind.Secondary)
            }
    }
}

private val MOST_ART = 420.dp
private val TWO_COLUMNS = 900.dp
private val ONE_COLUMN = 720.dp
private val SIDE = 360.dp

/** Two buttons beside each other do not fit any more. */
private val NARROW = 360.dp
