package me.onvo.feature.profile.you

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import me.onvo.domain.account.AuthRepository

/** Ends the login of this device. It goes on after the page of the account is gone. */
class SignOut(
    private val auth: AuthRepository,
    private val scope: CoroutineScope,
) {
    operator fun invoke() {
        scope.launch { auth.signOut() }
    }
}
