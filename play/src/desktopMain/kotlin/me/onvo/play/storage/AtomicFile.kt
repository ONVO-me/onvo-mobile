package me.onvo.play.storage

import java.io.File
import java.io.IOException
import java.util.UUID

/** Replaces a file completely or not at all, also when the app or the phone stops halfway. */
internal object AtomicFile {
    /** @throws me.onvo.play.contract.PlayError `storage_full` or `storage_unavailable`. */
    fun write(
        data: ByteArray,
        file: File,
    ) {
        val directory = file.parentFile ?: throw StorageFailure.of(IOException("A file needs a folder"))
        directory.mkdirs()
        val draft = File(directory, ".${UUID.randomUUID()}.draft")
        try {
            WritableFile(draft).use {
                it.write(data)
                // A rename can reach the disk before the bytes it points at, so those go first.
                it.finish()
            }
            if (!draft.renameTo(file)) throw StorageFailure.of(IOException("The file can not be replaced"))
        } catch (error: Throwable) {
            draft.delete()
            throw error
        }
    }
}
