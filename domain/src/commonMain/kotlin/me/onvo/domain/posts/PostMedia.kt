package me.onvo.domain.posts

import me.onvo.domain.games.GameRef

/** The one thing a post, answer, comment or question carries besides its text. */
sealed interface PostMedia {
    /** An uploaded picture. An empty [url] is a picture the server lost: show that, not an empty card. */
    data class Image(
        val url: String,
        val isAnimated: Boolean = false,
    ) : PostMedia

    data class Video(
        val url: String,
    ) : PostMedia

    /** A sheet from the drawing board. */
    data class Drawing(
        val url: String,
    ) : PostMedia

    /** A game, an invitation or a room. */
    data class Game(
        val ref: GameRef,
    ) : PostMedia

    data class Movie(
        val id: String,
        val title: String,
        val isSeries: Boolean = false,
        val poster: String? = null,
        val backdrop: String? = null,
        val logo: String? = null,
        val overview: String? = null,
        /** 0 to 10. */
        val rating: Double? = null,
        val raters: Int? = null,
        val runtimeMinutes: Int? = null,
        val year: Int? = null,
    ) : PostMedia

    data class Song(
        val id: String,
        val title: String,
        val artist: String? = null,
        val album: String? = null,
        val artwork: String? = null,
        /** Half a minute to listen to. */
        val previewUrl: String? = null,
        /** The song at its service. */
        val url: String? = null,
        val durationMs: Long? = null,
    ) : PostMedia

    /** An attachment this build can not show. */
    data class Unknown(
        val type: String,
    ) : PostMedia
}
