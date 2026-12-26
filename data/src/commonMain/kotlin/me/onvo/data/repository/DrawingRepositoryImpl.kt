package me.onvo.data.repository

import io.ktor.client.HttpClient
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.data.config.BaseUrlProvider
import me.onvo.domain.feature.drawing.Drawing
import me.onvo.domain.repository.DrawingRepository

class DrawingRepositoryImpl(
    private val http: HttpClient,
    @Suppress("unused") private val baseUrlProvider: BaseUrlProvider,
) : DrawingRepository {
    override suspend fun upload(drawing: Drawing): AppResult<String, AppError> {
        val png = drawing.renderedPng ?: return AppResult.failure(AppError.Network.ClientError(422, "Render the drawing as PNG first"))
        return when (val result = uploadPngMedia(http, png, true)) {
            is AppResult.Success -> AppResult.success(result.value.mediaUrl)
            is AppResult.Failure -> result
        }
    }
}
