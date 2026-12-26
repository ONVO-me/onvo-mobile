package me.onvo.feature.settings.common

import me.onvo.core.text.Strings
import me.onvo.platform.system.BiometricAuth
import me.onvo.platform.system.BiometricResult

/**
 * The fingerprint, the face or the screen lock before a step that would give an account away. The
 * server asks for no password there, so an unlocked phone in the wrong hands would be enough.
 */
fun interface OwnerCheck {
    suspend fun confirm(): Boolean
}

class DeviceOwnerCheck(
    private val device: BiometricAuth,
) : OwnerCheck {
    override suspend fun confirm(): Boolean {
        // A phone without a lock has nothing to ask for. Its owner must not be locked out.
        if (!device.canAuthenticate()) return true
        return device.authenticate(Strings.text("settings.security.confirmReason")) is BiometricResult.Success
    }
}
