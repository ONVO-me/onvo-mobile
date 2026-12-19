package me.onvo.platform.auth

/**
 * Native Apple Sign-In. iOS uses `ASAuthorizationController` with a SHA-256
 * hashed nonce; Android + Desktop return [AppleSignInResult.NotSupportedOnPlatform].
 */
interface AppleSignInLauncher {
    suspend fun launch(): AppleSignInResult
}

sealed interface AppleSignInResult {
    data class Success(
        val identityToken: String,
        val email: String?,
        val fullName: String?,
        val rawNonce: String? = null,
    ) : AppleSignInResult

    data object Cancelled : AppleSignInResult

    data object NotSupportedOnPlatform : AppleSignInResult

    data class Failed(
        val message: String,
    ) : AppleSignInResult
}

expect class AppleSignInLauncherFactory() {
    fun create(): AppleSignInLauncher
}
