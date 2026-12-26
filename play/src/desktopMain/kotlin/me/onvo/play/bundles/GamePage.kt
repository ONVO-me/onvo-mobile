package me.onvo.play.bundles

import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.util.UUID
import me.onvo.play.contract.PlayError
import me.onvo.play.contract.PlayGame

/**
 * The one document the web view shows: the plain game and its side of the bridge.
 *
 * A bundle becomes the document that the browser player puts into its frame, built from the same
 * functions. The few additions make up for what that frame gives a game and a full-screen page does
 * not. A game with files gets a small document that loads them one by one, so that a large game
 * never has to fit into memory as a whole.
 */
class GamePage private constructor(
    /** UTF-8 of the document. Serve it at [address]. */
    val data: ByteArray,
    /** Response headers for the document. The sandbox policy gives the page an opaque origin. */
    val headers: Map<String, String>,
    /** What the document loads from [InstalledGame.folder]. Null when it holds the whole game. */
    val files: InstalledGame?,
) : Closeable {
    val html: String get() = data.decodeToString()

    /** The game stopped, so its files may be removed. */
    override fun close() {
        files?.close()
    }

    companion object {
        /** The address the page believes it has. No other document may load. */
        const val address = InstalledGame.folder

        /** Puts megabytes together for older games, so it does not belong on the main thread. */
        fun of(
            content: GameContent,
            game: PlayGame,
        ): GamePage = when (content) {
            is GameContent.Bundle -> of(content.data, game)
            is GameContent.Files -> of(content.files, game)
        }

        /** @param bundle verified bytes, either a script or an HTML export. */
        internal fun of(
            bundle: ByteArray,
            game: PlayGame,
            nonce: String = newNonce(),
        ): GamePage {
            val start = if (bundle.startsWith(byteOrderMark)) byteOrderMark.size else 0
            if (bundle.size == start) throw PlayError("missing")
            val isExport = bundle.startsWith(exportMark, start)
            val page = if (isExport) export(bundle, start + exportMark.size, nonce) else script(bundle, start, nonce)
            return GamePage(page, headers(game), files = null)
        }

        internal fun of(
            files: InstalledGame,
            game: PlayGame,
            nonce: String = newNonce(),
        ): GamePage {
            val page = if (files.isScript) fileScript(nonce) else website(nonce)
            return GamePage(page.encodeToByteArray(), headers(game), files)
        }

        private fun newNonce() = UUID.randomUUID().toString()

        private fun headers(game: PlayGame) = mapOf(
            "Content-Type" to "text/html; charset=utf-8",
            "Content-Security-Policy" to "sandbox allow-scripts" + if (game.pointerLock) " allow-pointer-lock" else "",
            "Referrer-Policy" to "no-referrer",
            "X-Content-Type-Options" to "nosniff",
            "Cache-Control" to "no-store",
        )

        // Documents with files

        /** Only this script may run, and it has no network and no files besides itself. */
        private fun scriptPolicy(nonce: String) =
            "default-src 'none'; script-src 'nonce-$nonce'; style-src 'unsafe-inline'; img-src data:; " +
                "connect-src 'none'; base-uri 'none'; form-action 'none'"

        private fun fileScript(nonce: String): String = // Without `crossorigin` the page would not learn what went wrong in the script.
            head(scriptPolicy(nonce), nonce) + "<body style=\"margin:0;overflow:hidden\">" +
                "<script nonce=\"$nonce\" crossorigin src=\"${InstalledGame.folder}game.js\"></script>" +
                "<script nonce=\"$nonce\">(${resource("bridge")})(OnvoGame.mount);</script>"

        /** A website that finds its files by their own relative addresses. */
        private fun website(nonce: String): String {
            val folder = InstalledGame.folder
            val own = "blob: data: $folder"
            val policy =
                "default-src 'none'; base-uri $folder; form-action 'none'; " +
                    "script-src 'unsafe-inline' 'wasm-unsafe-eval' $own; style-src 'unsafe-inline' $own; " +
                    "connect-src $own; img-src $own; font-src $own; media-src $own; worker-src blob:"
            return head(policy, nonce) + "<base href=\"$folder\"><style>body{margin:0}</style>" +
                "<script>(${resource("files")})(${resource("bridge")});</script>"
        }

        // Documents of bundles

        /** A script that defines `OnvoGame.mount`. */
        private fun script(
            source: ByteArray,
            start: Int,
            nonce: String,
        ): ByteArray {
            val page = PageOutput(source.size - start)
            page.markup(head(scriptPolicy(nonce), nonce) + "<body style=\"margin:0;overflow:hidden\"><script nonce=\"$nonce\">")
            page.code(source, start)
            page.code("\n;(${resource("bridge")})(OnvoGame.mount);".encodeToByteArray())
            page.markup("</script>")
            return page.toByteArray()
        }

        /** An exported site with its files inside, as servers sent it before games had archives. */
        private fun export(
            source: ByteArray,
            start: Int,
            nonce: String,
        ): ByteArray {
            val policy =
                "default-src 'none'; base-uri 'none'; form-action 'none'; " +
                    "script-src 'unsafe-inline' 'wasm-unsafe-eval' blob: data:; style-src 'unsafe-inline' blob: data:; " +
                    "connect-src blob: data:; img-src blob: data:; font-src blob: data:; media-src blob: data:; worker-src blob:"
            val page = PageOutput(source.size - start)
            page.markup(head(policy, nonce) + "<style>body{margin:0}</style><script>")
            page.code("(${resource("boot")})(JSON.parse(".encodeToByteArray())
            page.quoted(source, start)
            page.code("),${resource("bridge")});".encodeToByteArray())
            page.markup("</script>")
            return page.toByteArray()
        }

        /**
         * Inside a frame, a game's own viewport tag means nothing and text keeps its size. At the top
         * level of a phone both would change the layout, so the page keeps the one viewport of the player.
         */
        private fun head(
            policy: String,
            nonce: String,
        ) = "<!doctype html><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width, initial-scale=1, " +
            "maximum-scale=1, user-scalable=no, viewport-fit=cover\">" +
            "<meta http-equiv=\"Content-Security-Policy\" content=\"$policy\">" +
            "<style>html{-webkit-text-size-adjust:100%;text-size-adjust:100%}</style>" +
            "<script nonce=\"$nonce\">$viewportGuard</script>"

        internal const val viewportGuard =
            "(()=>{const{content}=document.querySelector('meta[name=viewport]');" +
                "new MutationObserver(records=>{for(const{addedNodes}of records)for(const node of addedNodes)" +
                "if(node.localName==='meta'&&/^viewport$/i.test(node.name)&&node.content!==content)node.content=content;" +
                "}).observe(document.head,{childList:true})})()"

        private val byteOrderMark = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())
        private val exportMark = "ONVO-HTML/1\n".encodeToByteArray()

        private fun ByteArray.startsWith(
            prefix: ByteArray,
            start: Int = 0,
        ) = size - start >= prefix.size && prefix.indices.all { this[start + it] == prefix[it] }

        private fun resource(name: String): String {
            val stream = GamePage::class.java.getResourceAsStream("/onvo/play/$name.js") ?: throw PlayError("missing")
            return stream.use { it.readBytes() }.decodeToString()
        }
    }
}

