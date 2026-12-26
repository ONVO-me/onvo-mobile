package me.onvo.shared.tools

import java.io.File
import java.io.IOException
import me.onvo.platform.AppContextHolder

internal actual object DraftFiles {
    private val folder: File?
        get() = AppContextHolder.peek()?.let { File(it.noBackupFilesDir, "drafts") }

    actual fun read(name: String): String? = try {
        folder?.resolve(name)?.takeIf { it.isFile }?.readText()
    } catch (_: IOException) {
        null
    }

    actual fun write(
        name: String,
        text: String,
    ) {
        val folder = folder ?: return
        try {
            folder.mkdirs()
            // A crash in the middle must not leave half a drawing in the place of a whole one.
            val fresh = File(folder, "$name.new")
            fresh.writeText(text)
            if (!fresh.renameTo(File(folder, name))) fresh.delete()
        } catch (_: IOException) {
            // The phone is full. The draft is still in memory.
        }
    }

    actual fun delete(name: String) {
        folder?.resolve(name)?.delete()
    }

    actual fun deleteAll() {
        folder?.deleteRecursively()
    }
}
