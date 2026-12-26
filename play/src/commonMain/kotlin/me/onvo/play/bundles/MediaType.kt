package me.onvo.play.bundles

/** Types by file extension. The first group is the list of the browser player. */
internal object MediaType {
    private const val UNKNOWN = "application/octet-stream"
    private val types =
        mapOf(
            "js" to "text/javascript; charset=utf-8",
            "mjs" to "text/javascript; charset=utf-8",
            "css" to "text/css; charset=utf-8",
            "json" to "application/json",
            "wasm" to "application/wasm",
            "png" to "image/png",
            "jpg" to "image/jpeg",
            "jpeg" to "image/jpeg",
            "svg" to "image/svg+xml",
            "webp" to "image/webp",
            "gif" to "image/gif",
            "avif" to "image/avif",
            "mp3" to "audio/mpeg",
            "ogg" to "audio/ogg",
            "wav" to "audio/wav",
            "m4a" to "audio/mp4",
            "mp4" to "video/mp4",
            "webm" to "video/webm",
            "woff" to "font/woff",
            "woff2" to "font/woff2",
            "ttf" to "font/ttf",
            "otf" to "font/otf",
            "glb" to "model/gltf-binary",
            "gltf" to "model/gltf+json",
            "html" to "text/html; charset=utf-8",
            "txt" to "text/plain; charset=utf-8",
            "xml" to "application/xml",
            "aac" to "audio/aac",
            "flac" to "audio/flac",
            "opus" to "audio/ogg",
            "oga" to "audio/ogg",
            "ogv" to "video/ogg",
            "m4v" to "video/mp4",
            "mov" to "video/quicktime",
            "ico" to "image/x-icon",
            "bmp" to "image/bmp",
        )

    fun of(path: String): String = types[path.substringAfterLast('.', "").lowercase()] ?: UNKNOWN
}
