package me.onvo.feature.player.host

import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.io.SequenceInputStream
import java.util.concurrent.atomic.AtomicBoolean
import me.onvo.play.bundles.GamePage
import me.onvo.play.bundles.SmallAssetCache

/**
 * Answers every request of one page. It serves the document once and the files of its game as
 * often as the page asks. There is nothing else behind it: whatever it does not know is refused,
 * so no request of a game ever reaches the network. Requests come from several threads.
 *
 * @param scripts runs in the document before its own policy counts and before the game.
 */
internal class GameServer(
    private val page: GamePage,
    scripts: String,
    /** The game asked for its document again: it wanted to reload itself. From any thread. */
    private val onReload: () -> Unit,
) {
    private val isServed = AtomicBoolean()
    private val head = "$DOCTYPE<script>$scripts;document.currentScript.remove()</script>".encodeToByteArray()
    private val smallAssets = SmallAssetCache()

    fun answer(request: WebResourceRequest): WebResourceResponse {
        val url = request.url.toString()
        if (request.isForMainFrame) {
            if (url != GamePage.address || isServed.getAndSet(true)) {
                onReload()
                return refusal()
            }
            return document()
        }
        if (request.method != "GET" && request.method != "HEAD") return refusal()
        val range =
            request.requestHeaders.entries
                .firstOrNull { it.key.equals("Range", ignoreCase = true) }
                ?.value
        val answer = page.files?.answer(url, range) ?: return refusal()
        val body =
            when {
                request.method == "HEAD" -> empty()
                range == null && answer.status == 200 -> {
                    val cached =
                        smallAssets.getOrLoad(url, answer.count) {
                            answer.open().use { it.readBytes() }
                        }
                    if (cached != null) ByteArrayInputStream(cached) else answer.openForWebView()
                }
                else -> answer.openForWebView()
            }
        return WebResourceResponse(answer.mimeType, answer.encoding, answer.status, answer.reason, answer.webViewHeaders, body)
    }

    private fun document(): WebResourceResponse {
        val rest = ByteArrayInputStream(page.data, DOCTYPE.length, page.data.size - DOCTYPE.length)
        val headers = page.headers - "Content-Type" + ("X-DNS-Prefetch-Control" to "off")
        return WebResourceResponse("text/html", "utf-8", 200, "OK", headers, SequenceInputStream(ByteArrayInputStream(head), rest))
    }

    private fun refusal() = WebResourceResponse("text/plain", "utf-8", 403, "Forbidden", REFUSAL_HEADERS, empty())

    private fun empty(): InputStream = ByteArrayInputStream(EMPTY_BYTES)

    init {
        check(page.data.size > DOCTYPE.length && DOCTYPE.indices.all { page.data[it] == DOCTYPE[it].code.toByte() }) {
            "A page starts with its doctype"
        }
    }

    private companion object {
        const val DOCTYPE = "<!doctype html>"
        val EMPTY_BYTES = ByteArray(0)
        val REFUSAL_HEADERS = mapOf("Cache-Control" to "no-store")
    }
}
