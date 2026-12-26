package me.onvo.data.account

import io.ktor.client.HttpClient
import io.ktor.client.request.header
import io.ktor.client.request.request
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.data.api.ApiJson
import me.onvo.data.api.ApiRequest
import me.onvo.data.api.Auth
import me.onvo.data.api.JsonRow
import me.onvo.data.api.describe
import me.onvo.data.http.toAppError
import me.onvo.data.http.toAppErrorOrNull

/**
 * Calls with a login that is not the one of this device: one that a provider just vouched for, or
 * one that has just ended here. They never renew a token and never touch the saved login.
 */
internal class BorrowedLogin(
    private val http: HttpClient,
) {
    suspend fun <T : Any> call(
        token: String?,
        method: HttpMethod,
        path: String,
        body: JsonElement? = null,
        read: (JsonRow) -> T,
    ): AppResult<T, AppError> = try {
        val response =
            http.request {
                describe(ApiRequest(method, path, body = body, auth = Auth.None))
                if (token != null) header(HttpHeaders.Authorization, "Bearer $token")
            }
        val text = response.bodyAsText()
        val error = response.toAppErrorOrNull(text)
        if (error != null) AppResult.failure(error) else AppResult.success(read(JsonRow(data(text))))
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (problem: Exception) {
        AppResult.failure(if (problem is IllegalArgumentException) AppError.Network.Serialization(problem) else problem.toAppError())
    }

    private fun data(text: String): JsonObject {
        if (text.isBlank()) return JsonObject(emptyMap())
        return (ApiJson.parseToJsonElement(text) as? JsonObject)?.get("data") as? JsonObject ?: JsonObject(emptyMap())
    }
}
