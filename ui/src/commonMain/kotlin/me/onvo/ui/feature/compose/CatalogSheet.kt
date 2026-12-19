package me.onvo.ui.feature.compose

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.nativra.ui.ExperimentalNativraUiApi
import io.github.nativra.ui.progress.AdaptiveCircularProgressIndicator
import io.github.nativra.ui.search.AdaptiveSearchBar
import io.github.nativra.ui.tabs.AdaptiveTabItem
import io.github.nativra.ui.tabs.AdaptiveTabRow
import me.onvo.domain.repository.CatalogItem
import me.onvo.domain.repository.CatalogKind
import me.onvo.presentation.feature.compose.CatalogSearchContract
import me.onvo.presentation.feature.compose.CatalogSearchViewModel
import me.onvo.ui.common.CatalogLabel
import me.onvo.ui.common.EmptyArt
import me.onvo.ui.common.EmptyStateView
import me.onvo.ui.common.tr
import me.onvo.ui.theme.OnvoColor
import me.onvo.ui.theme.OnvoFont
import me.onvo.ui.theme.OnvoSpacing
import org.koin.compose.viewmodel.koinViewModel

/**
 * Movie / TV / Song catalog search sheet matching iOS `CatalogSearch` (`CatalogButton.swift`).
 * Debounces 350 ms, requires at least 2 trimmed characters, and displays loading, retry, and
 * empty search states.
 */
@OptIn(ExperimentalNativraUiApi::class)
@Composable
fun CatalogSheet(
    onDismiss: () -> Unit,
    onPick: (CatalogItem) -> Unit,
) {
    val viewModel: CatalogSearchViewModel = koinViewModel()
    val state by viewModel.state.collectAsStateWithLifecycle()

    DisposableEffect(Unit) {
        onDispose {
            viewModel.onIntent(CatalogSearchContract.Intent.Reset)
        }
    }

    val kinds = CatalogKind.entries
    val selectedIndex = kinds.indexOf(state.kind).coerceAtLeast(0)
    val movieLabel = tr("media.movie")
    val tvLabel = tr("media.tv")
    val songLabel = tr("media.song")
    val tabs = remember(movieLabel, tvLabel, songLabel) {
        listOf(
            AdaptiveTabItem(label = movieLabel),
            AdaptiveTabItem(label = tvLabel),
            AdaptiveTabItem(label = songLabel),
        )
    }

    ComposerSheetScaffold(
        title = tr("media.catalog"),
        cancelLabel = tr("common.cancel"),
        onCancel = onDismiss,
        skipPartiallyExpanded = true,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = OnvoSpacing.md),
            verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
        ) {
            AdaptiveTabRow(
                selectedTabIndex = selectedIndex,
                tabs = tabs,
                onTabSelected = { idx ->
                    kinds.getOrNull(idx)?.let { kind ->
                        viewModel.onIntent(CatalogSearchContract.Intent.KindSelected(kind))
                    }
                },
                equalWidth = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = OnvoSpacing.lg),
            )

            AdaptiveSearchBar(
                query = state.query,
                onQueryChange = { viewModel.onIntent(CatalogSearchContract.Intent.QueryChanged(it)) },
                placeholder = tr("media.search"),
                showCancelButton = false,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = OnvoSpacing.lg),
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 280.dp, max = 460.dp),
                contentAlignment = Alignment.Center,
            ) {
                when {
                    state.isLoading -> {
                        AdaptiveCircularProgressIndicator(color = OnvoColor.brand)
                    }
                    state.failed -> {
                        TextButton(
                            onClick = { viewModel.onIntent(CatalogSearchContract.Intent.Retry) },
                        ) {
                            Text(
                                text = tr("timeline.retry"),
                                style = OnvoFont.body,
                                color = OnvoColor.brand,
                            )
                        }
                    }
                    state.isEmptyResults -> {
                        EmptyStateView(
                            art = EmptyArt.Search,
                            title = tr("media.noResults"),
                        )
                    }
                    else -> {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .align(Alignment.TopCenter),
                            contentPadding = PaddingValues(
                                horizontal = OnvoSpacing.lg,
                                vertical = OnvoSpacing.sm,
                            ),
                            verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
                        ) {
                            items(
                                items = state.results,
                                key = { "${it.kind.name}-${it.id}" },
                            ) { item ->
                                CatalogLabel(
                                    title = item.title,
                                    subtitle = item.subtitle,
                                    artworkUrl = item.artworkUrl,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable(role = Role.Button) {
                                            onPick(item)
                                            onDismiss()
                                        },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
