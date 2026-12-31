package me.onvo.core.stories

/**
 * Custom story ring for ONVO Plus members (`PUT /v3/settings/story-ring`).
 * Wire format on `preferences.story_ring` and `author.story_ring` is `"<pattern>/<paint>"`
 * (null/absent means [Standard], i.e. `wave/photo`).
 */
data class RingStyle(
    val pattern: Pattern = Pattern.Wave,
    val paint: Paint = Paint.Photo,
) {
    /** Wire format stored on server (`null` when standard `wave/photo`). */
    val wireText: String? get() = if (this == Standard) null else "${pattern.wire}/${paint.wire}"

    enum class Pattern(
        val wire: String,
    ) {
        Wave("wave"),
        Round("round"),
        Double("double"),
        Dash("dash"),
        Beads("beads"),
        Hearts("hearts"),
        Stars("stars"),
        Bloom("bloom"),
        Burst("burst"),
        Pixel("pixel"),
        Orbit("orbit"),
        Twist("twist"),
        Comet("comet"),
        Laurel("laurel"),
        ;

        companion object {
            fun of(wire: String?): Pattern = entries.firstOrNull { it.wire == wire } ?: Wave
        }
    }

    enum class Paint(
        val wire: String,
    ) {
        Photo("photo"),
        Badge("badge"),
        Sunset("sunset"),
        Candy("candy"),
        Ocean("ocean"),
        Leaf("leaf"),
        Gold("gold"),
        Rose("rose"),
        Grape("grape"),
        Lava("lava"),
        Rainbow("rainbow"),
        Ink("ink"),
        ;

        companion object {
            fun of(wire: String?): Paint = entries.firstOrNull { it.wire == wire } ?: Photo
        }
    }

    companion object {
        val Standard = RingStyle(Pattern.Wave, Paint.Photo)

        fun parse(raw: String?): RingStyle {
            val cleaned = raw?.trim().orEmpty()
            if (cleaned.isEmpty()) return Standard
            val slash = cleaned.indexOf('/')
            if (slash < 0) return RingStyle(Pattern.of(cleaned), Paint.Photo)
            return RingStyle(
                pattern = Pattern.of(cleaned.substring(0, slash)),
                paint = Paint.of(cleaned.substring(slash + 1)),
            )
        }
    }
}
