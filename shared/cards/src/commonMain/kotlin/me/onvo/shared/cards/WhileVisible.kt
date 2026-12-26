package me.onvo.shared.cards

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import me.onvo.domain.play.PlayStage

/** How often rooms on screen are read again. */
val RoomPace: Duration = 8.seconds

/**
 * Repeats [work] while this is on screen, the app is in front and no game covers it. It starts at
 * once, and again when [key] changes.
 */
@Composable
fun WhileVisible(
    every: Duration,
    key: Any? = null,
    work: suspend () -> Unit,
) {
    val current by rememberUpdatedState(work)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val stage = cardServices()?.play?.stage
    LaunchedEffect(key, every, lifecycle, stage) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            val isCovered = stage?.map { it == PlayStage.FullScreen }?.distinctUntilChanged() ?: flowOf(false)
            isCovered.collectLatest { covered ->
                while (!covered) {
                    current()
                    delay(every)
                }
            }
        }
    }
}
