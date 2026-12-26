package me.onvo.upload

/** What a build is made of. The server never tells, so it is counted before the upload. */
data class GameSize(
    /** The parts that are there, the largest first. */
    val parts: List<Pair<Part, Long>>,
    /** Files next to the entry page. */
    val assets: Int,
) {
    enum class Part(
        val wire: String,
    ) {
        Entry("entry"),
        Code("code"),
        Images("images"),
        Models("models"),
        Audio("audio"),
        Other("otherFiles"),
        ;

        val titleKey: String get() = "games.info.size.$wire"
    }

    val total: Long get() = parts.sumOf { it.second }

    companion object {
        /** @param files paths with their bytes, the entry first. */
        fun of(files: List<Pair<String, Long>>): GameSize {
            val bytes =
                files.withIndex().groupBy({ (index, file) ->
                    if (index ==
                        0
                    ) {
                        Part.Entry
                    } else {
                        part(file.first)
                    }
                }, { it.value.second })
            val parts = Part.entries.mapNotNull { part -> bytes[part]?.sum()?.takeIf { it > 0 }?.let { part to it } }
            return GameSize(parts.sortedByDescending { it.second }, assets = maxOf(0, files.size - 1))
        }

        fun part(path: String): Part = when (path.substringAfterLast('/').substringAfterLast('.', "").lowercase()) {
            "png", "jpg", "jpeg", "gif", "webp", "svg", "avif", "ktx", "ktx2", "basis" -> Part.Images
            "glb", "gltf", "obj", "fbx", "usdz" -> Part.Models
            "mp3", "wav", "ogg", "opus", "aac", "m4a", "flac" -> Part.Audio
            "js", "mjs", "wasm", "css", "htm", "html", "glsl" -> Part.Code
            else -> Part.Other
        }
    }
}

enum class GameSourceKind { Archive, Folder, Files, Page, Script }

/** What one build may hold. The server checks the same. */
object UploadLimits {
    const val FILES = 2048

    /** All files together, unpacked. */
    const val BYTES = 512L shl 20

    /** In UTF-16 units, as JavaScript counts. */
    const val PATH = 256
}
