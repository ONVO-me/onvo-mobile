package me.onvo.design.controls

import androidx.compose.runtime.Immutable
import me.onvo.design.icons.OnvoIcon

/** One line of a menu or of an [ActionSheet]. */
@Immutable
data class MenuEntry(
    val title: String,
    val icon: OnvoIcon? = null,
    val isDestructive: Boolean = false,
    /** Shows a check. Null for commands, which are neither on nor off. */
    val isChecked: Boolean? = null,
    val isEnabled: Boolean = true,
    /** Draws a line above, to set groups apart. */
    val startsSection: Boolean = false,
    /** A quiet second line. */
    val detail: String? = null,
    val onClick: () -> Unit,
)
