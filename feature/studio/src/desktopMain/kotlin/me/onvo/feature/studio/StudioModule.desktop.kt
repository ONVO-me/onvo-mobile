package me.onvo.feature.studio

import java.io.File
import me.onvo.core.dispatcher.AppCoroutineScope
import me.onvo.platform.network.NetworkStatus
import me.onvo.upload.CdnAddress
import me.onvo.upload.GameUploads
import me.onvo.upload.files.DiskFolder
import me.onvo.upload.files.GameSource
import me.onvo.upload.files.SourceFile
import me.onvo.upload.gameUploads
import org.koin.core.module.Module
import org.koin.dsl.module

internal actual val studioPlatformModule: Module =
    module {
        single<GameUploads> {
            gameUploads(
                root = File(System.getProperty("java.io.tmpdir"), "onvo-uploads"),
                scope = get<AppCoroutineScope>().scope,
                opener = { files ->
                    val chosen = files.addresses.map(::File)
                    when {
                        files.isFolder -> DiskFolder(chosen.first())
                        chosen.size == 1 -> GameSource.Single(source(chosen.first()))
                        else -> GameSource.Several(chosen.first().name, chosen.map(::source))
                    }
                },
                builds = get(),
                pictures = get(),
                session = get(),
                isOnline = get<NetworkStatus>().isOnline,
                address = getOrNull() ?: CdnAddress(),
            )
        }
    }

private fun source(file: File) = SourceFile(file.name, file.length()) { file.inputStream() }
