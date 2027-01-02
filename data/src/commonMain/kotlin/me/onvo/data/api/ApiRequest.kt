package me.onvo.data.api

import io.ktor.http.HttpMethod
import kotlinx.serialization.json.JsonElement

/** Whose identity a route wants. */
enum class Auth {
    /** Public. Never sends a token and never refreshes one. */
    None,

    /**
     * The signed-in member. Signed out it sends no token, so it is also right for everything that
     * guests can read: the server answers some of those routes with an error when a guest token
     * comes along.
     */
    User,

    /** The member, otherwise the guest of this device. Only where the server wants to know the guest. */
    AnonOrUser,
}

/**
 * One call. [path] stands below `/v3/` and is plain text: each part of it is encoded on the way.
 * Query values that are null are left out.
 */
class ApiRequest(
    val method: HttpMethod,
    val path: String,
    query: List<Pair<String, Any?>> = emptyList(),
    val body: JsonElement? = null,
    val rawBody: String? = null,
    val auth: Auth = Auth.User,
    /**
     * Keeps the last good answer for this account. Without a connection it is served instead of an
     * error. Only for GET.
     */
    val isCached: Boolean = false,
    /** The server may work on it for up to two minutes. */
    val isSlow: Boolean = false,
    /** Doing it twice changes nothing, so a dropped connection is tried once more. */
    val isRepeatable: Boolean = method == HttpMethod.Get || method == HttpMethod.Put || method == HttpMethod.Delete,
) {
    val query: List<Pair<String, String>> = query.mapNotNull { (key, value) -> value?.let { key to it.toString() } }

    /** Method, path and sorted query, so that every page of a list has its own. */
    internal val cacheKey: String
        get() = method.value + ":" + path + "?" + query.sortedBy { it.first }.joinToString("&") { it.first + "=" + it.second }

    companion object {
        fun get(
            path: String,
            vararg query: Pair<String, Any?>,
            auth: Auth = Auth.User,
            cached: Boolean = false,
            slow: Boolean = false,
        ) = ApiRequest(HttpMethod.Get, path, query.asList(), auth = auth, isCached = cached, isSlow = slow)

        fun postRaw(
            path: String,
            rawBody: String,
            auth: Auth = Auth.User,
        ) = ApiRequest(HttpMethod.Post, path, rawBody = rawBody, auth = auth)
    }
}
