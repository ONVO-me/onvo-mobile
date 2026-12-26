package me.onvo.shared.tools.compose

import androidx.compose.runtime.Immutable

/** How much text still fits. Lengths are UTF-16 units, as the server counts them. */
@Immutable
sealed interface TextSpace {
    data object Plenty : TextSpace

    data class Left(
        val count: Int,
    ) : TextSpace

    /** Nothing is cut: the person sees what to shorten. */
    data class Over(
        val count: Int,
    ) : TextSpace

    companion object {
        /** The counter stays away until it matters. */
        const val WARNS_AT = 120

        fun of(
            text: String,
            limit: Int,
            warnsAt: Int = WARNS_AT,
        ): TextSpace {
            val left = limit - text.trim().length
            return when {
                left < 0 -> Over(-left)
                left <= warnsAt -> Left(left)
                else -> Plenty
            }
        }
    }
}
