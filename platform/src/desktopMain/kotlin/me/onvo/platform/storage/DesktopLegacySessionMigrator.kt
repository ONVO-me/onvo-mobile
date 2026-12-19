package me.onvo.platform.storage

actual class LegacyIosSessionMigrator {
    actual fun migrateIfNeeded(): LegacyMigrationResult = LegacyMigrationResult(alreadyMigrated = true)
}
