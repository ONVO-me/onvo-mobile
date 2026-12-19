package me.onvo.data.auth

import io.ktor.http.decodeURLQueryComponent
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult

/**
 * Binds an in-flight OAuth redirect to a single-use random [nonce] and validates the returning
 * `onvo://oauth/{provider}/callback?nonce=...&ott=...` URI.
 *
 * Direct KMP port of iOS `Core/Auth/OAuthAttempt.swift`:
 *  - Rejects wrong scheme, host, path, userinfo, or port.
 *  - Requires exactly one matching `nonce` query item.
 *  - Rejects any `error` query item.
 *  - Requires exactly one non-empty `ott` query item.
 */
class OAuthAttempt
    @OptIn(ExperimentalUuidApi::class)
    constructor(
        val provider: String,
        private val nonce: String = Uuid.random().toString(),
    ) {
        val returnUrl: String
            get() = "onvo://oauth/$provider/callback?nonce=$nonce"

        fun token(fromCallbackUrl: String): AppResult<String, AppError> {
            val parsed = parseCallbackUri(fromCallbackUrl)
                ?: return AppResult.failure(AppError.Auth.OAuthFailed(provider = provider))

            if (parsed.scheme != "onvo" ||
                parsed.host != "oauth" ||
                parsed.path != "/$provider/callback" ||
                parsed.hasAuthorityExtras
            ) {
                return AppResult.failure(AppError.Auth.OAuthFailed(provider = provider))
            }

            val nonces = parsed.queryItems.filter { it.first == "nonce" }.map { it.second }
            if (nonces != listOf(nonce)) {
                return AppResult.failure(AppError.Auth.OAuthFailed(provider = provider))
            }

            if (parsed.queryItems.any { it.first == "error" && !it.second.isNullOrEmpty() }) {
                return AppResult.failure(AppError.Auth.OAuthFailed(provider = provider))
            }

            val tokens = parsed.queryItems.filter { it.first == "ott" }
            if (tokens.size != 1) {
                return AppResult.failure(AppError.Auth.OAuthFailed(provider = provider))
            }
            val token = tokens.first().second?.takeIf { it.isNotEmpty() }
                ?: return AppResult.failure(AppError.Auth.OAuthFailed(provider = provider))

            return AppResult.success(token)
        }

        private data class ParsedCallback(
            val scheme: String,
            val host: String,
            val path: String,
            val hasAuthorityExtras: Boolean,
            val queryItems: List<Pair<String, String?>>,
        )

        private fun parseCallbackUri(raw: String): ParsedCallback? {
            val schemeEnd = raw.indexOf("://")
            if (schemeEnd <= 0) return null
            val scheme = raw.substring(0, schemeEnd)
            val afterScheme = raw.substring(schemeEnd + 3)
            val fragmentStripped = afterScheme.substringBefore('#')
            val queryIdx = fragmentStripped.indexOf('?')
            val authorityAndPath = if (queryIdx >= 0) fragmentStripped.substring(0, queryIdx) else fragmentStripped
            val rawQuery = if (queryIdx >= 0) fragmentStripped.substring(queryIdx + 1) else return null

            val pathIdx = authorityAndPath.indexOf('/')
            if (pathIdx <= 0) return null
            val authority = authorityAndPath.substring(0, pathIdx)
            val path = authorityAndPath.substring(pathIdx)
            val hasExtras = authority.contains('@') || authority.contains(':')

            val queryItems =
                if (rawQuery.isEmpty()) {
                    emptyList()
                } else {
                    rawQuery.split('&').map { pair ->
                        val eq = pair.indexOf('=')
                        if (eq < 0) {
                            pair.decodeURLQueryComponent() to null
                        } else {
                            pair.substring(0, eq).decodeURLQueryComponent() to
                                pair.substring(eq + 1).decodeURLQueryComponent()
                        }
                    }
                }

            return ParsedCallback(
                scheme = scheme,
                host = authority,
                path = path,
                hasAuthorityExtras = hasExtras,
                queryItems = queryItems,
            )
        }
    }
