package me.onvo.platform.storage

/** Result of a one-time legacy iOS session + preference migration. */
data class LegacyMigrationResult(
    val migratedKeychainKeys: Int = 0,
    val migratedTheme: String? = null,
    val migratedLanguage: String? = null,
    val alreadyMigrated: Boolean = false,
)

/**
 * One-time migration for live iOS users upgrading from SwiftUI `apps/ios` to KMP:
 * copies legacy Keychain tokens (`me.onvo.app.tokens`) into `me.onvo.secure` with
 * `kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly` and migrates `onvo_theme`/`onvo_lang`.
 */
expect class LegacyIosSessionMigrator() {
    fun migrateIfNeeded(): LegacyMigrationResult
}
