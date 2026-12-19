package me.onvo.presentation.feature.auth

import me.onvo.core.error.AppError

/**
 * Maps domain/network [AppError] values to i18n-backed [AuthToastMessage]s with 1:1 parity
 * to iOS `AuthView.swift` (`loginMessage(for:)`, `startApple`, `startProvider`, `submit`)
 * and `ForgotPasswordSheet.swift` (`submit`).
 */
object AuthErrorMapper {
    private val BAD_CREDENTIAL_HTTP_STATUSES = setOf(400, 401, 404, 422)

    fun mapLoginError(error: AppError): AuthToastMessage = when (error) {
        is AppError.Network.RateLimited -> AuthToastMessage.Key("auth.login.errorRateLimited")
        is AppError.Auth.NoCredentials -> AuthToastMessage.Key("auth.login.errorNoCredentials")
        is AppError.Auth.OAuthOnly ->
            AuthToastMessage.OAuthOnly(
                providers = error.providers,
                hasEmail = error.hasEmail,
            )
        is AppError.Auth.InvalidCredentials,
        is AppError.Auth.SessionExpired,
        -> AuthToastMessage.Key("auth.login.errorPassword")
        is AppError.Network.NoConnection,
        is AppError.Network.Timeout,
        is AppError.Network.Serialization,
        is AppError.Network.Unknown,
        -> AuthToastMessage.Key("toast.networkError")
        else -> mapFallbackLoginError(error)
    }

    private fun mapFallbackLoginError(error: AppError): AuthToastMessage {
        val parsed = extractStructuredDetails(error)
        when (parsed?.reason) {
            "rate_limited" -> return AuthToastMessage.Key("auth.login.errorRateLimited")
            "no_credentials" -> return AuthToastMessage.Key("auth.login.errorNoCredentials")
            "oauth_only" -> {
                return AuthToastMessage.OAuthOnly(
                    providers = parsed.providers,
                    hasEmail = parsed.hasEmail ?: true,
                )
            }
            "invalid_password" -> return AuthToastMessage.Key("auth.login.errorPassword")
        }

        return when (error) {
            is AppError.Network.ClientError -> {
                if (error.statusCode in BAD_CREDENTIAL_HTTP_STATUSES) {
                    AuthToastMessage.Key("auth.login.errorPassword")
                } else {
                    extractCleanMessage(error, parsed)
                        ?.let { AuthToastMessage.Raw(it) }
                        ?: AuthToastMessage.Key("auth.login.errorFailed")
                }
            }
            is AppError.Network.Conflict -> {
                error.message
                    ?.takeIf { it.isNotBlank() }
                    ?.let { AuthToastMessage.Raw(it) }
                    ?: AuthToastMessage.Key("auth.login.errorFailed")
            }
            else -> {
                extractCleanMessage(error, parsed)
                    ?.let { AuthToastMessage.Raw(it) }
                    ?: AuthToastMessage.Key("auth.login.errorFailed")
            }
        }
    }

    fun mapSignupError(error: AppError): AuthToastMessage = when (error) {
        is AppError.Network.NoConnection,
        is AppError.Network.Timeout,
        is AppError.Network.Serialization,
        is AppError.Network.Unknown,
        -> AuthToastMessage.Key("toast.networkError")
        is AppError.Network.RateLimited -> AuthToastMessage.Key("auth.login.errorRateLimited")
        is AppError.Auth.WeakPassword -> {
            extractCleanMessage(error, extractStructuredDetails(error))
                ?.let { AuthToastMessage.Raw(it) }
                ?: AuthToastMessage.Key("auth.signup.errorPassword")
        }
        else -> {
            extractCleanMessage(error, extractStructuredDetails(error))
                ?.let { AuthToastMessage.Raw(it) }
                ?: AuthToastMessage.Key("auth.signup.errorGeneric")
        }
    }

    /**
     * Returns `null` for user cancellation so no error toast is shown.
     */
    fun mapAppleError(error: AppError): AuthToastMessage? = when (error) {
        is AppError.Auth.OAuthCancelled -> null
        is AppError.Auth.NotSupportedOnPlatform -> AuthToastMessage.Key("auth.oauth.appleNotConfigured")
        is AppError.Auth.OAuthFailed -> {
            error.message
                ?.takeIf { it.isNotBlank() }
                ?.let { AuthToastMessage.Raw(it) }
                ?: AuthToastMessage.Key("auth.oauth.appleFailed")
        }
        is AppError.Network.ClientError,
        is AppError.Network.Conflict,
        is AppError.Network.ServerError,
        is AppError.Network.RateLimited,
        -> {
            extractCleanMessage(error, extractStructuredDetails(error))
                ?.let { AuthToastMessage.Raw(it) }
                ?: AuthToastMessage.Key("auth.oauth.appleFailed")
        }
        else -> AuthToastMessage.Key("auth.oauth.appleFailed")
    }

    /**
     * Returns `null` for user cancellation so no error toast is shown.
     */
    fun mapOAuthProviderError(error: AppError): AuthToastMessage? = when (error) {
        is AppError.Auth.OAuthCancelled -> null
        is AppError.Auth.OAuthFailed -> {
            error.message
                ?.takeIf { it.isNotBlank() }
                ?.let { AuthToastMessage.Raw(it) }
                ?: AuthToastMessage.Key("toast.networkError")
        }
        is AppError.Network.ClientError,
        is AppError.Network.Conflict,
        is AppError.Network.ServerError,
        is AppError.Network.RateLimited,
        -> {
            extractCleanMessage(error, extractStructuredDetails(error))
                ?.let { AuthToastMessage.Raw(it) }
                ?: AuthToastMessage.Key("toast.networkError")
        }
        else -> AuthToastMessage.Key("toast.networkError")
    }

