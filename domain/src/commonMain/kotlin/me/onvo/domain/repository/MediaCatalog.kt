package me.onvo.domain.repository

import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.domain.feature.feed.PostContent

enum class CatalogKind { Movie, Television, Song }

interface MediaCatalog {
    suspend fun search(kind: CatalogKind, query: String): AppResult<List<PostContent>, AppError>
}
