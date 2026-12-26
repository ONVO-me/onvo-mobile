package me.onvo.feature.share

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.coroutines.flow.Flow

/** Hands every effect of a view model to the newest [onEffect]. */
@Composable
internal fun <T> CollectEffects(
    effects: Flow<T>,
    onEffect: suspend (T) -> Unit,
) {
    val latest by rememberUpdatedState(onEffect)
    LaunchedEffect(effects) { effects.collect { latest(it) } }
}
