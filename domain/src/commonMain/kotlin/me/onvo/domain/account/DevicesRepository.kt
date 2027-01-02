package me.onvo.domain.account

import kotlin.time.Instant
import kotlinx.coroutines.flow.StateFlow
import me.onvo.core.error.AppError
import me.onvo.core.result.EmptyResult
import me.onvo.core.state.LoadState

/** The places where this account is signed in. */
interface DevicesRepository {
    /** This device first, then the one that was used last. */
    val devices: StateFlow<LoadState<List<Device>>>

    /** Registers this device first when the server does not know it yet. */
    suspend fun load(): EmptyResult<AppError>

    /** Signs that place out. The row leaves at once and comes back when the server refuses. */
    suspend fun revoke(id: String): EmptyResult<AppError>

    /** Signs out every other device while keeping this one signed in. */
    suspend fun revokeOthers(): EmptyResult<AppError>

    /** Tells the server about this device. A null [pushToken] keeps the one it has. */
    suspend fun register(pushToken: String? = null): EmptyResult<AppError>
}

data class Device(
    val id: String,
    val isCurrent: Boolean = false,
    val platform: String? = null,
    val osVersion: String? = null,
    val model: String? = null,
    val manufacturer: String? = null,
    val appVersion: String? = null,
    val ipAddress: String? = null,
    val lastSeenAt: Instant? = null,
    val createdAt: Instant? = null,
) {
    val label: DeviceNames.Label get() = DeviceNames.label(platform, model, manufacturer)
}

/** What this device tells the server about itself. */
data class DeviceInfo(
    val platform: String,
    val osVersion: String,
    val model: String,
    val manufacturer: String? = null,
    val deviceId: String? = null,
    val appVersion: String? = null,
)
