package me.onvo.domain.account

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant
import me.onvo.core.error.AppError
import me.onvo.core.error.Refusal

class AuthRulesTest {
    @Test
    fun usernamesNeedALetter() {
        assertTrue(listOf("ab", "maya_h", "9lives", "_x").all(AuthRules::isUsername))
        assertFalse(listOf("a", "123", "__", "ab-c", "مها", "a".repeat(31), " ab").any(AuthRules::isUsername))
    }

    @Test
    fun identifiersAreCleaned() {
        assertEquals("maya", AuthRules.identifier(" @maya "))
        assertEquals("+966501234567", AuthRules.identifier("+966 (50) 123-4567"))
        assertEquals("966501234567", AuthRules.identifier("٩٦٦٥٠١٢٣٤٥٦٧"))
        assertEquals("new@example.com", AuthRules.identifier("new@example.com "))
        assertNull(AuthRules.phone("12345"))
        assertNull(AuthRules.phone("50+1234567"))
    }

    @Test
    fun theClockRoundsUp() {
        val now = Instant.fromEpochSeconds(1_800_000_000)
        assertEquals(1, AuthRules.secondsLeft(now + 1.milliseconds, now))
        assertEquals(0, AuthRules.secondsLeft(now - 5.milliseconds, now))
        assertEquals("29:05", AuthRules.clock(1745))
    }

    @Test
    fun recoveryCodesLoseWhatCanNotBeInThem() {
        assertEquals("ABCD2345", RecoveryCode.clean("abcd-2345-xyz"))
        assertEquals("23", RecoveryCode.clean("0٢1٣OIL"))
        assertEquals("ABCD 2345", RecoveryCode.grouped("abcd2345"))
        assertEquals("ABCD", RecoveryCode.grouped("abcd"))
    }

    @Test
    fun aWrongPasswordIsToldFromAnAccountWithoutOne() {
        val wrong = Refusal(401, "unauthorized", "Invalid credentials", mapOf("reason" to "invalid_password"))
        assertEquals(LoginFailure.WrongPassword, LoginFailure.of(AppError.Auth.InvalidCredentials(null, wrong)))
        val google =
            Refusal(
                401,
                "unauthorized",
                "",
                mapOf(
                    "reason" to "oauth_only",
                    "providers" to listOf("google", "myspace"),
                    "has_email" to false,
                ),
            )
        assertEquals(
            LoginFailure.UseProvider(listOf(SignInProvider.Google), canReset = false),
            LoginFailure.of(AppError.Auth.InvalidCredentials(null, google)),
        )
    }

    @Test
    fun onlyKnownAppsMayAsk() {
        val address = "https%3A%2F%2Ftv.onvo.me"
        val request =
            assertNotNull(AuthorizeRequest.parse("https://onvo.me/authorize?client_id=tv&redirect_uri=$address&state=a%26b%3Dc%20d"))
        assertEquals("ONVO TV", request.appName)
        assertEquals("https://tv.onvo.me?code=1%2F2&state=a%26b%3Dc%20d", request.approval("1/2"))
        assertEquals("https://tv.onvo.me?error=access_denied&state=a%26b%3Dc%20d", request.refusal)
        for (query in listOf(
            "client_id=tv&redirect_uri=https%3A%2F%2Ftv.onvo.me.evil.example",
            "client_id=tv&redirect_uri=https%3A%2F%2Ftv.onvo.me%40evil.example",
            "client_id=other&redirect_uri=$address",
            "client_id=tv&redirect_uri=$address&redirect_uri=https%3A%2F%2Fevil.example",
            "client_id=tv&redirect_uri=%zz",
            "client_id=tv",
        )) {
            assertNull(AuthorizeRequest.parse("https://onvo.me/authorize?$query"), query)
        }
    }

    @Test
    fun secretsNeverDescribeThemselves() {
        val registration = PendingRegistration("secret", "a@b.c", Instant.DISTANT_FUTURE)
        assertFalse("secret" in registration.toString())
    }
}
