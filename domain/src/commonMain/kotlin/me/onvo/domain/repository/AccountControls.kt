package me.onvo.domain.repository

import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult

data class DeviceSession(
    val id: String,
    val model: String,
    val platform: String,
    val lastSeen: String,
    val current: Boolean,
    val ipAddress: String? = null,
)
data class LinkCard(val accent: String, val tagline: String)
enum class ScheduleType(val wire: String) { Quiet("quiet_hours"), Archive("auto_archive") }
data class DailyWindow(val id: String, val start: String, val end: String)

data class EmailStatus(val address: String?, val verified: Boolean)

interface AccountControls {
    suspend fun emailStatus(): AppResult<EmailStatus, AppError>
    suspend fun resendVerification(): EmptyResult<AppError>
    suspend fun devices(): AppResult<List<DeviceSession>, AppError>
    suspend fun revoke(id: String): EmptyResult<AppError>
    suspend fun blockedWords(): AppResult<List<String>, AppError>
    suspend fun saveBlockedWords(words: List<String>): AppResult<List<String>, AppError>
    suspend fun linkCard(): AppResult<LinkCard, AppError>
    suspend fun saveLinkCard(card: LinkCard): EmptyResult<AppError>
    suspend fun gender(): AppResult<String, AppError>
    suspend fun saveGender(value: String): EmptyResult<AppError>
    suspend fun schedules(type: ScheduleType): AppResult<List<DailyWindow>, AppError>
    suspend fun addHours(type: ScheduleType, start: String, end: String): AppResult<String, AppError>
    suspend fun removeHours(id: String): EmptyResult<AppError>
}
