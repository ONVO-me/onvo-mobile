package me.onvo.design.components

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut

/** One small thing takes the place of another. The size follows at once, so nothing beside it slides. */
internal val fadeSwap: ContentTransform
    get() =
        ContentTransform(
            targetContentEnter = fadeIn(tween(180)),
            initialContentExit = fadeOut(tween(90)),
            sizeTransform = SizeTransform(clip = false) { _, _ -> snap() },
        )
