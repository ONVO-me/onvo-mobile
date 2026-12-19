package me.onvo.platform.auth

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class WebOAuthCallbackTest {
    @Test
    fun acceptsValidGoogleCallback() {
        val result =
            parseAndValidateOAuthCallback(
                scheme = "onvo",
                host = "oauth",
                path = "/google/callback",
                hasUserInfoOrPort = false,
                queryItems = listOf("nonce" to "n-123", "ott" to "token-abcdef1234567890"),
                expectedScheme = "onvo",
            )
        val completed = assertIs<OAuthLaunchResult.Completed>(result)
        assertEquals("n-123", completed.nonce)
        assertEquals("token-abcdef1234567890", completed.ott)
    }

    @Test
    fun rejectsWrongHostOrPath() {
        val wrongHost =
            parseAndValidateOAuthCallback(
                scheme = "onvo",
                host = "evil",
                path = "/google/callback",
                hasUserInfoOrPort = false,
                queryItems = listOf("nonce" to "n", "ott" to "t"),
            )
        assertIs<OAuthLaunchResult.Failed>(wrongHost)

        val wrongPath =
            parseAndValidateOAuthCallback(
                scheme = "onvo",
                host = "oauth",
                path = "/google/other",
                hasUserInfoOrPort = false,
                queryItems = listOf("nonce" to "n", "ott" to "t"),
            )
        assertIs<OAuthLaunchResult.Failed>(wrongPath)
    }

    @Test
    fun rejectsUserInfoOrPort() {
        val result =
            parseAndValidateOAuthCallback(
                scheme = "onvo",
                host = "oauth",
                path = "/twitter/callback",
                hasUserInfoOrPort = true,
                queryItems = listOf("nonce" to "n", "ott" to "t"),
            )
        assertIs<OAuthLaunchResult.Failed>(result)
    }

    @Test
    fun rejectsDuplicateNonceOrOtt() {
        val dupNonce =
            parseAndValidateOAuthCallback(
                scheme = "onvo",
                host = "oauth",
                path = "/google/callback",
                hasUserInfoOrPort = false,
                queryItems = listOf("nonce" to "a", "nonce" to "b", "ott" to "t"),
            )
        assertIs<OAuthLaunchResult.Failed>(dupNonce)

        val dupOtt =
            parseAndValidateOAuthCallback(
                scheme = "onvo",
                host = "oauth",
                path = "/google/callback",
                hasUserInfoOrPort = false,
                queryItems = listOf("nonce" to "a", "ott" to "t1", "ott" to "t2"),
            )
        assertIs<OAuthLaunchResult.Failed>(dupOtt)
    }

    @Test
    fun mapsCancelledAndError() {
        val cancelled =
            parseAndValidateOAuthCallback(
                scheme = "onvo",
                host = "oauth",
                path = "/google/callback",
                hasUserInfoOrPort = false,
                queryItems = listOf("cancelled" to "1"),
            )
        assertIs<OAuthLaunchResult.Cancelled>(cancelled)

        val error =
            parseAndValidateOAuthCallback(
                scheme = "onvo",
                host = "oauth",
                path = "/google/callback",
                hasUserInfoOrPort = false,
                queryItems = listOf("error" to "access_denied"),
            )
        assertIs<OAuthLaunchResult.Failed>(error)
    }
}
