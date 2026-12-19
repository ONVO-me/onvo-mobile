@file:Suppress("DEPRECATION")

package me.onvo.presentation.feature.auth

import kotlin.test.*
import me.onvo.presentation.feature.auth.reset.ResetPasswordContract
import me.onvo.presentation.feature.auth.reset.normalizeResetCode
import me.onvo.presentation.feature.auth.signup.SignupContract
import me.onvo.presentation.feature.auth.signup.isValid

class AccountInputTest {
    @Test fun eightCharacterResetCodeCanBePastedAndEntered() {
        val code = normalizeResetCode(" ab2c-D3fg ")
        assertEquals("AB2CD3FG", code)
        val state = ResetPasswordContract.State(ResetPasswordContract.Step.SubmitCode, code = code)
        assertTrue(state.canContinue)
        assertFalse(state.copy(code = "123456").canContinue)
        val password = state.copy(step = ResetPasswordContract.Step.ChangePassword, newPassword = "123456", confirmPassword = "123456")
        assertFalse(password.canContinue)
        assertTrue(password.copy(newPassword = "12345678", confirmPassword = "12345678").canContinue)
    }

    @Test fun signupValidatesEmailPasswordAndOptionalName() {
        val form = SignupContract.State(username = "sam", email = "sam@example.test", password = "12345678", confirmPassword = "12345678")
        assertTrue(form.isValid())
        assertFalse(form.copy(password = "123456", confirmPassword = "123456").isValid())
        assertFalse(form.copy(email = "123456").isValid())
        assertFalse(form.copy(username = "s").isValid())
        assertFalse(form.copy(name = "x".repeat(61)).isValid())
    }
}
