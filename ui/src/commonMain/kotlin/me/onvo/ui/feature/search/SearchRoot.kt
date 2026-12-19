@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalNativraUiApi::class)

package me.onvo.ui.feature.search

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Flight
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.outlined.ShowChart
import androidx.compose.material.icons.outlined.Spa
import androidx.compose.material.icons.outlined.SportsEsports
import androidx.compose.material.icons.outlined.SportsSoccer
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.nativra.ui.ExperimentalNativraUiApi
import io.github.nativra.ui.navigation.AdaptiveTopBar
import io.github.nativra.ui.navigation.UIKitNavigationBarConfiguration
import io.github.nativra.ui.progress.AdaptiveCircularProgressIndicator
import io.github.nativra.ui.search.AdaptiveSearchBar
import me.onvo.domain.feature.feed.PostCategory
import me.onvo.domain.feature.feed.PostInteractionStore
import me.onvo.presentation.feature.search.SearchContract
import me.onvo.presentation.feature.search.SearchViewModel
import me.onvo.ui.common.EmptyArt
import me.onvo.ui.common.EmptyStateView
import me.onvo.ui.common.ErrorStateView
import me.onvo.ui.common.ObserveAsEvents
import me.onvo.ui.common.ToastCenter
import me.onvo.ui.common.asString
import me.onvo.ui.common.tr
import me.onvo.ui.common.trNow
import me.onvo.ui.feature.social.ControlledFollowableUserRow
import me.onvo.ui.theme.OnvoColor
import me.onvo.ui.theme.OnvoFont
import me.onvo.ui.theme.OnvoSpacing
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun DiscoverRoot(
    onOpenCategory: (String) -> Unit,
    onOpenProfile: (String) -> Unit,
    viewModel: SearchViewModel = koinViewModel(),
    modifier: Modifier = Modifier,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val interactions = koinInject<PostInteractionStore>()

    LaunchedEffect(Unit) {
        viewModel.onIntent(SearchContract.Intent.LoadSuggested())
    }

    ObserveAsEvents(viewModel.effect) { effect ->
        when (effect) {
            is SearchContract.Effect.NavigateToProfile -> onOpenProfile(effect.userId)
            is SearchContract.Effect.NavigateToCategory -> onOpenCategory(effect.slug)
            SearchContract.Effect.FollowUpdated -> interactions.relationshipsChanged()
            SearchContract.Effect.FollowFailed -> ToastCenter.error(trNow("toast.networkError"))
        }
    }

    DiscoverScreen(
        state = state,
        onIntent = viewModel::onIntent,
        modifier = modifier,
    )
}

@Deprecated(
    message = "Replaced by DiscoverRoot",
    replaceWith = ReplaceWith("DiscoverRoot(onOpenCategory = {}, onOpenProfile = onProfileClicked)"),
)
@Composable
fun SearchRoot(
    onProfileClicked: (String) -> Unit,
    viewModel: SearchViewModel = koinViewModel(),
) {
    DiscoverRoot(
        onOpenCategory = {},
        onOpenProfile = onProfileClicked,
        viewModel = viewModel,
    )
}

@Composable
private fun DiscoverScreen(
    state: SearchContract.State,
    onIntent: (SearchContract.Intent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val keyboard = LocalSoftwareKeyboardController.current
    val dismissInteraction = remember { MutableInteractionSource() }
    val title = tr("discover.title")

    Column(
        modifier =
            modifier
                .fillMaxSize()
                .background(OnvoColor.systemBackground)
                .clickable(
                    interactionSource = dismissInteraction,
                    indication = null,
                    onClick = { keyboard?.hide() },
                ),
    ) {
        AdaptiveTopBar(
            title = {
                Text(
                    text = title,
                    style = OnvoFont.headline,
                    color = OnvoColor.label,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            colors =
                TopAppBarDefaults.topAppBarColors(
                    containerColor = OnvoColor.systemBackground,
                    titleContentColor = OnvoColor.label,
                ),
            iosTitle = title,
            iosConfiguration = UIKitNavigationBarConfiguration(prefersLargeTitles = true),
        )

        AdaptiveSearchBar(
            query = state.query,
            onQueryChange = { onIntent(SearchContract.Intent.QueryChanged(it)) },
            placeholder = tr("search.placeholder"),
            onSearch = { keyboard?.hide() },
            onCancel = {
                onIntent(SearchContract.Intent.QueryChanged(""))
                keyboard?.hide()
            },
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = OnvoSpacing.lg, vertical = OnvoSpacing.sm),
        )

        if (state.query.trim().isEmpty()) {
            DiscoverHomeList(state = state, onIntent = onIntent)
        } else {
            PeopleSearchResults(state = state, onIntent = onIntent)
        }
    }
}

@Composable
private fun DiscoverHomeList(
    state: SearchContract.State,
    onIntent: (SearchContract.Intent) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = OnvoSpacing.xl),
    ) {
        item(key = "topics_header") {
            DiscoverSectionHeader(title = tr("discover.topics"))
        }
        item(key = "topics_grid") {
            FeaturedCategoriesGrid(
                onOpenCategory = { slug -> onIntent(SearchContract.Intent.CategoryClicked(slug)) },
            )
        }
        when {
            state.suggested.isNotEmpty() -> {
                item(key = "suggested_header") {
                    DiscoverSectionHeader(
                        title = tr("search.suggested"),
                        modifier = Modifier.padding(top = OnvoSpacing.lg),
                    )
                }
                items(state.suggested, key = { "suggested:${it.id}" }) { user ->
                    ControlledFollowableUserRow(
                        user = user,
                        isCurrentUser = user.id == state.currentUserId,
                        isWorking = user.id in state.pendingFollowIds,
                        onOpenProfile = {
                            onIntent(SearchContract.Intent.UserClicked(user.username.ifBlank { user.id }))
                        },
                        onToggleFollow = { onIntent(SearchContract.Intent.FollowToggled(user.id)) },
                    )
                    HorizontalDivider(
                        color = OnvoColor.separator,
                        thickness = 0.5.dp,
                        modifier = Modifier.padding(start = 72.dp),
                    )
                }
            }
            state.suggestedLoading -> {
                item(key = "suggested_loading") {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(vertical = OnvoSpacing.xl),
                        contentAlignment = Alignment.Center,
                    ) {
                        AdaptiveCircularProgressIndicator()
                    }
                }
            }
            state.suggestedError != null -> {
                val suggestedError = state.suggestedError
                item(key = "suggested_error") {
                    ErrorStateView(
                        retry = { onIntent(SearchContract.Intent.LoadSuggested(force = true)) },
                        message = suggestedError?.asString(),
                    )
                }
            }
        }
    }
}

