package me.onvo.feature.studio.chat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlinx.coroutines.launch
import me.onvo.core.error.isOffline
import me.onvo.core.result.AppResult
import me.onvo.core.text.Strings
import me.onvo.design.components.EmptyState
import me.onvo.design.components.OnvoTextField
import me.onvo.design.components.PullToRefresh
import me.onvo.design.components.SearchField
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ConfirmDialog
import me.onvo.design.controls.IconButton
import me.onvo.design.controls.LocalToasts
import me.onvo.design.controls.MenuEntry
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.OnvoDialog
import me.onvo.design.controls.OnvoMenu
import me.onvo.design.controls.OnvoPage
import me.onvo.design.controls.OnvoTopBar
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.build.BuildSession
import me.onvo.domain.build.ProjectBoard
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.Route
import org.koin.compose.koinInject

/** Searchable, date-grouped list of all MindWire build chats — matching `BuildSessionsView.swift`. */
@Composable
internal fun BuildSessionsRoot(
    desk: BuildDesk = koinInject(),
    board: ProjectBoard = koinInject(),
) {
    val state by desk.state.collectAsStateWithLifecycle()
    val boardState by board.state.collectAsStateWithLifecycle()
    val projects = boardState.projects
    val navigator = LocalNavigator.current
    val toasts = LocalToasts.current
    val scope = rememberCoroutineScope()

    var search by rememberSaveable { mutableStateOf("") }
    var renaming by remember { mutableStateOf<BuildSession?>(null) }
    var deleting by remember { mutableStateOf<BuildSession?>(null) }
    var renameText by rememberSaveable { mutableStateOf("") }

    LaunchedEffect(Unit) {
        launch { desk.load() }
        launch { board.load() }
    }

    val projectById = remember(projects) { projects.associateBy { it.id } }
    val groups =
        remember(state.sessions, search) {
            groupSessions(state.sessions, search)
        }

    OnvoPage(
        topBar = {
            OnvoTopBar(
                title = tr("build.chats.title"),
                onBack = navigator::back,
                isLarge = false,
                actions = {
                    IconButton(
                        icon = OnvoIcon.Compose,
                        label = tr("build.chats.new"),
                        onClick = { navigator.open(Route.Create) },
                    )
                },
            )
        },
    ) { padding ->
        PullToRefresh(
            isRefreshing = state.isLoading && state.sessions.isNotEmpty(),
            onRefresh = { scope.launch { desk.load(again = true) } },
            modifier = Modifier.fillMaxSize(),
            topInset = padding.calculateTopPadding(),
        ) {
            if (groups.isEmpty()) {
                Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                    when {
                        state.sessions.isNotEmpty() ->
                            EmptyState(title = tr("build.chats.nothing"), icon = OnvoIcon.Search)
                        state.isLoading ->
                            CircularProgressIndicator(color = OnvoTheme.colors.accent)
                        state.problem != null ->
                            EmptyState(
                                title = tr("build.chats.failed"),
                                icon = if (state.problem?.isOffline == true) OnvoIcon.Offline else OnvoIcon.Alert,
                            ) {
                                OnvoButton(
                                    title = tr("timeline.retry"),
                                    onClick = { scope.launch { desk.load(again = true) } },
                                    icon = OnvoIcon.Refresh,
                                    kind = ButtonKind.Secondary,
                                )
                            }
                        else ->
                            EmptyState(
                                title = tr("build.chats.empty.title"),
                                message = tr("build.chats.empty.body"),
                                icon = OnvoIcon.Chats,
                            ) {
                                OnvoButton(
                                    title = tr("build.chats.new"),
                                    onClick = { navigator.open(Route.Create) },
                                    icon = OnvoIcon.Compose,
                                )
                            }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding =
                        PaddingValues(
                            top = padding.calculateTopPadding() + OnvoSpacing.sm,
                            bottom = padding.calculateBottomPadding() + OnvoSpacing.xxl,
                        ),
                ) {
                    if (state.sessions.isNotEmpty()) {
                        item(key = "search") {
                            SearchField(
                                text = search,
                                onTextChange = { search = it },
                                prompt = tr("build.chats.search"),
                                onCancel = { search = "" },
                                modifier = Modifier.fillMaxWidth().padding(horizontal = OnvoSpacing.page, vertical = OnvoSpacing.xs),
                            )
                        }
                    }
                    for (group in groups) {
                        item(key = "hdr-${group.key}") {
                            Text(
                                text = tr(group.key),
                                style = OnvoTheme.type.meta.copy(fontWeight = FontWeight.SemiBold),
                                color = OnvoTheme.colors.textSecondary,
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = OnvoSpacing.page)
                                        .padding(top = OnvoSpacing.lg, bottom = OnvoSpacing.xs)
                                        .semantics { heading() },
                            )
                        }
                        items(group.sessions, key = { it.id }) { session ->
                            var menuOpen by remember { mutableStateOf(false) }
                            BuildSessionRow(
                                session = session,
                                state = desk.stateOf(session),
                                project = session.game?.let { projectById[it] },
                                onClick = { navigator.open(Route.BuildChat(session.id)) },
                                trailing = {
                                    Box {
                                        IconButton(
                                            icon = OnvoIcon.More,
                                            label = tr("inbox.list.options"),
                                            onClick = { menuOpen = true },
                                            size = 32.dp,
                                        )
                                        OnvoMenu(
                                            isOpen = menuOpen,
                                            onDismiss = { menuOpen = false },
                                            items =
                                                listOf(
                                                    MenuEntry(tr("build.chat.rename"), OnvoIcon.Pencil) {
                                                        renameText = session.title
                                                        renaming = session
                                                    },
                                                    MenuEntry(tr("build.chat.delete"), OnvoIcon.Trash, isDestructive = true) {
                                                        deleting = session
                                                    },
                                                ),
                                        )
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }
    }

    renaming?.let { target ->
        OnvoDialog(onDismiss = { renaming = null }, label = tr("build.chat.rename")) {
            Text(tr("build.chat.rename"), style = OnvoTheme.type.title2, color = OnvoTheme.colors.text)
            OnvoTextField(
                label = tr("build.chat.name"),
                text = renameText,
                onTextChange = { renameText = it },
                prompt = tr("build.chat.name"),
            )
            Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm)) {
                OnvoButton(
                    title = tr("build.chat.save"),
                    onClick = {
                        val next = renameText.trim()
                        renaming = null
                        if (next.isNotEmpty()) {
                            scope.launch {
                                if (desk.rename(target.id, next) is AppResult.Failure) {
                                    toasts.error(Strings.text("common.error"))
                                }
                            }
                        }
                    },
                    enabled = renameText.isNotBlank(),
                    fullWidth = true,
                )
                OnvoButton(tr("confirm.cancel"), { renaming = null }, kind = ButtonKind.Plain, fullWidth = true)
            }
        }
    }

    deleting?.let { target ->
        ConfirmDialog(
            title = tr("build.chat.delete.title"),
            message = tr("build.chat.delete.body"),
            confirmTitle = tr("build.chat.delete"),
            onConfirm = {
                deleting = null
                scope.launch {
                    if (desk.delete(target.id) is AppResult.Failure) {
                        toasts.error(Strings.text("common.error"))
                    }
                }
            },
            onDismiss = { deleting = null },
            isDestructive = true,
        )
    }
}

internal data class SessionGroup(
    val key: String,
    val sessions: List<BuildSession>,
)

internal fun groupSessions(
    sessions: List<BuildSession>,
    query: String,
): List<SessionGroup> {
    val wanted = query.trim()
    val filtered =
        if (wanted.isEmpty()) sessions else sessions.filter { it.title.contains(wanted, ignoreCase = true) }
    val now = Clock.System.now()
    val today = mutableListOf<BuildSession>()
    val yesterday = mutableListOf<BuildSession>()
    val week = mutableListOf<BuildSession>()
    val older = mutableListOf<BuildSession>()
    for (s in filtered) {
        val age = s.updatedAt?.let { now - it }
        when {
            age != null && age < 1.days -> today += s
            age != null && age < 2.days -> yesterday += s
            age != null && age < 7.days -> week += s
            else -> older += s
        }
    }
    return listOf(
        SessionGroup("build.chats.today", today),
        SessionGroup("build.chats.yesterday", yesterday),
        SessionGroup("build.chats.week", week),
        SessionGroup("build.chats.older", older),
    ).filter { it.sessions.isNotEmpty() }
}
