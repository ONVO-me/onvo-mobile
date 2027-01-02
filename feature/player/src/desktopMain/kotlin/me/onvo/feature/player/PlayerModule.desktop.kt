package me.onvo.feature.player

import java.io.File
import me.onvo.feature.player.host.PictureHosts
import me.onvo.feature.player.service.PlaySystem
import me.onvo.feature.player.service.QuietPlaySystem
import me.onvo.feature.player.session.AppState
import me.onvo.feature.player.session.DevicePlayLauncher
import me.onvo.feature.player.session.MemoryPreferences
import me.onvo.feature.player.session.PlayFiles
import me.onvo.feature.player.session.PlayParts
import me.onvo.feature.player.session.PlayServices
import me.onvo.feature.player.voice.UnavailableVoiceTransport
import org.koin.core.module.Module
import org.koin.dsl.module

/** The desktop shows the app to those who build it. It has everything of a game but its page. */
internal actual val playerSystemModule: Module =
    module {
        single<PlaySystem> { QuietPlaySystem().apply { appState.value = AppState.Active } }
        single {
            val folder = File(System.getProperty("java.io.tmpdir"), "onvo-play")
            PlayFiles(caches = folder, saves = folder, web = get<PlayAddresses>().web, mayPrefetch = { false })
        }
        single {
            val services = PlayServices(addresses = get(), account = get())
            PlayParts(
                launcher = DevicePlayLauncher(files = get(), catalog = get(), service = services::service),
                hosts = PictureHosts,
                account = get(),
                catalog = get(),
                system = get(),
                haptics = get(),
                preferences = MemoryPreferences(),
                links = getOrNull(),
                transport = { UnavailableVoiceTransport() },
            )
        }
    }
