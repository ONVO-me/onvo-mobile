package me.onvo.data.media

/** A picture that is ready for the server. */
internal class PictureFile(
    val bytes: ByteArray,
    val mime: String,
) {
    val name: String get() = "upload." + mime.substringAfter('/').replace("jpeg", "jpg")

    companion object {
        /**
         * The picture as it is, when drawing it again would only make it worse: a sheet from the
         * drawing board or a moving picture. Null for everything else, and whenever the file says
         * more than its pixels.
         */
        fun asItIs(
            bytes: ByteArray,
            maxPixels: Int,
            maxBytes: Int,
        ): PictureFile? = when {
            bytes.size > maxBytes -> null
            isPlainPng(bytes, maxPixels) -> PictureFile(bytes, "image/png")
            isPlainAnimation(bytes) -> PictureFile(bytes, "image/webp")
            else -> null
        }

        private val PNG = byteArrayOf(-119, 80, 78, 71, 13, 10, 26, 10)

        /** Chunks that describe pixels and colours. Text, times and EXIF stand in others. */
        private val PNG_CHUNKS =
            setOf("IHDR", "PLTE", "IDAT", "IEND", "tRNS", "sRGB", "gAMA", "cHRM", "sBIT", "bKGD", "pHYs", "iCCP")

        private fun isPlainPng(
            bytes: ByteArray,
            maxPixels: Int,
        ): Boolean {
            if (bytes.size < 45 || !bytes.copyOf(8).contentEquals(PNG)) return false
            if (bytes.bigEndian(16) !in 1..maxPixels || bytes.bigEndian(20) !in 1..maxPixels) return false
            var at = 8
            while (at + 12 <= bytes.size) {
                val length = bytes.bigEndian(at)
                val type = bytes.word(at + 4)
                if (length < 0 || length > bytes.size - at - 12 || type !in PNG_CHUNKS) return false
                at += 12 + length
                if (type == "IEND") return at == bytes.size
            }
            return false
        }

        private const val ANIMATION = 0x02
        private const val HAS_XMP = 0x04
        private const val HAS_EXIF = 0x08

        private fun isPlainAnimation(bytes: ByteArray): Boolean {
            if (bytes.size < 30 || bytes.word(0) != "RIFF" || bytes.word(8) != "WEBP" || bytes.word(12) != "VP8X") return false
            val flags = bytes[20].toInt()
            return flags and ANIMATION != 0 && flags and (HAS_XMP or HAS_EXIF) == 0
        }

        private fun ByteArray.bigEndian(at: Int): Int =
            (0..3).fold(0) { value, step -> (value shl 8) or (this[at + step].toInt() and 0xFF) }

        private fun ByteArray.word(at: Int): String = decodeToString(at, at + 4)
    }
}
