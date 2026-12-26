package me.onvo.core.format

/** Numbers that only games have. */
object GameFormat {
    /** "1–8", or "2" when the range is a single number. */
    fun players(
        min: Int,
        capacity: Int,
    ): String = if (min == capacity) "$capacity" else OnvoFormat.leftToRight("$min–$capacity")

    /**
     * How much of the stars is filled, from 0 to 1. Uses the same rounding as the printed
     * average, so the two never disagree.
     */
    fun starFill(
        average: Double?,
        stars: Int = 5,
    ): Float = (OnvoFormat.tenths(average ?: 0.0) / 10f / stars).coerceIn(0f, 1f)
}
