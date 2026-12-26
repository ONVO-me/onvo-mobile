package me.onvo.upload.files

import me.onvo.upload.UploadLimits

/** The rules for names and counts, the same as on the server and in the web client. */
object FileIntake {
    /** Hidden files, and the extras that a Mac adds. */
    fun isHidden(name: String): Boolean =
        name.startsWith("__MACOSX") || (name.startsWith(".") && name != "." && name != "..") || name == "Thumbs.db"

    /** False means "leave it out": folders and everything hidden. */
    fun counts(path: String): Boolean = !path.endsWith("/") && path.split('/').none(::isHidden)

    fun isPath(path: String): Boolean = path.length <= UploadLimits.PATH &&
        path.none { it < ' ' || it in "\\?#%:" } &&
        path.split('/').none { it.isEmpty() || it == "." || it == ".." } &&
        // Half of a surrogate pair has no form in an address.
        runCatching { path.encodeToByteArray(throwOnInvalidSequence = true) }.isSuccess
}
