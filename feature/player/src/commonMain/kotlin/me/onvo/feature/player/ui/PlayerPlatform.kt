package me.onvo.feature.player.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** A drag that starts here moves the control. The back gesture stays away from it. */
internal expect fun Modifier.withoutEdgeGestures(): Modifier

/** TalkBack explores the screen by touch, so nothing may hide or move by itself. */
@Composable
internal expect fun rememberScreenReader(): Boolean

@Composable
internal expect fun rememberIs24Hour(): Boolean
