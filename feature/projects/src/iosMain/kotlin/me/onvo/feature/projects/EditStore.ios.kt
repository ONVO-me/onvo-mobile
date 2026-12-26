@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)

package me.onvo.feature.projects

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.allocArrayOf
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.withContext
import me.onvo.core.dispatcher.DispatcherProvider
import me.onvo.domain.build.EditStore
import me.onvo.domain.build.ProjectEdits
import org.koin.core.scope.Scope
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSData
import platform.Foundation.NSFileManager
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSURL
import platform.Foundation.NSUUID
import platform.Foundation.NSUserDomainMask
import platform.Foundation.create
import platform.Foundation.dataWithContentsOfFile
import platform.Foundation.writeToFile
import platform.posix.memcpy

internal actual fun Scope.openEditStore(): EditStore = IosEditStore(get<DispatcherProvider>().io)

private class IosEditStore(
    private val io: kotlinx.coroutines.CoroutineDispatcher,
) : EditStore {
    private val memory = mutableMapOf<String, MutableMap<String, ProjectEdits>>()

    private fun rootDir(): String {
        val base =
            (NSSearchPathForDirectoriesInDomains(NSApplicationSupportDirectory, NSUserDomainMask, true).firstOrNull() as? String)
                .orEmpty()
        val dir = "$base/onvo-project-edits"
        NSFileManager.defaultManager.createDirectoryAtPath(dir, true, null, null)
        return dir
    }

    private fun gameDir(account: String, game: String): String {
        val dir = "${rootDir()}/${safe(account)}/${safe(game)}"
        NSFileManager.defaultManager.createDirectoryAtPath(dir, true, null, null)
        return dir
    }

    private fun safe(segment: String): String = segment.replace(Regex("[^A-Za-z0-9._-]"), "_")

    override suspend fun load(account: String, game: String): ProjectEdits? = memory[account]?.get(game)

    override suspend fun save(account: String, edits: ProjectEdits) {
        memory.getOrPut(account) { mutableMapOf() }[edits.id] = edits
    }

    override suspend fun forget(account: String, game: String) {
        memory[account]?.remove(game)
    }

    override suspend fun add(account: String, game: String, picture: ByteArray): String? = withContext(io) {
        if (picture.isEmpty()) return@withContext null
        val fileName = "${NSUUID().UUIDString}.jpg"
        val path = "${gameDir(account, game)}/$fileName"
        val ok = memScoped { NSData.create(bytes = allocArrayOf(picture), length = picture.size.toULong()) }.writeToFile(path, true)
        if (ok) fileName else null
    }

    override suspend fun read(account: String, game: String, file: String): ByteArray? = withContext(io) {
        val path = "${gameDir(account, game)}/${safe(file)}"
        val data = NSData.dataWithContentsOfFile(path) ?: return@withContext null
        val len = data.length.toInt()
        if (len <= 0) return@withContext null
        ByteArray(len).also { out -> out.usePinned { memcpy(it.addressOf(0), data.bytes, data.length) } }
    }

    override fun picture(account: String, game: String, file: String): String {
        val path = "${gameDir(account, game)}/${safe(file)}"
        return NSURL.fileURLWithPath(path).absoluteString ?: path
    }

    override suspend fun remove(account: String, game: String) = withContext(io) {
        memory[account]?.remove(game)
        NSFileManager.defaultManager.removeItemAtPath("${rootDir()}/${safe(account)}/${safe(game)}", error = null)
        Unit
    }

    override suspend fun all(account: String): List<ProjectEdits> = memory[account]?.values?.toList().orEmpty()

    override suspend fun keepOnly(account: String?) {
        if (account == null) {
            memory.clear()
        } else {
            val kept = memory[account]
            memory.clear()
            if (kept != null) memory[account] = kept
        }
    }
}
