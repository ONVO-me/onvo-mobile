package me.onvo.feature.player.session

import java.io.File
import me.onvo.play.bundles.BundleStore
import me.onvo.play.storage.DeviceStores

/**
 * Where games and their saves live on this device. There is one for the whole app, because two
 * stores would delete each other's files.
 *
 * @param caches the system empties this folder by itself when the phone runs short.
 * @param saves a folder that stays.
 */
class PlayFiles(
    caches: File,
    saves: File,
    web: String,
    mayPrefetch: () -> Boolean,
) {
    val bundles = BundleStore(File(caches, "games"), CAPACITY, web, mayPrefetch)
    val stores = DeviceStores(File(saves, "games"))

    private companion object {
        /** Allow a full 512 MiB game and smaller recent games. */
        const val CAPACITY = 750L shl 20
    }
}
