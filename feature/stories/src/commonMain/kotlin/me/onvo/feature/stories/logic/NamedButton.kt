package me.onvo.feature.stories.logic

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import me.onvo.design.controls.pressable
import me.onvo.design.haptics.Haptic

/**
 * A button that says something else than what it shows.
 *
 * @param action what a double tap does, for TalkBack.
 */
@Composable
internal fun Modifier.namedButton(
    name: String,
    action: String? = null,
    enabled: Boolean = true,
    haptic: Haptic? = null,
    scale: Float = 0.96f,
    onClick: () -> Unit,
): Modifier = pressable(onClick, label = action, enabled = enabled, haptic = haptic, scale = scale).semantics { contentDescription = name }
