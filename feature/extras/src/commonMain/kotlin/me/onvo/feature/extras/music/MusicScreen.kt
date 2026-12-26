package me.onvo.feature.extras.music

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalUriHandler
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.collections.immutable.toImmutableList
import me.onvo.core.text.Strings
import me.onvo.design.components.EmptyState
import me.onvo.design.components.SearchField
import me.onvo.design.components.SectionHeader
import me.onvo.design.controls.IconButton
import me.onvo.design.controls.LocalToasts
import me.onvo.design.controls.MenuEntry
import me.onvo.design.controls.OnvoMenu
import me.onvo.design.controls.OnvoPage
import me.onvo.design.controls.OnvoTopBar
import me.onvo.design.controls.rememberTopBarState
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.domain.media.CatalogItem
import me.onvo.domain.media.track
import me.onvo.navigation.LocalNavigator
import me.onvo.shared.tools.catalog.CatalogResults
import me.onvo.shared.tools.catalog.CatalogRow
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

@Composable
internal fun MusicRoot(query: String?) {
    val model = koinViewModel<MusicViewModel> { parametersOf(query) }
    val state by model.state.collectAsStateWithLifecycle()
    val navigator = LocalNavigator.current
    val toasts = LocalToasts.current
    val system = LocalUriHandler.current
    LaunchedEffect(model) {
        model.effects.collect { effect ->
            when (effect) {
                is MusicEffect.OpenSong -> system.openSafely(effect.url)
                is MusicEffect.Say -> Strings.text(effect.text).let { if (effect.isError) toasts.error(it) else toasts.success(it) }
            }
        }
    }
    MusicScreen(state, model::onIntent, navigator::back)
}

@Composable
internal fun MusicScreen(
    state: MusicScreenState,
    onIntent: (MusicIntent) -> Unit,
    onBack: () -> Unit,
) {
    val list = rememberLazyListState()
    val direction = LocalLayoutDirection.current
    OnvoPage(topBar = { OnvoTopBar(tr("tools.music.title"), onBack = onBack, state = rememberTopBarState(list)) }) { padding ->
        val sides =
            PaddingValues(
                start = padding.calculateStartPadding(direction),
                end = padding.calculateEndPadding(direction),
                top = padding.calculateTopPadding(),
                bottom = padding.calculateBottomPadding() + OnvoSpacing.lg,
            )
        CatalogResults(
            state.search,
            { onIntent(MusicIntent.Retry) },
            Modifier.imePadding(),
            contentPadding = sides,
            listState = list,
            header = {
                item("search") {
                    SearchField(
                        state.search.query,
                        { onIntent(MusicIntent.Type(it)) },
                        tr("tools.music.search"),
                        Modifier.padding(horizontal = OnvoSpacing.page, vertical = OnvoSpacing.sm),
                        isLoading = state.search.isSearching,
                        // The queue is what somebody came for when music is already there.
                        focusesOnAppear = state.music.current == null && state.search.query.isEmpty(),
                    )
                }
            },
            start = { MusicStart(state, onIntent) },
        ) { _, item ->
            SongRow(item, state, onIntent)
        }
    }
}

/** Before anything is typed: the queue, or what this page is for. */
@Composable
private fun MusicStart(
    state: MusicScreenState,
    onIntent: (MusicIntent) -> Unit,
) {
    val music = state.music
    if (music.current == null) {
        EmptyState(tr("tools.music.start"), icon = OnvoIcon.Music, message = tr("tools.music.startHint"))
        return
    }
    androidx.compose.foundation.layout.Column {
        SectionHeader(tr("tools.music.queue"), Modifier.padding(horizontal = OnvoSpacing.page), count = music.queue.size)
        music.queue.forEachIndexed { index, track ->
            TrackRow(track, music, index == music.index, { onIntent(MusicIntent.SkipTo(index)) })
        }
    }
}

@Composable
private fun SongRow(
    item: CatalogItem,
    state: MusicScreenState,
    onIntent: (MusicIntent) -> Unit,
) {
    val track = item.track
    val isCurrent = state.music.current?.id == item.id
    val action =
        when {
            track == null -> tr("feed.card.openSong", "title" to item.title)
            isCurrent && state.music.isPlaying -> tr("tools.music.pausePreview", "title" to item.title)
            else -> tr("tools.music.playPreview", "title" to item.title)
        }
    CatalogRow(
        item,
        { onIntent(MusicIntent.Play(item)) },
        actionLabel = action,
        isCurrent = isCurrent,
        detail = if (track == null) listOfNotNull(item.artist, tr("tools.music.onlySpotify")).joinToString(" · ") else item.artist,
    ) {
        Row {
            if (isCurrent) PlayingBars(state.music.isPlaying)
            if (track != null) SongMenu(item, onIntent)
        }
    }
}

@Composable
private fun SongMenu(
    item: CatalogItem,
    onIntent: (MusicIntent) -> Unit,
) {
    var isOpen by remember { mutableStateOf(false) }
    val system = LocalUriHandler.current
    val page = item.url
    Box {
        IconButton(OnvoIcon.More, tr("tools.music.options", "title" to item.title), { isOpen = true })
        OnvoMenu(
            isOpen,
            { isOpen = false },
            listOfNotNull(
                MenuEntry(tr("tools.music.playNext"), OnvoIcon.Next) { onIntent(MusicIntent.PlayNext(item)) },
                MenuEntry(tr("tools.music.addLast"), OnvoIcon.Playlist) { onIntent(MusicIntent.AddToQueue(item)) },
                page?.let { MenuEntry(tr("tools.music.openFull"), OnvoIcon.ShareExternal, startsSection = true) { system.openSafely(it) } },
            ).toImmutableList(),
        )
    }
}
