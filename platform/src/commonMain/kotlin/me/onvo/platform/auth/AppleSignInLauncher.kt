package me.onvo.platform.auth

/**
 * Native Apple Sign-In. iOS only — Android + Desktop return `NotSupportedOnPlatform`.
 */
interface AppleSignInLauncher {
    val isAvailable: Boolean get() = false

    suspend fun launch(): AppleSignInResult
}

sealed interface AppleSignInResult {
    data class Success(
        val identityToken: String,
        val email: String?,
        val fullName: String?,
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
