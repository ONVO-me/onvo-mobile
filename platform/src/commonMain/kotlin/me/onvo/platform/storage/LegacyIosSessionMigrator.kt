package me.onvo.platform.storage

/**
 * Result of a one-time legacy iOS session + preference migration.
 */
data class LegacyMigrationResult(
    val migratedKeychainKeys: Int = 0,
    val migratedTheme: String? = null,
    val migratedLanguage: String? = null,
    val alreadyMigrated: Boolean = false,
)

/**
 * One-time migration for live iOS users upgrading from SwiftUI `apps/ios` (v3.1.1) to KMP (v3.2.0):
 * - Reads Keychain items from legacy service `"me.onvo.app.tokens"` (`onvo.access_token`,
 *   `onvo.refresh_token`, `onvo.vuse`, `onvo.anon_token`, `onvo.anon_vuse`, `onvo.access_expiry`)
 *   and copies them into `"me.onvo.secure"` (`accessToken`, `refreshToken`, `vuse`, `anonToken`,
 *   `anonVuse`, `accessExpiry`) with `AfterFirstUnlockThisDeviceOnly` accessibility.
 * - Leaves the legacy Keychain items intact for one release so rollback to v3.1.1 works.
 * - Migrates `NSUserDefaults` keys `onvo_theme` -> `theme` and `onvo_lang` -> `lang`.
 *
 * No-op on Android and Desktop.
 */
expect class LegacyIosSessionMigrator() {
    fun migrateIfNeeded(): LegacyMigrationResult
}
