package me.onvo.design.controls

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import me.onvo.design.theme.OnvoMotion

/** Fades something in and out without moving anything else. */
@Composable
internal fun Fade(
    isVisible: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.(AnimatedVisibilityScope) -> Unit,
) {
    AnimatedVisibility(isVisible, modifier, enter = fadeIn(OnvoMotion.fade()), exit = fadeOut(OnvoMotion.fade())) {
        Box { content(this@AnimatedVisibility) }
    }
}
