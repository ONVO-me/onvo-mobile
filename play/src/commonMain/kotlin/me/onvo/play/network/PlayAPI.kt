package me.onvo.play.network

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import me.onvo.play.contract.PlayError
import me.onvo.play.json.JSONSlices
import me.onvo.play.json.JSONValue
import me.onvo.play.json.RawJSON

/** Calls to the play service and what its answers mean. */
class PlayAPI(
    val endpoint: PlayEndpoint,
    val transport: PlayTransport,
) {
    /**
     * Sends one request, once, and returns the `data` of the answer as it was written.
     * @param guest shows the service who the guest is, for a request that asks for a guest grant.
     */
    suspend fun call(
        url: String,
        method: String? = null,
        body: RawJSON? = null,
        grant: String? = null,
        guest: GuestPass? = null,
    ): RawJSON {
        val headers =
            buildMap {
                put("Accept", "application/json")
                if (grant != null) put("Authorization", "Bearer $grant")
                if (body != null) put("Content-Type", "application/json")
            }
        val request = HTTPRequest(url, method ?: if (body == null) "GET" else "POST", headers, body?.text)
        if (guest == null) return data(transport.send(request))
        val response =
            guest.present { cookie ->
                val shown = if (cookie == null) request else request.copy(headers = headers + ("Cookie" to cookie))
                transport.send(shown).let { GuestPass.Answer(it, it.setCookie) }
            }
        return data(response)
    }

    suspend fun play(
        path: String,
        method: String? = null,
        body: RawJSON? = null,
        grant: String,
    ): RawJSON = call(endpoint.play(path), method, body, grant)

    private fun data(response: HTTPResponse): RawJSON {
        val isSuccess = response.status in 200..299
        if (!isSuccess && response.status < 400) throw PlayError.serviceUnavailable
        // Something on the way can answer with an HTML page, even with status 200. The outcome of
        // the request is unknown then, so it is never sent again from here.
        val answer =
            JSONSlices.orNull(response.body)
                ?: throw PlayError("service_unavailable", status = response.status.takeUnless { isSuccess })
        if (isSuccess) return answer["data"] ?: throw PlayError.serviceUnavailable
        throw refusal(answer.value("error"), response.status)
    }

    private fun refusal(
        error: JSONValue?,
        status: Int,
    ): PlayError {
        val code = error?.get("code")?.string ?: "request_failed"
        val details = error?.get("details")
        val isQueued = code == "room_queued"
        val hasDelay = isQueued || code == "connection_capacity" || (code == "rate_limited" && status == 429)
        return PlayError(
            code,
            status = status,
            retryAfter = if (hasDelay) durationOfMilliseconds(details?.get("retryAfterMs")?.double) else null,
            queuePosition = if (isQueued) details?.get("position")?.int else null,
        )
    }
}

/** How the models of the play service are written. */
val PlayCoding =
    Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        encodeDefaults = true
    }

/** An answer in another form than the protocol describes counts as a broken service. */
inline fun <reified Value> RawJSON.decoded(): Value = try {
    PlayCoding.decodeFromString<Value>(text)
} catch (_: SerializationException) {
    throw PlayError.serviceUnavailable
} catch (_: IllegalArgumentException) {
    throw PlayError.serviceUnavailable
}

inline fun <reified Value> rawJSON(value: Value): RawJSON = RawJSON.trusted(PlayCoding.encodeToString(value))
