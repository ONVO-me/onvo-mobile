package me.onvo.domain.media

import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult

/** The three lists people can attach something from. */
enum class CatalogKind(
    val wire: String,
) {
    Movie("movie"),
    Tv("tv"),
    Song("song"),
}

/** What a publish request says about a film, a series or a song. The server looks the rest up itself. */
data class MediaReference(
    val type: String,
    val id: String,
    /** "movie" or "tv". Songs have none. */
    val kind: String? = null,
)

/** A film, a series or a song, as the server found it. */
data class CatalogItem(
    val id: String,
    val title: String,
    val kind: CatalogKind,
    val artist: String? = null,
    val album: String? = null,
    val year: Int? = null,
    val overview: String? = null,
    /** The poster of a film or series, the cover of a song. */
    val picture: String? = null,
    /** Half a minute of the song. Many songs have none. */
    val previewUrl: String? = null,
    val durationMs: Long? = null,
    /** The page of the song at the music service. */
    val url: String? = null,
) {
    val subtitle: String? get() = artist ?: year?.toString()

    val pick: CatalogPick get() = CatalogPick(id, title, subtitle, picture, kind)
}

/** The film, show or song somebody picked, small enough to keep in a draft. */
data class CatalogPick(
    val id: String,
    val title: String,
    val subtitle: String?,
    val picture: String?,
    val kind: CatalogKind,
) {
    val reference: MediaReference
        get() = if (kind == CatalogKind.Song) MediaReference("song", id) else MediaReference("movie", id, kind.wire)
}

/** Films, series and songs to attach to a post or to listen to. */
interface CatalogRepository {
    /** Needs two characters. Fails with 503 when the server has no access to the catalogue. */
    suspend fun search(
        kind: CatalogKind,
        query: String,
    ): AppResult<List<CatalogItem>, AppError>

    suspend fun item(
        kind: CatalogKind,
        id: String,
    ): AppResult<CatalogItem, AppError>
}
