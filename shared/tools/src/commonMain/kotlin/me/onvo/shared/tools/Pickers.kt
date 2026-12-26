package me.onvo.shared.tools

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import me.onvo.design.components.Choice
import me.onvo.design.components.SearchField
import me.onvo.design.components.SegmentedPills
import me.onvo.design.controls.SheetHeader
import me.onvo.design.haptics.rememberHaptics
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.domain.media.CatalogKind
import me.onvo.domain.media.CatalogPick
import me.onvo.domain.media.CatalogRepository
import me.onvo.domain.media.track
import me.onvo.platform.media.SoundPlayer
import me.onvo.shared.tools.catalog.CatalogFinder
import me.onvo.shared.tools.catalog.CatalogResults
import me.onvo.shared.tools.catalog.CatalogRow
import me.onvo.shared.tools.catalog.CatalogSearch
import me.onvo.shared.tools.catalog.PreviewButton
import org.koin.compose.koinInject

/** Finds a song and plays its preview. Content of a tall sheet. */
@Composable
fun MusicPicker(
    onPick: (CatalogPick) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    catalog: CatalogRepository = koinInject(),
) = CatalogSheet(persistentListOf(CatalogKind.Song), tr("media.song"), onPick, onClose, modifier, catalog)

/** Finds a film or a series. Content of a tall sheet. */
@Composable
fun MoviePicker(
    onPick: (CatalogPick) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    catalog: CatalogRepository = koinInject(),
) = CatalogSheet(persistentListOf(CatalogKind.Movie, CatalogKind.Tv), tr("tools.movies.title"), onPick, onClose, modifier, catalog)

/** Films, series and songs in one place, for a composer with one button for all of them. */
@Composable
fun CatalogPicker(
    onPick: (CatalogPick) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    catalog: CatalogRepository = koinInject(),
) = CatalogSheet(CatalogKind.entries.toImmutableList(), tr("media.catalog"), onPick, onClose, modifier, catalog)

@Composable
private fun CatalogSheet(
    kinds: ImmutableList<CatalogKind>,
    title: String,
    onPick: (CatalogPick) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier,
    catalog: CatalogRepository,
) {
    val scope = rememberCoroutineScope()
    val finder = remember(catalog) { CatalogFinder(scope, catalog, kinds.first()) }
    val search by finder.state.collectAsStateWithLifecycle()
    CatalogSheetContent(search, kinds, title, finder::type, finder::choose, finder::retry, onPick, onClose, modifier) {
        if (CatalogKind.Song in kinds) koinInject<SoundPlayer>() else null
    }
}

@Composable
internal fun CatalogSheetContent(
    search: CatalogSearch,
    kinds: ImmutableList<CatalogKind>,
    title: String,
    onType: (String) -> Unit,
    onChoose: (CatalogKind) -> Unit,
    onRetry: () -> Unit,
    onPick: (CatalogPick) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    sound: @Composable () -> SoundPlayer?,
) {
    val haptics = rememberHaptics()
    val player = sound()
    DisposableEffect(player) { onDispose { player?.stop() } }
    Column(modifier.fillMaxSize().imePadding()) {
        SheetHeader(title, onClose = onClose)
        Column(
            Modifier.padding(horizontal = OnvoSpacing.page).padding(bottom = OnvoSpacing.sm),
            verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
        ) {
            if (kinds.size > 1) {
                val choices =
                    kinds.map {
                        Choice(
                            it,
                            tr("media." + it.wire),
                            if (it ==
                                CatalogKind.Song
                            ) {
                                OnvoIcon.Music
                            } else {
                                OnvoIcon.Film
                            },
                        )
                    }
                SegmentedPills(search.kind, choices.toImmutableList(), onChoose, fullWidth = true, label = title)
            }
            SearchField(search.query, onType, tr("media.search"), isLoading = search.isSearching, focusesOnAppear = true)
        }
        CatalogResults(
            search,
            onRetry,
            Modifier.weight(1f),
            contentPadding = PaddingValues(bottom = OnvoSpacing.xl),
        ) { _, item ->
            val pick = {
                haptics.success()
                player?.stop()
                onPick(item.pick)
                onClose()
            }
            CatalogRow(item, pick, actionLabel = tr("tools.catalog.add")) {
                val track = item.track
                if (track != null && player != null) PreviewButton(track, player)
            }
        }
    }
}
