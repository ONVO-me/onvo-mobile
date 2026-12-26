package me.onvo.data.account

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import me.onvo.core.state.value
import me.onvo.domain.account.DeviceInfo

@OptIn(ExperimentalCoroutinesApi::class)
class DevicesRepositoryTest {
    private fun TestScope.devices(server: FakeServer) =
        DevicesRepositoryImpl(server.api, backgroundScope) { DeviceInfo("android", "16", "Pixel 9", deviceId = "id", appVersion = "1.4.0") }

    @Test
    fun thisDeviceIsFirstAndHasAName() = runTest {
        val server = FakeServer(this).apply { on("GET devices", fixture("devices/list")) }
        val devices = devices(server)
        devices.load().ok()
        val rows = checkNotNull(devices.devices.value.value)
        assertEquals(listOf("2", "1"), rows.map { it.id })
        assertTrue(rows.first().isCurrent)
        assertEquals("Safari · iPhone", rows.last().label.name)
        assertEquals(1, server.calls.size)
    }

    @Test
    fun anUnknownDeviceIsRegisteredFirst() = runTest {
        val server = FakeServer(this)
        val others = data("""[{"id":"1","is_current":false,"platform":"web"}]""")
        server.on(
            "GET devices",
        ) { if (server.sent("POST devices").isEmpty()) others else data("""[{"id":"1"},{"id":"5","is_current":true}]""") }
        val devices = devices(server)
        devices.load().ok()
        assertEquals(
            listOf("5", "1"),
            devices.devices.value.value
                ?.map { it.id },
        )
        assertEquals(
            """{"platform":"android","os_version":"16","device_model":"Pixel 9","device_id":"id","app_version":"1.4.0"}""",
            server.bodies("POST devices").single(),
        )
        // The others are still worth showing when that does not work.
        val refusing = FakeServer(this)
        refusing.on("GET devices", others)
        refusing.on("POST devices", refusal(500))
        val later = devices(refusing)
        later.load().ok()
        assertEquals(
            listOf("1"),
            later.devices.value.value
                ?.map { it.id },
        )
    }

    @Test
    fun aRowComesBackWhenItCanNotBeSignedOut() = runTest {
        val server =
            FakeServer(this).apply {
                on("GET devices", fixture("devices/list"))
                on("DELETE devices/1", refusal(500))
            }
        val devices = devices(server)
        devices.load().ok()
        val removal = async { devices.revoke("1") }
        runCurrent()
        assertEquals(
            listOf("2"),
            devices.devices.value.value
                ?.map { it.id },
        )
        removal.await().failed()
        assertEquals(
            listOf("2", "1"),
            devices.devices.value.value
                ?.map { it.id },
        )
    }
}
