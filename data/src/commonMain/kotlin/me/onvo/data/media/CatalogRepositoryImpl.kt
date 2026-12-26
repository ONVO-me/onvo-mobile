package me.onvo.data.media

import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.data.api.Api
import me.onvo.data.api.JsonRow
import me.onvo.domain.media.CatalogItem
import me.onvo.domain.media.CatalogKind
import me.onvo.domain.media.CatalogRepository

class CatalogRepositoryImpl(
    private val api: Api,
) : CatalogRepository {
    override suspend fun search(
        kind: CatalogKind,
        query: String,
    ): AppResult<List<CatalogItem>, AppError> = when (kind) {
        CatalogKind.Song -> api.list("media/spotify/search", "q" to query) { it.song() }
        else -> api.list("media/movies/search", "q" to query, "kind" to kind.wire) { it.film(kind) }
    }

    override suspend fun item(
        kind: CatalogKind,
        id: String,
    ): AppResult<CatalogItem, AppError> = when (kind) {
        CatalogKind.Song -> api.get("media/spotify/tracks/$id") { it.song() }
        else -> api.get("media/movies/$id", "kind" to kind.wire) { it.film(kind) }
    }
}

internal fun JsonRow.song() = CatalogItem(
    id = id("id") ?: missing("id"),
    title = text("title") ?: missing("title"),
    kind = CatalogKind.Song,
    artist = text("artist"),
    album = text("album"),
    picture = text("image_url"),
    previewUrl = text("preview_url"),
    durationMs = long("duration_ms"),
    url = text("url")?.takeIf { it.startsWith("https://") },
)

internal fun JsonRow.film(kind: CatalogKind) = CatalogItem(
    id = id("id") ?: missing("id"),
    title = text("title") ?: missing("title"),
    kind = CatalogKind.entries.firstOrNull { it.wire == string("kind") } ?: kind,
    year = int("year"),
    overview = text("overview"),
    picture = text("poster_url"),
)
