package me.onvo.feature.compose.parts

import androidx.compose.runtime.Composable

/** Answers the way back before the sheet around it does, to ask about unsaved work. */
@Composable
internal expect fun BackHandler(
    enabled: Boolean = true,
    onBack: () -> Unit,
)
