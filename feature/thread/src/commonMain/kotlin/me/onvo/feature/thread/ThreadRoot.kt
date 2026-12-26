package me.onvo.feature.thread

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import me.onvo.core.error.text
import me.onvo.design.controls.LocalToasts
import me.onvo.design.haptics.rememberHaptics
import me.onvo.design.text.uses24HourClock
import me.onvo.domain.people.PeopleRepository
import me.onvo.domain.posts.ReplyTree
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.Route
import me.onvo.navigation.SignInReason
import me.onvo.shared.people.mention.MentionEverybody
import me.onvo.shared.people.mention.MentionState
import me.onvo.shared.people.mention.rememberMentionState
import me.onvo.shared.posts.desk.PostDesk
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

@Composable
internal fun ThreadRoot(route: Route.Thread) {
    val model =
        koinViewModel<ThreadViewModel>(key = "thread/${route.postId}/${route.messageId}") {
            parametersOf(route.postId, route.messageId, route.writes)
        }
    val state by model.state.collectAsStateWithLifecycle()
    val navigator = LocalNavigator.current
    val toasts = LocalToasts.current
    val haptics = rememberHaptics()
    val scope = rememberCoroutineScope()
    val list = rememberLazyListState()
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    var tinted by remember { mutableStateOf<String?>(null) }
    val isAtEnd by remember { derivedStateOf { !list.canScrollForward } }
    val shown by rememberUpdatedState(state)

    suspend fun scrollTo(rowId: String) {
        // The rows have to exist before there is a place to scroll to.
        val index = shown.rows.indexOfFirst { it.id == rowId }
        if (index < 0) return
        val above = list.layoutInfo.totalItemsCount - shown.rows.size - 1
        list.scrollToMiddle(above + index)
    }

    LaunchedEffect(model) {
        model.effects.collect { effect ->
            when (effect) {
                is ThreadEffect.ScrollTo ->
                    scope.launch {
                        delay(80.milliseconds)
                        scrollTo(effect.rowId)
                        if (effect.highlights) {
                            tinted = effect.rowId
                            delay(2.2.seconds)
                            tinted = null
                        }
                    }
                ThreadEffect.OpenKeyboard ->
                    scope.launch {
                        // The keyboard comes up together with the page only after the push has ended.
                        if (!list.isScrollInProgress) delay(120.milliseconds)
                        runCatching { focus.requestFocus() }
                        keyboard?.show()
                    }
                ThreadEffect.Sent -> {
                    haptics.tap()
                    scope.launch {
                        delay(80.milliseconds)
                        shown.rows.lastOrNull { it.row is ReplyTree.Row.Pending }?.let { scrollTo(it.id) }
                    }
                }
                ThreadEffect.Close -> navigator.back()
                is ThreadEffect.RefreshFailed -> toasts.error(effect.error.text())
            }
        }
    }
    LifecycleResumeEffect(model) {
        model.onIntent(ThreadIntent.Appeared(isAtEnd))
        onPauseOrDispose { model.onIntent(ThreadIntent.Left) }
    }
    LaunchedEffect(isAtEnd) { if (isAtEnd && shown.firstNew != null) model.onIntent(ThreadIntent.SawNew) }
    PostDesk {
        ThreadScreen(
            state = state,
            onIntent = { intent ->
                // A guest is asked to sign in first, and answers afterwards.
                if (intent is ThreadIntent.Answer && intent.reply != null || intent == ThreadIntent.Answer(null) && state.me == null) {
                    navigator.asMember(SignInReason.Post) { model.onIntent(intent) }
                } else {
                    model.onIntent(intent)
                }
            },
            onBack = navigator::back,
            onSignIn = { navigator.asMember(SignInReason.Post) {} },
            is24Hour = uses24HourClock(),
            listState = list,
            tinted = tinted,
            mentions = rememberThreadMentions(state),
            focus = focus,
            onShowNew = {
                val first = state.firstNew
                model.onIntent(ThreadIntent.SawNew)
                if (first != null) scope.launch { scrollTo(first) }
            },
        )
    }
}

/** Brings a row into the middle of what is free between the bars. */
private suspend fun LazyListState.scrollToMiddle(index: Int) {
    animateScrollToItem(index)
    val row = layoutInfo.visibleItemsInfo.firstOrNull { it.index == index } ?: return
    val free = layoutInfo.viewportEndOffset - layoutInfo.afterContentPadding
    val target = ((free - row.size) / 2).coerceAtLeast(0)
    if (row.offset != target) animateScrollToItem(index, -target)
}

/** The people of the conversation first, then everybody. */
@Composable
private fun rememberThreadMentions(state: ThreadState): MentionState {
    val people = koinInject<PeopleRepository>()
    val near =
        remember(state.rows, state.post?.author) {
            val writers = state.rows.mapNotNull { (it.row as? ReplyTree.Row.Reply)?.post?.author }
            (listOfNotNull(state.post?.author) + writers).distinctBy { it.id }
        }
    return rememberMentionState(remember(near, state.me?.id) { MentionEverybody(people, near, state.me?.id) })
}
