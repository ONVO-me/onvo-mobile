@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package me.onvo.shared.tools

import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSString
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.NSUserDomainMask
import platform.Foundation.stringWithContentsOfFile
import platform.Foundation.writeToFile

internal actual object DraftFiles {
    private fun dir(): String {
        val base =
            (NSSearchPathForDirectoriesInDomains(NSApplicationSupportDirectory, NSUserDomainMask, true).firstOrNull() as? String)
                .orEmpty()
        val path = "$base/onvo-drafts"
        NSFileManager.defaultManager.createDirectoryAtPath(path, true, null, null)
        return path
    }

    private fun pathFor(name: String): String = "${dir()}/${name.replace('/', '_').replace('\\', '_')}"

    actual fun read(name: String): String? = NSString.stringWithContentsOfFile(pathFor(name), NSUTF8StringEncoding, null)

    @Suppress("CAST_NEVER_SUCCEEDS")
    actual fun write(
        name: String,
        text: String,
    ) {
        (text as NSString).writeToFile(pathFor(name), atomically = true, encoding = NSUTF8StringEncoding, error = null)
    }

    actual fun delete(name: String) {
        NSFileManager.defaultManager.removeItemAtPath(pathFor(name), error = null)
    }

    actual fun deleteAll() {
        NSFileManager.defaultManager.removeItemAtPath(dir(), error = null)
    }
}
