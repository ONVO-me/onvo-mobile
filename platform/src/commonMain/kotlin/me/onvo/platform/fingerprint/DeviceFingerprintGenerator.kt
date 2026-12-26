package me.onvo.platform.fingerprint

/**
 * Generates a stable device-identifying string. SHA256 of platform-specific
 * hardware traits + a first-launch timestamp persisted in [SecureStorage].
 *
 * RN parity: `utils/requests.js` device fingerprint. Persisted across iOS
 * reinstalls (Keychain), not Android (EncryptedSharedPreferences).
 */
interface DeviceFingerprintGenerator {
    /** Returns the persisted fingerprint, generating + persisting one if needed. */
    suspend fun getOrCreate(): String
}

expect class DeviceFingerprintProvider() {
    fun rawTraits(): String
}
