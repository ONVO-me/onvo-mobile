package me.onvo.design.controls

import androidx.compose.runtime.Composable

/** The desktop has no back gesture. */
@Composable
actual fun SystemBack(
    enabled: Boolean,
    onProgress: (Float) -> Unit,
    onCancel: () -> Unit,
    onBack: () -> Unit,
) = Unit
