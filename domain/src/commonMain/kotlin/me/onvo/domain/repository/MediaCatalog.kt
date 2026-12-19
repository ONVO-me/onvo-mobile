package me.onvo.domain.repository

import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.domain.feature.feed.PostContent

enum class CatalogKind { Movie, Television, Song }

/** Search result item from Spotify/TMDB catalog search; serialized as a wire `MediaReference` on publish. */
data class CatalogItem(
    val id: String,
    val title: String,
    val subtitle: String? = null,
    val artworkUrl: String? = null,
    val kind: CatalogKind,
    val url: String? = null,
)

interface MediaCatalog {
    suspend fun search(kind: CatalogKind, query: String): AppResult<List<PostContent>, AppError>

    suspend fun searchCatalog(kind: CatalogKind, query: String): AppResult<List<CatalogItem>, AppError> =
        AppResult.success(emptyList())
}
