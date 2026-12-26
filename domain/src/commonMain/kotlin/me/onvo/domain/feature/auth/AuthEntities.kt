package me.onvo.domain.feature.auth

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toPersistentList

/** Auth state observed by the navigation layer to branch signed-out vs signed-in. */
sealed interface AuthState {
    data object Anonymous : AuthState

    data class Authenticated(
        val userId: String,
        val username: String,
    ) : AuthState

    data object Refreshing : AuthState

    /** Saved credentials remain available, but a temporary failure prevented validation. */
    data object RestoreFailed : AuthState
}

/** Discriminated authentication request — DECISIONS.md A.5. */
sealed interface AuthStrategy {
    data class EmailPassword(
        val identifier: String,
        val password: String,
    ) : AuthStrategy

    data class Apple(
        val identityToken: String,
        val email: String?,
        val fullName: String?,
    ) : AuthStrategy

    data object Google : AuthStrategy

    data object Twitter : AuthStrategy
}

private val usernamePattern = Regex("(?=[0-9_]*[A-Za-z])[A-Za-z0-9_]{2,30}")

fun isValidUsername(value: String): Boolean = usernamePattern.matches(value)

/**
 * Signup payload for `POST /v3/auth/register`, whose `RegisterBody` REQUIRES an
 * explicit [username] containing a letter alongside [email] + [password], with
 * [name] mapped to the optional `display_name`. The signup screen also collects a
 * `confirmPassword` value, but that's a client-side validation concern (passwords
 * match + length ≥ 6) and does NOT belong on the domain payload that crosses the
 * data boundary.
 *
 * Earlier the client derived the username from the email local-part (the `/v2`
 * shape had no username); the form now collects it explicitly so the user owns
 * their handle and username conflicts surface as a real error instead of a silent
 * numeric suffix.
 */
data class SignupPayload(
    val username: String,
    val email: String,
    val name: String,
    val password: String,
)

/** Password reset 3-step flow. */
sealed interface ResetFlowStep {
    data class RequestReset(
        val identifier: String,
    ) : ResetFlowStep

    data class SubmitCode(
        val code: String,
    ) : ResetFlowStep

    data class ChangePassword(
        val password: String,
    ) : ResetFlowStep
}

/** OAuth providers supported on the platform. Drives UI button visibility. */
data class SupportedAuthProviders(
    val email: Boolean = true,
    val apple: Boolean = false,
    val google: Boolean = false,
    val twitter: Boolean = false,
) {
    val enabled: ImmutableList<AuthProviderKind>
        get() {
            val list = mutableListOf<AuthProviderKind>()
            if (email) list.add(AuthProviderKind.EmailPassword)
            if (apple) list.add(AuthProviderKind.Apple)
            if (google) list.add(AuthProviderKind.Google)
            if (twitter) list.add(AuthProviderKind.Twitter)
            return list.toPersistentList()
        }

    companion object {
        val ALL = SupportedAuthProviders(email = true, apple = true, google = true, twitter = true)
        val DESKTOP_FALLBACK = SupportedAuthProviders(email = true, apple = false, google = true, twitter = true)
    }
}

enum class AuthProviderKind { EmailPassword, Apple, Google, Twitter }

/**
 * Resolved identity returned by `/v2/auth/check`. Used by the two-step login
 * flow: step 1 looks up the identifier, step 2 collects the password using
 * the [id] returned here. Matches RN `utils/calls/auth.js#logCheck` response.
 */
data class LoginCandidate(
    val id: String,
    val username: String?,
    val fullname: String?,
    val avatarUrl: String?,
    val email: String?,
    val phone: String?,
)
