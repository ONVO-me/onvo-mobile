package me.onvo.data.account

import kotlin.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.core.state.LoadState
import me.onvo.core.state.value
import me.onvo.data.api.Api
import me.onvo.data.api.jsonBody
import me.onvo.domain.account.Device
import me.onvo.domain.account.DeviceInfo
import me.onvo.domain.account.DevicesRepository
import me.onvo.domain.session.SessionScopedCache

class DevicesRepositoryImpl(
    private val api: Api,
    scope: CoroutineScope,
    private val info: suspend () -> DeviceInfo,
) : DevicesRepository,
    SessionScopedCache {
    private val list = ServerList(Device::id, ::read)
    private val work = LoginWork(scope, list::clear)

    override fun clearSession() = work.end()

    override val devices: StateFlow<LoadState<List<Device>>> get() = list.state

    override suspend fun load(): EmptyResult<AppError> = work.run { list.load() }.done()

    private suspend fun read(): AppResult<List<Device>, AppError> {
        val first = ask()
        if (first !is AppResult.Success || first.value.any { it.isCurrent }) return first
        // The list is still worth showing when this device can not be added to it.
        return if (send(null) is AppResult.Success) ask() else first
    }

    private suspend fun ask(): AppResult<List<Device>, AppError> = when (val answer = api.list("devices") { it.device() }) {
        is AppResult.Failure -> answer
        is AppResult.Success -> AppResult.success(answer.value.sortedWith(order))
    }

    override suspend fun revoke(id: String): EmptyResult<AppError> = work.run { list.remove(id) { api.delete("devices/$id") } }

    override suspend fun revokeOthers(): EmptyResult<AppError> = work.run {
        val targets = list.state.value.value.orEmpty().filterNot { it.isCurrent }
        for (device in targets) {
            val res = list.remove(device.id) { api.delete("devices/${device.id}") }
            if (res is AppResult.Failure) {
                list.load()
                return@run res
            }
        }
        AppResult.success(Unit)
    }

    override suspend fun register(pushToken: String?): EmptyResult<AppError> = work.run { send(pushToken) }

    private suspend fun send(pushToken: String?): EmptyResult<AppError> {
        val device = info()
        return api.post(
            "devices",
            jsonBody(
                "platform" to device.platform,
                "os_version" to device.osVersion,
                "device_model" to device.model,
                "device_manufacturer" to device.manufacturer,
                "device_id" to device.deviceId,
                "app_version" to device.appVersion,
                "push_token" to pushToken,
            ),
        )
    }

    private companion object {
        val order =
            compareByDescending<Device> { it.isCurrent }.thenByDescending { it.lastSeenAt ?: it.createdAt ?: Instant.DISTANT_PAST }
    }
}
