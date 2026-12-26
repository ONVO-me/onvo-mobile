package me.onvo.shared.posts.media

/**
 * The shapes of pictures that were loaded in this session. A post does not say how large its
 * picture is, and rows must not jump, so a new one stands in a 4:3 frame until it is seen again.
 */
object PhotoShapes {
    /** Width by height as far as a feed allows it. */
    val limits = 4f / 5f..2f
    const val UNKNOWN = 4f / 3f
    private const val MOST = 2_000

    private val known = LinkedHashMap<String, Float>()

    fun of(url: String): Float? = known[url]

    /** Returns the shape it learned, or null for a picture without a size. */
    fun learn(
        url: String,
        width: Int,
        height: Int,
    ): Float? {
        if (width <= 0 || height <= 0) return null
        val shape = (width.toFloat() / height).coerceIn(limits)
        if (known.size >= MOST) known.remove(known.keys.first())
        known[url] = shape
        return shape
    }
}
