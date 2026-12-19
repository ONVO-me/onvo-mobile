package me.onvo.platform.auth

/** Opens the provider consent screen and returns the API callback's one-time token. */
interface WebOAuthLauncher {
    suspend fun launch(
        authorizationUrl: String,
        callbackScheme: String,
    ): OAuthLaunchResult
}

sealed interface OAuthLaunchResult {
    class Completed(
        val ott: String,
        val nonce: String,
    ) : OAuthLaunchResult

    data object Cancelled : OAuthLaunchResult

    data class Failed(
        val message: String,
    ) : OAuthLaunchResult
}

fun oauthLaunchResult(
    ott: String?,
    nonce: String?,
    error: String?,
    cancelled: String?,
): OAuthLaunchResult = when {
    cancelled != null -> OAuthLaunchResult.Cancelled
    !error.isNullOrBlank() -> OAuthLaunchResult.Failed("Provider sign-in failed")
    ott.isNullOrBlank() || nonce.isNullOrBlank() -> OAuthLaunchResult.Failed("Incomplete sign-in callback")
    else -> OAuthLaunchResult.Completed(ott, nonce)
}

/**
 * Strict validation of an `onvo://oauth/{provider}/callback?nonce=...&ott=...` redirect URL
 * matching shipping iOS `OAuthAttempt.token(from:)`:
 * - Exact scheme match (case-insensitive)
 * - Exact host `"oauth"`, no userinfo or port
 * - Exact path `/<provider>/callback` where provider is non-empty `[a-zA-Z0-9_-]+`
 * - Single non-empty `nonce` parameter (no duplicate `nonce` params)
 * - Single non-empty `ott` parameter unless `cancelled` or `error` is present
 */
fun parseAndValidateOAuthCallback(
    scheme: String?,
    host: String?,
    path: String?,
    hasUserInfoOrPort: Boolean,
    queryItems: List<Pair<String, String?>>,
    expectedScheme: String = "onvo",
): OAuthLaunchResult {
    if (hasUserInfoOrPort) {
        return OAuthLaunchResult.Failed("Invalid sign-in callback")
    }
    if (!scheme.equals(expectedScheme, ignoreCase = true) || !host.equals("oauth", ignoreCase = true)) {
        return OAuthLaunchResult.Failed("Invalid sign-in callback")
    }
    val validPath = path != null && OAuthCallbackPathRegex.matches(path)
    if (!validPath) {
        return OAuthLaunchResult.Failed("Invalid sign-in callback")
    }

    val cancelled = queryItems.firstOrNull { it.first == "cancelled" }?.second
    if (cancelled != null || queryItems.any { it.first == "cancelled" }) {
        return OAuthLaunchResult.Cancelled
    }

    val error = queryItems.firstOrNull { it.first == "error" }?.second
    if (!error.isNullOrBlank()) {
        return OAuthLaunchResult.Failed("Provider sign-in failed")
    }

    val nonces = queryItems.filter { it.first == "nonce" }.mapNotNull { it.second?.takeIf(String::isNotEmpty) }
    val otts = queryItems.filter { it.first == "ott" }.mapNotNull { it.second?.takeIf(String::isNotEmpty) }
    if (nonces.size != 1 || otts.size != 1) {
        return OAuthLaunchResult.Failed("Incomplete sign-in callback")
    }

    return OAuthLaunchResult.Completed(ott = otts.first(), nonce = nonces.first())
}

private val OAuthCallbackPathRegex = Regex("^/[a-zA-Z0-9_-]+/callback$")

expect class WebOAuthLauncherFactory() {
    fun create(): WebOAuthLauncher
}
