package me.onvo.feature.chat

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.imeNestedScroll
import androidx.compose.ui.Modifier

@OptIn(ExperimentalLayoutApi::class)
internal actual fun Modifier.imeFollowsScroll(): Modifier = imeNestedScroll()
