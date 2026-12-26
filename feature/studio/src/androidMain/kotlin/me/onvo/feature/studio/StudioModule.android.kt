package me.onvo.feature.studio

import java.io.File
import me.onvo.core.dispatcher.AppCoroutineScope
import me.onvo.feature.studio.upload.ContentFiles
import me.onvo.feature.studio.upload.UploadKeeper
import me.onvo.platform.network.NetworkStatus
import me.onvo.upload.CdnAddress
import me.onvo.upload.GameUploads
import me.onvo.upload.gameUploads
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.Module
import org.koin.dsl.module

internal actual val studioPlatformModule: Module =
    module {
        single<GameUploads> {
            gameUploads(
                // No backup may carry the files of a game to another phone.
                root = File(androidContext().noBackupFilesDir, "uploads"),
                scope = get<AppCoroutineScope>().scope,
                opener = ContentFiles(androidContext().contentResolver),
                builds = get(),
                pictures = get(),
                session = get(),
                isOnline = get<NetworkStatus>().isOnline,
                address = getOrNull() ?: CdnAddress(),
            )
        }
        // From the start of the app: an upload that the system ended goes on by itself.
        single(createdAtStart = true) { UploadKeeper(androidContext(), inject(), get<AppCoroutineScope>().scope) }
    }
