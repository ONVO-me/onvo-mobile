package me.onvo.ui.feature.search

import androidx.compose.runtime.staticCompositionLocalOf
import org.jetbrains.compose.resources.DrawableResource

@Deprecated("Legacy RN search icon bridge; DiscoverRoot uses Nativra AdaptiveSearchBar.")
data class SearchIcons(
    val magnifier: DrawableResource,
)

@Deprecated("Legacy RN search icon bridge; DiscoverRoot uses Nativra AdaptiveSearchBar.")
val LocalSearchIcons = staticCompositionLocalOf<SearchIcons?> { null }
