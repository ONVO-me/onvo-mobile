package me.onvo.data.http

import io.ktor.client.plugins.api.createClientPlugin
import io.ktor.http.HttpHeaders
import io.ktor.http.Url

/**
 * Which app and device a request comes from. The server shows [userAgent] in the list of sessions
 * and uses the version for update notices.
 */
class ClientIdentity(
    val appVersion: String = "0.0.0",
    systemVersion: String = "",
    deviceModel: String = "",
    /** "en" or "ar", asked for every request. */
    val language: () -> String = { "en" },
) {
    /** The server recognizes the app by "ONVO Android" and shows people "ONVO for Android". */
    val userAgent: String =
        buildString {
            append("ONVO-Android/").append(appVersion.headerText())
            val device = listOf("Android $systemVersion", deviceModel).map { it.headerText() }.filter { it.isNotEmpty() }
            append(device.joinToString("; ", " (", ")"))
        }

    companion object {
        /** Makers put anything into the name of a phone, but a header takes plain ASCII only. */
        private fun String.headerText() = filter { it in ' '..'~' && it !in "();" }.trim().take(60)
    }
}

/** Only our own API learns about the device. */
internal fun identityPlugin(
    identity: ClientIdentity,
    apiRoot: String,
) = createClientPlugin("OnvoIdentityPlugin") {
    val base = Url(apiRoot)
    onRequest { request, _ ->
        if (request.url.host != base.host || request.url.port != base.port) return@onRequest
        request.headers[HttpHeaders.UserAgent] = identity.userAgent
        request.headers[HttpHeaders.AcceptLanguage] = identity.language()
        request.headers["X-Onvo-App-Version"] = identity.appVersion
        request.headers["X-Onvo-Platform"] = "android"
    }
}
