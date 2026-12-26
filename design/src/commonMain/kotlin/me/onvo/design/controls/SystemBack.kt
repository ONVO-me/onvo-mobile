package me.onvo.design.controls

import androidx.compose.runtime.Composable

/**
 * The back gesture and button, for things that lie over a screen and for pages inside of one. [onProgress] follows the finger from
 * 0 to 1, and ends with either [onCancel] or [onBack]. The last one in the composition answers first.
 */
@Composable
expect fun SystemBack(
    enabled: Boolean,
    onProgress: (Float) -> Unit = {},
    onCancel: () -> Unit = {},
    onBack: () -> Unit,
)
