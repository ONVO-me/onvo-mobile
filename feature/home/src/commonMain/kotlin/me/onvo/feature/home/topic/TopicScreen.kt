package me.onvo.feature.home.topic

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.collections.immutable.toImmutableList
import me.onvo.core.error.text
import me.onvo.design.components.ChipBar
import me.onvo.design.components.Choice
import me.onvo.design.components.EmptyArt
import me.onvo.design.components.EmptyState
import me.onvo.design.components.PullToRefresh
import me.onvo.design.controls.LocalToasts
import me.onvo.design.controls.OnvoPage
import me.onvo.design.controls.OnvoTopBar
import me.onvo.design.controls.rememberTopBarState
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.posts.Category
import me.onvo.navigation.LocalNavigator
import me.onvo.shared.posts.list.PostList
import me.onvo.shared.posts.list.PostListEvents
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

@Composable
internal fun TopicRoot(slug: String) {
    val model = koinViewModel<TopicViewModel>(key = "topic/$slug") { parametersOf(slug) }
    val state by model.state.collectAsStateWithLifecycle()
    val navigator = LocalNavigator.current
    val toasts = LocalToasts.current
    val list = rememberLazyListState()
    LaunchedEffect(model) {
        model.effects.collect { effect ->
            when (effect) {
                TopicEffect.ScrollToTop -> list.scrollToItem(0)
                is TopicEffect.RefreshFailed -> toasts.error(effect.error.text())
            }
        }
    }
    TopicScreen(state, model::onIntent, navigator::back, model.list.events, list)
}

/** The newest posts about one topic, with the way to the others above them. */
@Composable
internal fun TopicScreen(
    state: TopicState,
    onIntent: (TopicIntent) -> Unit,
    onBack: () -> Unit,
    events: PostListEvents = PostListEvents(),
    list: LazyListState = rememberLazyListState(),
) {
    val topic = state.topic
    val shown by animateFloatAsState(if (state.isChanging) 0.4f else 1f, OnvoTheme.motion.fade(), label = "changing")
    OnvoPage(
        topBar = {
            Column {
                OnvoTopBar(topic?.title() ?: tr("discover.title"), onBack = onBack, state = rememberTopBarState(list))
            }
        },
    ) { padding ->
        PullToRefresh(state.isRefreshing, { onIntent(TopicIntent.Refresh) }, topInset = padding.calculateTopPadding()) {
            PostList(
                state = state.posts,
                events = events,
                modifier = Modifier.graphicsLayer { alpha = shown },
                listState = list,
                contentPadding = padding,
                header = {
                    item(key = "topics", contentType = "topics") {
                        ChipBar(
                            selection = topic,
                            choices = state.topics.map { Choice<Category?>(it, it.title(), it.icon) }.toImmutableList(),
                            onSelect = { chosen -> chosen?.let { onIntent(TopicIntent.Choose(it)) } },
                            label = tr("discover.topics"),
                        )
                    }
                },
                empty = { EmptyState(tr("discover.empty"), icon = topic?.icon, art = if (topic == null) EmptyArt.Search else null) },
            )
        }
    }
}

@Composable
internal fun Category.title(): String = tr("topic.$slug")

internal val Category.icon: OnvoIcon
    get() =
        when (this) {
            Category.Gaming -> OnvoIcon.Games
            Category.Technology -> OnvoIcon.Computer
            Category.BusinessFinance -> OnvoIcon.TrendUp
            Category.Health -> OnvoIcon.Heart
            Category.Entertainment -> OnvoIcon.Film
            Category.Sports -> OnvoIcon.Trophy
            Category.Food -> OnvoIcon.Flame
            Category.Education -> OnvoIcon.Book
            Category.Science -> OnvoIcon.Rocket
            Category.ArtsDesign -> OnvoIcon.Palette
            Category.Travel -> OnvoIcon.Globe
            Category.Lifestyle -> OnvoIcon.Sun
        }
