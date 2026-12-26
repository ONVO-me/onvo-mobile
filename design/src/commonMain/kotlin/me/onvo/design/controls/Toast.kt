package me.onvo.design.controls

import androidx.compose.runtime.Immutable
import me.onvo.design.icons.OnvoIcon

/** A short message that slides in at the top and leaves by itself. */
@Immutable
data class Toast(
    val title: String,
    val detail: String? = null,
    val icon: OnvoIcon? = null,
    val style: Style = Style.Info,
    val action: Action? = null,
    val progress: Progress? = null,
    val id: Long = 0,
) {
    enum class Style { Error, Success, Info }

    @Immutable
    data class Action(
        val title: String,
        val perform: () -> Unit,
    )

    /** Work that goes on, such as an upload. The message stays until it is replaced or dismissed. */
    @Immutable
    data class Progress(
        /** From 0 to 1, or null when nobody knows. */
        val fraction: Float?,
    )

    internal fun saysTheSameAs(other: Toast): Boolean = title == other.title && detail == other.detail && style == other.style
}
