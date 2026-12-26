package me.onvo.data.rooms

import io.ktor.client.HttpClient
import io.ktor.client.request.header
import io.ktor.client.request.request
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import kotlinx.collections.immutable.PersistentMap
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.json.JsonObject
import me.onvo.core.error.AppError
import me.onvo.core.error.status
import me.onvo.core.result.AppResult
import me.onvo.data.api.Api
import me.onvo.data.api.ApiJson
import me.onvo.data.api.ApiRequest
import me.onvo.data.api.Auth
import me.onvo.data.api.JsonRow
import me.onvo.data.api.describe
import me.onvo.data.api.jsonBody
import me.onvo.data.games.Shared
import me.onvo.data.http.toAppError
import me.onvo.data.http.toAppErrorOrNull
import me.onvo.domain.rooms.RoomDetails

/**
 * Asks the room service about one room, also a private one that no list shows.
 *
 * The service wants a grant for the game instead of the login of the member. The grant only
 * travels in the header of these requests and is kept in memory.
 */
internal class RoomDoor(
    private val api: Api,
    private val http: HttpClient,
    scope: CoroutineScope,
) {
    private data class Key(
        val game: String,
        val version: Int,
        val member: String?,
    )

    private val requests = Shared<Key, String>(scope)
    private val grants = MutableStateFlow<PersistentMap<Key, String>>(persistentMapOf())

    suspend fun look(
        game: String,
        version: Int,
        room: String,
        member: String?,
    ): AppResult<RoomDetails, AppError> {
        val key = Key(game, version, member)
        val first = ask(key, room)
        if (first !is AppResult.Failure || first.error.status != 401) return first
        // The grant is over. The service checks it before anything else, so asking again is safe.
        grants.update { it.remove(key) }
        return ask(key, room)
    }

    suspend fun clear() {
        requests.clear()
        grants.value = persistentMapOf()
    }

    private suspend fun ask(
        key: Key,
        room: String,
    ): AppResult<RoomDetails, AppError> = when (val grant = grant(key)) {
        is AppResult.Success -> info(key.game, room, grant.value)
        is AppResult.Failure -> grant
    }

    private suspend fun grant(key: Key): AppResult<String, AppError> {
        grants.value[key]?.let { return AppResult.success(it) }
        return requests.run(key) {
            val release = jsonBody("version" to key.version)
            val answer =
                if (key.member != null) {
                    api.post("play/${key.game}/account", release) { it.text("token") }
                } else {
                    api.post("play/${key.game}/guest", release, auth = Auth.None) { it.text("token") }
                }
            if (answer is AppResult.Success) grants.update { it.put(key, answer.value) }
            answer
        }
    }

    private suspend fun info(
        game: String,
        room: String,
        grant: String,
    ): AppResult<RoomDetails, AppError> = try {
        val question = ApiRequest(HttpMethod.Post, "play/$game/rooms/$room/info", body = jsonBody(), auth = Auth.None)
        val response =
            http.request {
                describe(question)
                header(HttpHeaders.Authorization, "Bearer $grant")
            }
        val body = response.bodyAsText()
        val error = response.toAppErrorOrNull(body)
        if (error != null) AppResult.failure(error) else read(body)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (problem: Exception) {
        AppResult.failure(problem.toAppError())
    }

    private fun read(body: String): AppResult<RoomDetails, AppError> = try {
        val data = (ApiJson.parseToJsonElement(body) as? JsonObject)?.get("data") as? JsonObject
        if (data == null) AppResult.failure(AppError.Network.Serialization()) else AppResult.success(JsonRow(data).roomDetails())
    } catch (problem: IllegalArgumentException) {
        AppResult.failure(AppError.Network.Serialization(problem))
    }
}
