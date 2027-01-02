package me.onvo.feature.player

import android.content.Context
import me.onvo.feature.player.host.GamePerformanceProfile
import me.onvo.feature.player.host.WebGameHosts
import me.onvo.feature.player.host.forContext
import me.onvo.feature.player.service.AndroidPlaySystem
import me.onvo.feature.player.session.DevicePlayLauncher
import me.onvo.feature.player.session.PlayFiles
import me.onvo.feature.player.session.PlayParts
import me.onvo.feature.player.session.PlayServices
import me.onvo.feature.player.voice.LiveKitTransport
import me.onvo.feature.player.voice.MicrophoneGate
import org.koin.core.module.Module
import org.koin.dsl.module

internal actual val playerSystemModule: Module =
    module {
        single { AndroidPlaySystem(get()) }
        single { MicrophoneGate(get()) }
        single {
            val context = get<Context>()
            val system = get<AndroidPlaySystem>()
            PlayFiles(
                caches = context.cacheDir,
                // Saves are not part of a backup: another phone gets them from the account.
                saves = context.noBackupFilesDir,
                web = get<PlayAddresses>().web,
                mayPrefetch = { system.allowsPrefetch },
            )
        }
        single {
            val services = PlayServices(addresses = get(), account = get())
            val context = get<Context>()
            val gate = get<MicrophoneGate>()
            PlayParts(
                launcher = DevicePlayLauncher(files = get(), catalog = get(), service = services::service),
                hosts = WebGameHosts(context),
                account = get(),
                catalog = get(),
                system = get<AndroidPlaySystem>(),
                haptics = get(),
                preferences = SharedPlayPreferences(context),
                activity = getOrNull(),
                links = getOrNull(),
                transport = { scope -> LiveKitTransport(context, scope, farewells = get(PlayScope), permission = gate) },
                defaultGraphics = GamePerformanceProfile.forContext(context).defaultGraphics,
            )
        }
    }
