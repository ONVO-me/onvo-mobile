package me.onvo.play.contract

/** What the engine needs to know about a published game or a private build. */
data class PlayGame(
    val id: String,
    val version: Int? = null,
    /** SHA-256 of the bundle, in lowercase hex. The bytes are checked before every run. */
    val sha256: String? = null,
    /** The published files on the edge. Only the inert bundle is read from it. */
    val pageURL: String? = null,
    val title: String,
    val online: Boolean = false,
    val allowsGuests: Boolean = true,
    val pointerLock: Boolean = false,
    val layout: Layout = Layout.Immersive,
    val orientation: Orientation = Orientation.Any,
    /** A new room starts from the player's own solo save. */
    val roomStartsFromSolo: Boolean = false,
    /** A private preview or play link: device saves only, no plays, no release updates. */
    val isPreview: Boolean = false,
) {
    enum class Layout(
        val wire: String,
    ) {
        Immersive("immersive"),
        Standard("standard"),
        Portrait("portrait"),
        Minimal("minimal"),
        ;

        companion object {
            fun of(wire: String?): Layout? = entries.firstOrNull { it.wire == wire }
        }
    }

    enum class Orientation(
        val wire: String,
    ) {
        Any("any"),
        Portrait("portrait"),
        Landscape("landscape"),
        ;

        companion object {
            fun of(wire: String?): Orientation? = entries.firstOrNull { it.wire == wire }
        }
    }
}
