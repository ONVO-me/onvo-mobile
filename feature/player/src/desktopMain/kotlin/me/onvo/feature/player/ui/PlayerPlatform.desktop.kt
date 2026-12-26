package me.onvo.feature.player.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

internal actual fun Modifier.withoutEdgeGestures(): Modifier = this

@Composable
internal actual fun rememberScreenReader(): Boolean = false

@Composable
internal actual fun rememberIs24Hour(): Boolean = false
