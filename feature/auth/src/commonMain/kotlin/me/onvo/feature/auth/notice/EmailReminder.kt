package me.onvo.feature.auth.notice

import kotlin.time.Duration.Companion.days
import kotlin.time.Instant
import me.onvo.platform.storage.SecureStorage

/** "Later" on the reminder to confirm the mail address counts for a week, for one account on this device. */
class EmailReminder(private val storage: SecureStorage) {
    fun isDue(account: String, now: Instant): Boolean {
        val last = storage.getString(KEY + account)?.toLongOrNull()?.let(Instant::fromEpochMilliseconds) ?: return true
        // A clock that was set back must not hide it for years.
        return now - last >= PAUSE || last > now
    }

    fun postpone(account: String, now: Instant) = storage.putString(KEY + account, now.toEpochMilliseconds().toString())

    private companion object {
        val PAUSE = 7.days
        const val KEY = "onvo_verify_later."
    }
}
