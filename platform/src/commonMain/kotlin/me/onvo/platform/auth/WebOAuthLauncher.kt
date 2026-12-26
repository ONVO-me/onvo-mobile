package me.onvo.platform.auth

/** Opens the provider consent screen and returns the API callback's one-time token. */
interface WebOAuthLauncher {
    suspend fun launch(authorizationUrl: String, callbackScheme: String): OAuthLaunchResult
}

sealed interface OAuthLaunchResult {
    class Completed(val ott: String, val nonce: String) : OAuthLaunchResult
    data object Cancelled : OAuthLaunchResult
    data class Failed(val message: String) : OAuthLaunchResult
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

expect class WebOAuthLauncherFactory() {
    fun create(): WebOAuthLauncher
}