@Composable
private fun PeopleSearchResults(
    state: SearchContract.State,
    onIntent: (SearchContract.Intent) -> Unit,
) {
    when {
        state.isLoading -> {
            Box(
                modifier = Modifier.fillMaxWidth().padding(vertical = OnvoSpacing.xl),
                contentAlignment = Alignment.Center,
            ) {
                AdaptiveCircularProgressIndicator()
            }
        }
        state.error != null -> {
            ErrorStateView(
                retry = { onIntent(SearchContract.Intent.RetrySearch) },
                message = state.error?.asString(),
            )
        }
        state.results.isEmpty() -> {
            EmptyStateView(
                art = EmptyArt.Search,
                title = tr("search.noResults"),
            )
        }
        else -> {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = OnvoSpacing.xl),
            ) {
                items(state.results, key = { "result:${it.id}" }) { user ->
                    ControlledFollowableUserRow(
                        user = user,
                        isCurrentUser = user.id == state.currentUserId,
                        isWorking = user.id in state.pendingFollowIds,
                        onOpenProfile = {
                            onIntent(SearchContract.Intent.UserClicked(user.username.ifBlank { user.id }))
                        },
                        onToggleFollow = { onIntent(SearchContract.Intent.FollowToggled(user.id)) },
                    )
                    HorizontalDivider(
                        color = OnvoColor.separator,
                        thickness = 0.5.dp,
                        modifier = Modifier.padding(start = 72.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun DiscoverSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = title,
        style = OnvoFont.footnote.copy(fontWeight = FontWeight.SemiBold),
        color = OnvoColor.secondaryLabel,
        modifier =
            modifier
                .fillMaxWidth()
                .padding(horizontal = OnvoSpacing.lg, vertical = OnvoSpacing.sm),
    )
}

@Composable
private fun FeaturedCategoriesGrid(
    onOpenCategory: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = 10.dp
    val minTileWidth = 135.dp
    BoxWithConstraints(
        modifier = modifier.fillMaxWidth().padding(horizontal = OnvoSpacing.lg),
    ) {
        val columns = ((maxWidth + spacing) / (minTileWidth + spacing)).toInt().coerceAtLeast(2)
        val rows = PostCategory.featured.chunked(columns)
        Column(verticalArrangement = Arrangement.spacedBy(spacing)) {
            rows.forEach { rowCategories ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing),
                ) {
                    rowCategories.forEach { category ->
                        CategoryTile(
                            category = category,
                            onClick = { onOpenCategory(category.slug) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    repeat(columns - rowCategories.size) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun CategoryTile(
    category: PostCategory,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier =
            modifier
                .heightIn(min = 54.dp)
                .clip(shape)
                .background(OnvoColor.brand.copy(alpha = 0.09f), shape)
                .clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = OnvoSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
    ) {
        Icon(
            imageVector = category.toIcon(),
            contentDescription = null,
            tint = OnvoColor.label,
            modifier = Modifier.size(18.dp),
        )
        Text(
            text = tr("topic.${category.slug}"),
            style = OnvoFont.subheadline.copy(fontWeight = FontWeight.SemiBold),
            color = OnvoColor.label,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun PostCategory.toIcon(): ImageVector =
    when (this) {
        PostCategory.Technology -> Icons.Outlined.Memory
        PostCategory.Business -> Icons.Outlined.ShowChart
        PostCategory.Health -> Icons.Outlined.FavoriteBorder
        PostCategory.Entertainment -> Icons.Outlined.Movie
        PostCategory.Sports -> Icons.Outlined.SportsSoccer
        PostCategory.Food -> Icons.Outlined.Restaurant
        PostCategory.Education -> Icons.Outlined.School
        PostCategory.Science -> Icons.Outlined.Science
        PostCategory.Arts -> Icons.Outlined.Palette
        PostCategory.Travel -> Icons.Outlined.Flight
        PostCategory.Gaming -> Icons.Outlined.SportsEsports
        PostCategory.Lifestyle -> Icons.Outlined.Spa
    }
