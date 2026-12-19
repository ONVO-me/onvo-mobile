package me.onvo.data.repository

import io.ktor.client.HttpClient
import io.ktor.http.encodeURLParameter
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.core.result.map
import me.onvo.domain.feature.feed.PostContent
import me.onvo.domain.repository.CatalogItem
import me.onvo.domain.repository.CatalogKind
import me.onvo.domain.repository.MediaCatalog

class MediaCatalogImpl(private val client: HttpClient) : MediaCatalog {
    override suspend fun search(kind: CatalogKind, query: String): AppResult<List<PostContent>, AppError> =
        client.v3<List<JsonObject>>(searchPath(kind, query)).map { rows ->
            val type = if (kind == CatalogKind.Song) "song" else "movie"
            rows.filter { !(it["title"] as? JsonPrimitive)?.contentOrNull.isNullOrBlank() }.mapNotNull { item ->
                val content = buildPostContent(null, type, item)
                content.takeIf { it is PostContent.Music || it is PostContent.Movie }
            }
        }

    override suspend fun searchCatalog(kind: CatalogKind, query: String): AppResult<List<CatalogItem>, AppError> {
        val q = query.trim()
        if (q.isEmpty()) return AppResult.success(emptyList())
        return client.v3<List<JsonObject>>(searchPath(kind, q)).map { rows ->
            rows.mapNotNull { item ->
                val id = (item["id"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val title = (item["title"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val artist = (item["artist"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
                val year = (item["year"] as? JsonPrimitive)?.intOrNull?.toString()
                val subtitle = artist ?: year
                val artworkUrl =
                    (item["image_url"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
                        ?: (item["poster_url"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
                val rawKind = (item["kind"] as? JsonPrimitive)?.contentOrNull?.lowercase()
                val resolvedKind =
                    when {
                        kind == CatalogKind.Song -> CatalogKind.Song
                        rawKind == "tv" || rawKind == "series" -> CatalogKind.Television
                        rawKind == "movie" -> CatalogKind.Movie
                        else -> kind
                    }
                val url =
                    (item["url"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
                        ?: (item["spotify_url"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
                CatalogItem(
                    id = id,
                    title = title,
                    subtitle = subtitle,
                    artworkUrl = artworkUrl,
                    kind = resolvedKind,
                    url = url,
                )
            }
        }
    }

    private fun searchPath(kind: CatalogKind, query: String): String =
        when (kind) {
            CatalogKind.Movie -> "media/movies/search?kind=movie&q="
            CatalogKind.Television -> "media/movies/search?kind=tv&q="
            CatalogKind.Song -> "media/spotify/search?q="
        } + query.trim().encodeURLParameter()
}
