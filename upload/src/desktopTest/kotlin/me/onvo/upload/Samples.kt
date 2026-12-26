package me.onvo.upload

import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import me.onvo.upload.files.DiskFolder
import me.onvo.upload.files.GameSource
import me.onvo.upload.files.SourceFile

/** Files of invented games, in folders of their own that end with the test. */
object Samples {
    const val PAGE = "<!doctype html><title>Night run</title>"

    fun temporary(): File = Files.createTempDirectory("onvo-upload").toFile().also { folder ->
        Runtime.getRuntime().addShutdownHook(Thread { folder.deleteRecursively() })
    }

    fun folder(
        vararg files: Pair<String, ByteArray>,
        name: String = "Night run",
    ): DiskFolder {
        val root = File(temporary(), name)
        for ((path, data) in files) File(root, path).apply { parentFile.mkdirs() }.writeBytes(data)
        return DiskFolder(root)
    }

    fun single(
        name: String,
        data: ByteArray,
    ): GameSource.Single = GameSource.Single(
        SourceFile(name, data.size.toLong()) {
            data.inputStream()
        },
    )

    fun zip(
        vararg files: Pair<String, ByteArray>,
        isStored: Boolean = false,
    ): ByteArray {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { zip ->
            for ((path, data) in files) {
                val entry = ZipEntry(path)
                if (isStored) {
                    entry.method = ZipEntry.STORED
                    entry.size = data.size.toLong()
                    entry.compressedSize = data.size.toLong()
                    entry.crc = CRC32().apply { update(data) }.value
                }
                zip.putNextEntry(entry)
                zip.write(data)
                zip.closeEntry()
            }
        }
        return bytes.toByteArray()
    }

    fun noise(size: Int): ByteArray = ByteArray(size) { (it % 251).toByte() }
}
