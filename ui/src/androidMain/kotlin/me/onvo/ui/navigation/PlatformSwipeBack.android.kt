package me.onvo.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

@Composable
actual fun Modifier.platformEdgeSwipeBack(
    enabled: Boolean,
    onSwipeBack: () -> Unit,
): Modifier = this
