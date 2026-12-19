package me.onvo.platform.storage

import platform.Foundation.NSUserDefaults

private const val LEGACY_KEYCHAIN_SERVICE = "me.onvo.app.tokens"
private const val MIGRATION_DONE_FLAG = "ios_keychain_migrated_v1"

private const val LEGACY_THEME_KEY = "onvo_theme"
private const val LEGACY_LANG_KEY = "onvo_lang"
private const val TARGET_THEME_KEY = "theme"
private const val TARGET_LANG_KEY = "lang"
private const val TARGET_REFRESH_TOKEN_KEY = "refreshToken"

private val LEGACY_KEY_MAP =
    listOf(
        "onvo.access_token" to "accessToken",
        "onvo.refresh_token" to TARGET_REFRESH_TOKEN_KEY,
        "onvo.vuse" to "vuse",
        "onvo.anon_token" to "anonToken",
        "onvo.anon_vuse" to "anonVuse",
        "onvo.access_expiry" to "accessExpiry",
    )

actual class LegacyIosSessionMigrator {
    actual fun migrateIfNeeded(): LegacyMigrationResult {
        val defaults = NSUserDefaults.standardUserDefaults
        if (defaults.boolForKey(MIGRATION_DONE_FLAG)) {
            return LegacyMigrationResult(alreadyMigrated = true)
        }

        val targetStorage = IosKeychainStorage()
        var migratedKeys = 0
        var legacyRefreshToken: String? = null

        // Skip Keychain copy if the new service already holds a refresh token (e.g. fresh KMP login).
        if (targetStorage.getString(TARGET_REFRESH_TOKEN_KEY).isNullOrEmpty()) {
            for ((legacyKey, targetKey) in LEGACY_KEY_MAP) {
                val value = readKeychainString(service = LEGACY_KEYCHAIN_SERVICE, account = legacyKey)
                if (!value.isNullOrEmpty()) {
                    targetStorage.putString(targetKey, value)
                    migratedKeys++
                    if (targetKey == TARGET_REFRESH_TOKEN_KEY) {
                        legacyRefreshToken = value
                    }
                }
            }
        }

        // Verify write succeeded before latching the migration flag. Legacy items in
        // `me.onvo.app.tokens` are intentionally preserved for one release to allow rollback.
        val writeVerified =
            legacyRefreshToken == null ||
                targetStorage.getString(TARGET_REFRESH_TOKEN_KEY) == legacyRefreshToken

        var migratedTheme: String? = null
        val legacyTheme = defaults.stringForKey(LEGACY_THEME_KEY)?.trim()?.lowercase()
        if (
            legacyTheme in setOf("light", "dark", "system") &&
            defaults.stringForKey(TARGET_THEME_KEY).isNullOrEmpty()
        ) {
            defaults.setObject(legacyTheme, forKey = TARGET_THEME_KEY)
            migratedTheme = legacyTheme
        }

        var migratedLang: String? = null
        val legacyLang = defaults.stringForKey(LEGACY_LANG_KEY)?.trim()?.lowercase()
        if (
            legacyLang in setOf("en", "ar") &&
            defaults.stringForKey(TARGET_LANG_KEY).isNullOrEmpty()
        ) {
            defaults.setObject(legacyLang, forKey = TARGET_LANG_KEY)
            migratedLang = legacyLang
        }

        if (writeVerified) {
            defaults.setBool(true, forKey = MIGRATION_DONE_FLAG)
        }

        return LegacyMigrationResult(
            migratedKeychainKeys = migratedKeys,
            migratedTheme = migratedTheme,
            migratedLanguage = migratedLang,
            alreadyMigrated = false,
        )
    }
}
