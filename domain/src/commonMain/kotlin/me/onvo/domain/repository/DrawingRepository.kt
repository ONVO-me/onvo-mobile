package me.onvo.domain.repository

import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.domain.feature.drawing.Drawing

interface DrawingRepository {
    /** Uploads the rendered drawing to the CDN; returns the URL. */
    suspend fun upload(drawing: Drawing): AppResult<String, AppError>
}