    fun mapResetSubmitError(error: AppError): AuthToastMessage = when (error) {
        is AppError.Network.NoConnection,
        is AppError.Network.Timeout,
        is AppError.Network.Serialization,
        is AppError.Network.Unknown,
        -> AuthToastMessage.Key("toast.networkError")
        is AppError.Auth.InvalidCredentials -> {
            error.message
                ?.takeIf { it.isNotBlank() }
                ?.let { AuthToastMessage.Raw(it) }
                ?: AuthToastMessage.Key("auth.reset.errorGeneric")
        }
        else -> {
            extractCleanMessage(error, extractStructuredDetails(error))
                ?.let { AuthToastMessage.Raw(it) }
                ?: AuthToastMessage.Key("auth.reset.errorGeneric")
        }
    }

    internal data class StructuredErrorDetails(
        val code: String? = null,
        val reason: String? = null,
        val providers: List<String> = emptyList(),
        val hasEmail: Boolean? = null,
        val message: String? = null,
    )

    private fun extractStructuredDetails(error: AppError): StructuredErrorDetails? {
        val rawCandidates =
            buildList {
                if (error is AppError.Network.ClientError) {
                    error.body?.let { add(it) }
                }
                error.cause?.message?.let { add(it) }
            }
        for (raw in rawCandidates) {
            val trimmed = raw.trim()
            if (trimmed.startsWith("{") && trimmed.endsWith("}")) {
                val parsed = parseStructuredJson(trimmed)
                if (parsed.reason != null || parsed.code != null || parsed.message != null) {
                    return parsed
                }
            }
        }
        return null
    }

    private fun extractCleanMessage(
        error: AppError,
        parsed: StructuredErrorDetails?,
    ): String? {
        parsed?.message?.takeIf { it.isNotBlank() }?.let { return it }
        when (error) {
            is AppError.Network.Conflict -> error.message?.takeIf { it.isNotBlank() }?.let { return it }
            is AppError.Auth.InvalidCredentials -> error.message?.takeIf { it.isNotBlank() }?.let { return it }
            is AppError.Auth.OAuthFailed -> error.message?.takeIf { it.isNotBlank() }?.let { return it }
            is AppError.Network.ClientError -> {
                val body = error.body?.trim()
                if (!body.isNullOrBlank() && !body.startsWith("{") && !body.startsWith("<")) {
                    return body
                }
            }
            else -> Unit
        }
        val causeMessage = error.cause?.message?.trim()
        if (
            !causeMessage.isNullOrBlank() &&
            !causeMessage.startsWith("{") &&
            !causeMessage.startsWith("kotlinx.") &&
            !causeMessage.startsWith("io.ktor.")
        ) {
            return causeMessage
        }
        return null
    }

    /**
     * Lightweight, zero-dependency parser for `/v3` error envelopes such as:
     * `{"error":{"code":"unauthorized","message":"...","details":{"reason":"oauth_only","providers":["google"],"has_email":false}}}`
     * Keeps `:presentation` free of serialization runtime dependencies.
     */
    internal fun parseStructuredJson(json: String): StructuredErrorDetails {
        val code = extractJsonString(json, "code")
        val reason = extractJsonString(json, "reason") ?: if (code == "rate_limited") "rate_limited" else null
        val providers = extractJsonStringArray(json, "providers")
        val hasEmail = extractJsonBoolean(json, "has_email")
        val message = extractJsonString(json, "message")
        return StructuredErrorDetails(
            code = code,
            reason = reason,
            providers = providers,
            hasEmail = hasEmail,
            message = message,
        )
    }

    private fun extractJsonString(
        json: String,
        key: String,
    ): String? {
        val match = Regex("\"${Regex.escape(key)}\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"").find(json) ?: return null
        return unescapeJsonString(match.groupValues[1])
    }

    private fun extractJsonBoolean(
        json: String,
        key: String,
    ): Boolean? {
        val match = Regex("\"${Regex.escape(key)}\"\\s*:\\s*(true|false)").find(json) ?: return null
        return match.groupValues[1] == "true"
    }

    private fun extractJsonStringArray(
        json: String,
        key: String,
    ): List<String> {
        val arrayMatch = Regex("\"${Regex.escape(key)}\"\\s*:\\s*\\[(.*?)]", RegexOption.DOT_MATCHES_ALL).find(json)
            ?: return emptyList()
        val itemRegex = Regex("\"((?:[^\"\\\\]|\\\\.)*)\"")
        return itemRegex
            .findAll(arrayMatch.groupValues[1])
            .map { unescapeJsonString(it.groupValues[1]) }
            .filter { it.isNotBlank() }
            .toList()
    }

    private fun unescapeJsonString(raw: String): String =
        raw
            .replace("\\\"", "\"")
            .replace("\\\\", "\\")
            .replace("\\/", "/")
            .replace("\\n", "\n")
            .replace("\\t", "\t")
}
