package me.onvo.presentation.feature.compose

/**
 * Character limits and counter thresholds across all ONVO composers,
 * aligned with the v3 backend validation schemas (`posts.routes.ts`,
 * `messages.schema.ts`, `stories.routes.ts`).
 */
object ComposerLimits {
    const val POST_MAX: Int = 5_000
    const val ANSWER_MAX: Int = 5_000
    const val QUOTE_MAX: Int = 5_000
    const val EDIT_MAX: Int = 5_000
    const val QUESTION_MAX: Int = 5_000
    const val REPLY_MAX: Int = 5_000
    const val STORY_CAPTION_MAX: Int = 300
    const val STORY_COMMENT_MAX: Int = 1_000

    const val CATALOG_QUERY_MIN: Int = 2
    const val CATALOG_QUERY_MAX: Int = 100
    const val CATALOG_DEBOUNCE_MS: Long = 350L

    /** Maximum accepted encoded image upload size in bytes (matching v3 upload permit cap). */
    const val MAX_IMAGE_BYTES: Int = 6 * 1024 * 1024

    /**
     * Show the character counter once the user is within the final 500 characters
     * (or final 20% for shorter limits like story captions), or when over the limit.
     */
    fun shouldShowCounter(length: Int, limit: Int): Boolean {
        if (limit <= 0) return false
        val threshold = (limit - minOf(500, (limit * 0.2f).toInt())).coerceAtLeast(0)
        return length >= threshold
    }

    fun isOverLimit(text: String, limit: Int): Boolean = text.length > limit

    fun remaining(text: String, limit: Int): Int = limit - text.length
}
