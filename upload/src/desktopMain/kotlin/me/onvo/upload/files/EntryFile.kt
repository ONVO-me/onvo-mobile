package me.onvo.upload.files

import java.io.File
import java.io.InputStream

/**
 * A first look at the file a game starts with. It may be very large, so its bytes are read once
 * from front to back and never become a text as a whole.
 */
class EntryFile(
    private val file: File,
) {
    /** Text with at least one tag, as in `<[a-z][\w:-]*(\s|/?>)`. A page has no zero byte. */
    val isPage: Boolean
        get() =
            read { next ->
                var found = false
                var byte = next()
                while (byte >= 0) {
                    if (byte == 0) return@read false
                    if (byte != '<'.code || found) {
                        byte = next()
                        continue
                    }
                    byte = next()
                    if (!isLetter(byte)) continue
                    while (isWord(byte) || byte == ':'.code || byte == '-'.code) byte = next()
                    if (isSpace(byte) || byte == '>'.code) {
                        found = true
                    } else if (byte == '/'.code) {
                        byte = next()
                        if (byte == '>'.code) found = true
                    }
                }
                found
            }

    /** A browser script that declares `OnvoGame` and has a `mount`. */
    val isScript: Boolean
        get() =
            read { next ->
                val words = Words(next)
                var declares = false
                var mounts = false
                // The last two things before the word at hand: `const` and `OnvoGame` before `=`.
                var before = ""
                while (true) {
                    val token = words.next() ?: break
                    if (token == "mount") mounts = true
                    if (token == "OnvoGame" && before in setOf("var", "let", "const") && words.isFollowedByAssignment()) declares = true
                    if (declares && mounts) return@read true
                    before = token
                }
                false
            }

    /** The words between `<title>` and its end, near the top. Null when there are none. */
    val pageTitle: String?
        get() {
            val head = file.inputStream().use { stream -> String(stream.readUpTo(HEAD), Charsets.UTF_8) }
            val text = TITLE.find(head)?.groupValues?.get(1) ?: return null
            return text
                .replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&#39;", "'")
                .replace("&apos;", "'")
                .replace("&nbsp;", " ")
                .replace(Regex("[\\s\\p{Cntrl}]+"), " ")
                .trim()
                .ifEmpty { null }
        }

    private fun <T> read(work: (Bytes) -> T): T = file.inputStream().use { work(Bytes(it)) }

    /** One byte after the other, -1 at the end. The one of Java takes a lock for each of them. */
    private class Bytes(
        private val stream: InputStream,
    ) {
        private val buffer = ByteArray(BUFFER)
        private var size = 0
        private var at = 0

        operator fun invoke(): Int {
            if (at == size) {
                size = stream.read(buffer)
                at = 0
                if (size <= 0) {
                    size = 0
                    return -1
                }
            }
            return buffer[at++].toInt() and 0xFF
        }
    }

    /** Splits a script into words. A sign between two words is a word of its own. */
    private class Words(
        private val read: Bytes,
    ) {
        private var byte = read()

        fun next(): String? {
            while (isSpace(byte)) byte = read()
            if (byte < 0) return null
            if (!isWord(byte)) return byte.toChar().toString().also { byte = read() }
            val word = StringBuilder()
            while (isWord(byte)) {
                // Longer ones are none that somebody looks for.
                if (word.length < 16) word.append(byte.toChar()) else word[0] = '-'
                byte = read()
            }
            return word.toString()
        }

        fun isFollowedByAssignment(): Boolean {
            while (isSpace(byte)) byte = read()
            return byte == '='.code
        }
    }

    private companion object {
        const val BUFFER = 64 * 1024
        const val HEAD = 64 * 1024
        val TITLE = Regex("<title[^>]*>([^<]{1,300})</title>", RegexOption.IGNORE_CASE)

        fun isLetter(byte: Int) = byte in 65..90 || byte in 97..122

        fun isWord(byte: Int) = isLetter(byte) || byte in 48..57 || byte == '_'.code

        fun isSpace(byte: Int) = byte == 32 || byte in 9..13

        fun InputStream.readUpTo(limit: Int): ByteArray {
            val bytes = ByteArray(limit)
            var size = 0
            while (size < limit) {
                val count = read(bytes, size, limit - size)
                if (count < 0) break
                size += count
            }
            return bytes.copyOf(size)
        }
    }
}
