package me.onvo.data.repository

import io.ktor.client.HttpClient
import io.ktor.http.encodeURLParameter
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import me.onvo.core.result.map
import me.onvo.domain.feature.feed.PostContent
import me.onvo.domain.repository.CatalogKind
import me.onvo.domain.repository.MediaCatalog

class MediaCatalogImpl(private val client: HttpClient) : MediaCatalog {
    override suspend fun search(kind: CatalogKind, query: String) = client.v3<List<JsonObject>>(
        when (kind) {
            CatalogKind.Movie -> "media/movies/search?kind=movie&q="
            CatalogKind.Television -> "media/movies/search?kind=tv&q="
            CatalogKind.Song -> "media/spotify/search?q="
        } + query.trim().encodeURLParameter()
    ).map { rows ->
        val type = if (kind == CatalogKind.Song) "song" else "movie"
        rows.filter { !(it["title"] as? JsonPrimitive)?.contentOrNull.isNullOrBlank() }.mapNotNull { item ->
            val content = buildPostContent(null, type, item)
            content.takeIf { it is PostContent.Music || it is PostContent.Movie }
        }
    }
}