/** The bytes of a page. Code goes in so that nothing in it can end the script element around it. */
private class PageOutput(
    expected: Int,
) {
    // Room for the markup and the bridge, so that a large game is not copied again and again.
    private val output = ByteArrayOutputStream(expected + expected / 16 + (32 shl 10))

    fun markup(text: String) = output.write(text.encodeToByteArray())

    /** `</script` would end the element early. Written with a backslash it means the same in JavaScript. */
    fun code(
        source: ByteArray,
        start: Int = 0,
    ) {
        var copied = start
        var index = start
        while (index + closingTag.size <= source.size) {
            if (!isClosingTag(source, index)) {
                index += 1
                continue
            }
            output.write(source, copied, index - copied)
            output.write(harmlessTag)
            index += closingTag.size
            copied = index
        }
        output.write(source, copied, source.size - copied)
    }

    /** `JSON.stringify` of UTF-8 text, with `<` escaped so that no markup inside it can matter. */
    fun quoted(
        source: ByteArray,
        start: Int,
    ) {
        output.write('"'.code)
        for (index in start until source.size) {
            val byte = source[index].toInt()
            // Everything outside ASCII is negative and stays as it is.
            val escape = if (byte in 0..127) escapes[byte] else null
            if (escape == null) output.write(byte) else output.write(escape)
        }
        output.write('"'.code)
    }

    fun toByteArray(): ByteArray = output.toByteArray()

    private companion object {
        val closingTag = "</script".encodeToByteArray()
        val harmlessTag = "<\\/script".encodeToByteArray()

        // Setting bit 5 lowercases ASCII letters. `<` and `/` have it already.
        fun isClosingTag(
            source: ByteArray,
            index: Int,
        ) = source[index] == closingTag[0] &&
            source[index + 1] == closingTag[1] &&
            (2 until closingTag.size).all { source[index + it].toInt() or 0x20 == closingTag[it].toInt() }

        val escapes =
            Array(128) { code ->
                when (code.toChar()) {
                    '"' -> "\\\""
                    '\\' -> "\\\\"
                    '\b' -> "\\b"
                    '\u000C' -> "\\f"
                    '\n' -> "\\n"
                    '\r' -> "\\r"
                    '\t' -> "\\t"
                    '<' -> "\\u003c"
                    else -> if (code < 0x20) "\\u" + code.toString(16).padStart(4, '0') else null
                }?.encodeToByteArray()
            }
    }
}
