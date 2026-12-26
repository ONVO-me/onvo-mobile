package me.onvo.play.session

/** How much a page may ask for. All times are in milliseconds. */
internal class PageLimits {
    /** Counts per second. The count starts over once a second has passed. */
    private class Window(
        private val limit: Int,
    ) {
        private var start = Double.NEGATIVE_INFINITY
        private var count = 0

        fun take(now: Double): Boolean {
            if (now - start >= 1000) {
                start = now
                count = 0
            }
            count += 1
            return count <= limit
        }
    }

    private val commands = Window(limit = 48)
    private val storage = Window(limit = 12)
    private var openStorage = 0
    private var motion = MotionBurst
    private var lastMotion = 0.0
    private var lastPositions = Double.NEGATIVE_INFINITY

    fun takeCommand(now: Double): Boolean = commands.take(now)

    /** At most four at a time. Every `true` needs one [endStorage]. */
    fun beginStorage(now: Double): Boolean {
        if (!storage.take(now) || openStorage >= 4) return false
        openStorage += 1
        return true
    }

    fun endStorage() {
        openStorage -= 1
    }

    /**
     * Spreads the burst of a renderer over the second, so that movement is not lost once the first
     * frames of a second used it up.
     */
    fun takeMotion(now: Double): Boolean {
        motion = minOf(MotionBurst, motion + (now - lastMotion) * MotionPerMillisecond)
        lastMotion = now
        if (motion < 1) return false
        motion -= 1
        return true
    }

    fun takePositions(now: Double): Boolean {
        if (now - lastPositions < 80) return false
        lastPositions = now
        return true
    }

    private companion object {
        const val MotionBurst = 4.0
        const val MotionPerMillisecond = 0.03
    }
}
