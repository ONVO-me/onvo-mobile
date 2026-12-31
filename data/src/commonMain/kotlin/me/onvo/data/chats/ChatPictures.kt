package me.onvo.data.chats

import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readByteArray
import me.onvo.domain.chats.QueuedPicture
import me.onvo.domain.media.UploadKind
import me.onvo.platform.picture.PictureEncoder

/**
 * Local private store (`onvo-chat-pictures/<uuid>.jpg`) for outgoing DM photos while they live in
 * drafts or the outbox. Files are re-encoded through [PictureEncoder] (stripping EXIF/location and
 * capping longest side at 2048px / 6 MiB) before hitting disk.
 */
internal class ChatPictures(
    private val folder: Path?,
    private val io: CoroutineDispatcher,
    private val encoder: PictureEncoder?,
) {
    @OptIn(ExperimentalUuidApi::class)
    suspend fun keep(
        raw: ByteArray,
        width: Int,
        height: Int,
    ): QueuedPicture? = withContext(io) {
        val dir = folder ?: return@withContext null
        val encoded =
            encoder?.jpeg(raw, UploadKind.DmImage.maxPixels, UploadKind.DmImage.maxBytes)
                ?: raw.takeIf { it.size <= UploadKind.DmImage.maxBytes }
                ?: return@withContext null
        val name = "${Uuid.random()}.jpg"
        runCatching {
            if (!SystemFileSystem.exists(dir)) SystemFileSystem.createDirectories(dir)
            val target = Path(dir, name)
            SystemFileSystem.sink(target).buffered().use { it.write(encoded) }
            val (w, h) = clampedDimensions(width, height, UploadKind.DmImage.maxPixels)
            QueuedPicture(file = name, width = w, height = h)
        }.getOrNull()
    }

    suspend fun read(file: String): ByteArray? = withContext(io) {
        val dir = folder ?: return@withContext null
        val safe = file.substringAfterLast('/').substringAfterLast('\\')
        if (safe.isEmpty() || safe != file) return@withContext null
        val target = Path(dir, safe)
        runCatching {
            if (!SystemFileSystem.exists(target)) return@runCatching null
            SystemFileSystem.source(target).buffered().use { it.readByteArray() }
        }.getOrNull()
    }

    suspend fun remove(file: String) = withContext(io) {
        val dir = folder ?: return@withContext
        val safe = file.substringAfterLast('/').substringAfterLast('\\')
        if (safe.isEmpty() || safe != file) return@withContext
        runCatching { SystemFileSystem.delete(Path(dir, safe), mustExist = false) }
    }

    suspend fun removeAll(keep: Set<String> = emptySet()) = withContext(io) {
        val dir = folder ?: return@withContext
        runCatching {
            if (!SystemFileSystem.exists(dir)) return@runCatching
            for (entry in SystemFileSystem.list(dir)) {
                if (entry.name !in keep) SystemFileSystem.delete(entry, mustExist = false)
            }
        }
    }

    private fun clampedDimensions(
        width: Int,
        height: Int,
        maxSide: Int,
    ): Pair<Int, Int> {
        val w = width.coerceAtLeast(1)
        val h = height.coerceAtLeast(1)
        val longest = maxOf(w, h)
        if (longest <= maxSide) return w.coerceIn(1, 20_000) to h.coerceIn(1, 20_000)
        val scale = maxSide.toDouble() / longest.toDouble()
        return (w * scale).toInt().coerceIn(1, maxSide) to (h * scale).toInt().coerceIn(1, maxSide)
    }
}
