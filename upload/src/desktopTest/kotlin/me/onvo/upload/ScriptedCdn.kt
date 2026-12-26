package me.onvo.upload

import java.io.IOException
import java.security.MessageDigest
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import me.onvo.upload.cdn.CdnAnswer
import me.onvo.upload.cdn.CdnPermit
import me.onvo.upload.cdn.CdnRequest
import me.onvo.upload.cdn.CdnTransport
import me.onvo.upload.cdn.GameCdn

/** A CDN that keeps what arrives, checks it like the real one, and fails where a test says so. */
class ScriptedCdn {
    enum class Call { Open, Piece, Complete, State }

    sealed interface Trouble {
        /** The request never arrives. */
        data object Unreachable : Trouble

        /** The request does its work, and the answer gets lost. */
        data object LostAnswer : Trouble

        data class Status(
            val code: Int,
        ) : Trouble
    }

    private class Upload(
        val id: String,
        val sha: String,
        val size: Long,
    ) {
        var data = ByteArray(0)
        val chunks = LinkedHashMap<Int, Pair<Int, String>>()
        var status = "receiving"
        var checks = 0
    }

    private val uploads = ArrayList<Upload>()
    private val tokens = HashMap<String, String>()
    private val troubles = HashMap<Call, ArrayDeque<Trouble>>()
    private val calls = ArrayList<Call>()
    private val pieces = ArrayList<Int>()

    var pieceBytes = 1000

    /** How often the check is not finished yet. */
    var checksNeeded = 2

    /** Every new permit is for an address like this. */
    var address = GameCdn.ADDRESS

    /** Runs with every request before it is answered. */
    var onCall: suspend (Call) -> Unit = {}

    var permits = 0
        private set

    /** What no honest client sends. */
    val complaints = ArrayList<String>()

    /** One for each archive. */
    val archives: Int get() = synchronized(this) { uploads.size }
    val received: List<Call> get() = synchronized(this) { calls.toList() }

    /** Where the pieces began, in the order they were kept. */
    val starts: List<Int> get() = synchronized(this) { pieces.toList() }

    fun next(
        call: Call,
        vararg trouble: Trouble,
    ) = synchronized(this) { troubles.getOrPut(call) { ArrayDeque() } += trouble }

    fun end(status: String) = synchronized(this) { uploads.last().status = status }

    /** Damages what arrived. */
    fun mixUp() = synchronized(this) { uploads.last().chunks.let { it[0] = it.getValue(0).first to "0".repeat(64) } }

    fun endTokens() = synchronized(this) { tokens.clear() }

    fun permit(
        sha: String,
        size: Long,
    ): CdnPermit = synchronized(this) {
        val upload = uploads.firstOrNull { it.sha == sha } ?: Upload("up_${uploads.size + 1}", sha, size).also { uploads += it }
        permits += 1
        tokens["token-$permits"] = upload.id
        CdnPermit(upload.id, "token-$permits", address)
    }

    fun holds(
        id: String,
        sha: String,
    ): Boolean = synchronized(this) { uploads.any { it.id == id && it.sha == sha && it.status == "ready" } }

    val transport =
        CdnTransport { request, progress ->
            val call = call(request)
            onCall(call)
            currentCoroutineContext().ensureActive()
            val trouble =
                synchronized(this) {
                    calls += call
                    troubles[call]?.removeFirstOrNull()
                }
            when (trouble) {
                Trouble.Unreachable -> throw IOException("unreachable")
                is Trouble.Status -> CdnAnswer(trouble.code, "")
                Trouble.LostAnswer -> {
                    answer(call, request)
                    throw IOException("lost")
                }
                null -> {
                    progress((request.slice?.size ?: 0) / 2)
                    answer(call, request)
                }
            }
        }

    private fun call(request: CdnRequest): Call = when (request.method) {
        "PUT" -> Call.Piece
        "GET" -> Call.State
        else -> if (request.url.endsWith("/complete")) Call.Complete else Call.Open
    }

    private fun answer(
        call: Call,
        request: CdnRequest,
    ): CdnAnswer = synchronized(this) {
        val id = tokens[request.headers["Authorization"].orEmpty().removePrefix("Bearer ")]
        val upload = uploads.firstOrNull { it.id == id } ?: return CdnAnswer(401, "")
        if (call != Call.Open && "/${upload.id}" !in request.url) complaints += "other upload"
        when (call) {
            Call.Open -> Unit
            Call.Piece -> return piece(upload, request)
            Call.Complete -> {
                if (upload.status != "receiving") return CdnAnswer(409, "")
                val isWhole = upload.data.size.toLong() == upload.size && sha(upload.data) == upload.sha
                if (!isWhole) complaints += "wrong archive"
                upload.status = if (isWhole) "processing" else "failed"
            }
            Call.State -> {
                upload.checks += 1
                if (upload.status == "processing" && upload.checks > checksNeeded) upload.status = "ready"
            }
        }
        val chunks =
            upload.chunks.entries.joinToString(
                ",",
            ) { (at, chunk) -> """"$at":{"bytes":${chunk.first},"sha256":"${chunk.second}"}""" }
        val file = """{"id":"file_1","name":"game.zip","size":${upload.size},"received":${upload.data.size},"chunks":{$chunks}}"""
        CdnAnswer(200, """{"upload":{"id":"${upload.id}","status":"${upload.status}","chunkBytes":$pieceBytes,"files":[$file]}}""")
    }

    private fun piece(
        upload: Upload,
        request: CdnRequest,
    ): CdnAnswer {
        var data = ByteArray(0)
        checkNotNull(request.slice).read { part, count -> data += part.copyOf(count) }
        val start = request.headers["Upload-Offset"]?.toInt() ?: -1
        val sha = sha(data)
        if (request.headers["Upload-Checksum"] != sha) {
            complaints += "checksum"
            return CdnAnswer(422, "")
        }
        val known = upload.chunks[start]
        if (known != null) {
            // The same piece again, because its answer got lost.
            if (known.second != sha) {
                complaints += "other bytes"
                return CdnAnswer(409, "")
            }
        } else {
            if (start != upload.data.size || upload.status != "receiving") return CdnAnswer(409, "")
            upload.data += data
            upload.chunks[start] = data.size to sha
            pieces += start
        }
        return CdnAnswer(200, """{"received":${start + data.size}}""")
    }

    companion object {
        fun sha(data: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(data).joinToString("") { "%02x".format(it) }
    }
}
