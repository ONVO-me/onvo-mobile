package me.onvo.design.motion

import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import me.onvo.design.theme.LocalReduceMotion
import me.onvo.design.theme.OnvoMotion

/**
 * The small jump of a like, a save or a star when [isOn] turns on. Nothing moves when it turns
 * off, when the element first appears, or when the system asks for less movement.
 */
@Composable
fun Modifier.pop(isOn: Boolean): Modifier {
    val scale = remember { Animatable(1f) }
    var last by remember { mutableStateOf(isOn) }
    val isReduced = LocalReduceMotion.current
    LaunchedEffect(isOn) {
        val turnedOn = isOn && !last
        last = isOn
        if (turnedOn && !isReduced) {
            scale.snapTo(0.72f)
            scale.animateTo(1f, OnvoMotion.pop())
        } else {
            scale.snapTo(1f)
        }
    }
    return graphicsLayer {
        scaleX = scale.value
        scaleY = scale.value
    }
}
