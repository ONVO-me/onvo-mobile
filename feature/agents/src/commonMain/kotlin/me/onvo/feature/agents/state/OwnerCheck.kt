package me.onvo.feature.agents.state

import me.onvo.core.error.AppError
import me.onvo.core.text.Strings
import me.onvo.domain.agents.AgentProblem
import me.onvo.platform.system.BiometricAuth
import me.onvo.platform.system.BiometricResult

/** Asks for the screen lock before an agent gets the whole account. */
fun interface OwnerCheck {
    suspend fun confirm(): Boolean
}

class DeviceOwnerCheck(
    private val device: BiometricAuth,
) : OwnerCheck {
    override suspend fun confirm(): Boolean = // A phone without a lock has nothing to ask for. Its owner must not be locked out.
        !device.canAuthenticate() || device.authenticate(Strings.text("agents.owner.reason")) is BiometricResult.Success
}

internal fun problem(
    error: AppError,
    replacing: Boolean = false,
): AgentProblem = AgentProblem.of(error, replacing)
