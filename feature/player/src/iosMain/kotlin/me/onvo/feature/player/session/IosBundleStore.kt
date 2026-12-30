@file:OptIn(
    kotlinx.cinterop.ExperimentalForeignApi::class,
    kotlinx.cinterop.BetaInteropApi::class,
    kotlinx.coroutines.ExperimentalCoroutinesApi::class,
)

package me.onvo.feature.player.session

import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import me.onvo.domain.games.Game
import me.onvo.feature.player.host.IosGameDocument
import me.onvo.play.bundles.GameArchive
import me.onvo.play.contract.PlayError
import platform.CoreCrypto.CCCrypt
import platform.CoreCrypto.CCHmac
import platform.CoreCrypto.CCKeyDerivationPBKDF
import platform.CoreCrypto.CC_SHA1_DIGEST_LENGTH
import platform.CoreCrypto.CC_SHA256
import platform.CoreCrypto.CC_SHA256_DIGEST_LENGTH
import platform.CoreCrypto.kCCAlgorithmAES
import platform.CoreCrypto.kCCEncrypt
import platform.CoreCrypto.kCCKeySizeAES256
import platform.CoreCrypto.kCCOptionECBMode
import platform.CoreCrypto.kCCPBKDF2
import platform.CoreCrypto.kCCPRFHmacAlgSHA1
import platform.CoreCrypto.kCCSuccess
import platform.CoreCrypto.kCCHmacAlgSHA1
import platform.Foundation.NSCachesDirectory
import platform.Foundation.NSData
import platform.Foundation.NSDate
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileModificationDate
import platform.Foundation.NSFileSize
import platform.Foundation.NSHTTPURLResponse
import platform.Foundation.NSLock
import platform.Foundation.NSMutableURLRequest
import platform.Foundation.NSNumber
import platform.Foundation.NSURL
import platform.Foundation.NSURLRequest
import platform.Foundation.NSURLRequestReloadIgnoringLocalCacheData
import platform.Foundation.NSURLSession
import platform.Foundation.NSURLSessionConfiguration
import platform.Foundation.NSURLSessionTask
import platform.Foundation.NSURLSessionTaskDelegateProtocol
import platform.Foundation.NSUserDomainMask
import platform.Foundation.create
import platform.Foundation.dataTaskWithRequest
import platform.Foundation.dataWithContentsOfFile
import platform.Foundation.timeIntervalSince1970
import platform.Foundation.writeToFile
import platform.darwin.NSObject
import platform.posix.memcpy
import platform.posix.size_tVar
import platform.zlib.Z_NO_FLUSH
import platform.zlib.Z_OK
import platform.zlib.Z_STREAM_END
import platform.zlib.inflate
import platform.zlib.inflateEnd
import platform.zlib.inflateInit2_
import platform.zlib.z_stream

/**
 * Disk-cached iOS game bundle & archive store under `NSCachesDirectory/onvo-play`, matching
 * Android/JVM [DevicePlayLauncher] + `BundleStore`:
 * - Stores verified single-file bundles AND unpacked multi-file archives on disk keyed by SHA-256.
 * - Unpacks both ONVO WinZip AE-2 encrypted archives (`GameArchive`: AES-256-CTR + PBKDF2-HMAC-SHA1
 *   + HMAC-SHA1-80 via Darwin `CommonCrypto`) AND standard `.zip` archives (`stored` + streaming
 *   `deflate` via Darwin `platform.zlib`).
 * - Enforces HTTPS-only cancellable downloads, strict ZIP/AE-2 bounds, symlink/traversal rejection,
 *   concurrent-install deduplication, and active-document eviction protection.
 */
internal class IosBundleStore(
    private val capacityBytes: Long = 256L shl 20,
) {
    private val fm = NSFileManager.defaultManager
    private val lock = Mutex()
    private val ioDispatcher = Dispatchers.IO.limitedParallelism(2)
    private val json = Json { ignoreUnknownKeys = true }

    private val inFlightLock = Mutex()
    private val inFlight = mutableMapOf<String, CompletableDeferred<IosGameDocument>>()

    private val activeLock = NSLock()
    private val activeCounts = mutableMapOf<String, Int>()

    private val rootDir: String by lazy {
        val caches =
            (fm.URLsForDirectory(NSCachesDirectory, NSUserDomainMask).firstOrNull() as? NSURL)?.path
                ?: "/tmp"
        "$caches/onvo-play".also { ensureDir(it) }
    }

    private fun acquireDigest(digest: String): () -> Unit {
        activeLock.lock()
        activeCounts[digest] = (activeCounts[digest] ?: 0) + 1
        activeLock.unlock()
        var released = false
        return {
            activeLock.lock()
            if (!released) {
                released = true
                val next = (activeCounts[digest] ?: 1) - 1
                if (next <= 0) activeCounts.remove(digest) else activeCounts[digest] = next
            }
            activeLock.unlock()
        }
    }

    private fun activeSnapshot(): Set<String> {
        activeLock.lock()
        try {
            return activeCounts.keys.toSet()
        } finally {
            activeLock.unlock()
        }
    }

    suspend fun contains(digest: String): Boolean = withContext(ioDispatcher) {
        if (!isDigest(digest)) return@withContext false
        val dir = entryDir(digest)
        fm.fileExistsAtPath("$dir/bundle.html") ||
            fm.fileExistsAtPath("$dir/files/index.html") ||
            fm.fileExistsAtPath("$dir/files/game.js")
    }

    suspend fun storedDocument(
        digest: String,
        title: String,
    ): IosGameDocument? = withContext(ioDispatcher) {
        if (!isDigest(digest)) return@withContext null
        lock.withLock {
            val dir = entryDir(digest)
            val filesDir = "$dir/files"
            if (fm.fileExistsAtPath("$filesDir/index.html")) {
                touch(dir)
                val html = readBytes("$filesDir/index.html")?.decodeToString() ?: return@withLock null
                return@withLock IosGameDocument(html = html, title = title, filesDir = filesDir, onClose = acquireDigest(digest))
            }
            if (fm.fileExistsAtPath("$filesDir/game.js")) {
                touch(dir)
                val script = readBytes("$filesDir/game.js")?.decodeToString() ?: return@withLock null
                return@withLock IosGameDocument(
                    html = wrapScriptHtml(script),
                    title = title,
                    filesDir = filesDir,
                    onClose = acquireDigest(digest),
                )
            }
            val bundle = readBytes("$dir/bundle.html") ?: return@withLock null
            touch(dir)
            IosGameDocument(html = bundle.decodeToString(), title = title, filesDir = null, onClose = acquireDigest(digest))
        }
    }

    /** Downloads, verifies SHA-256, decrypts, and unpacks a WinZip AE-2 [GameArchive] onto disk. */
    suspend fun installArchive(
        archive: GameArchive,
        digest: String,
        title: String,
        progress: (Double) -> Unit = {},
    ): IosGameDocument = withContext(ioDispatcher) {
        archive.validate()
        storedDocument(digest, title)?.let { return@withContext it }

        // Deduplicate concurrent installs for the same digest so two launches never race on `.draft-<digest>`.
        var owner = false
        val deferred =
            inFlightLock.withLock {
                inFlight[digest]?.takeIf { !it.isCompleted } ?: CompletableDeferred<IosGameDocument>().also {
                    inFlight[digest] = it
                    owner = true
                }
            }
        if (!owner) {
            return@withContext try {
                deferred.await()
                storedDocument(digest, title) ?: throw PlayError("missing")
            } catch (t: Throwable) {
                throw t
            }
        }

        try {
            storedDocument(digest, title)?.let { existing ->
                deferred.complete(existing)
                return@withContext existing
            }
            if (archive.size <= 0L || archive.size > MAX_DOWNLOAD_BYTES || archive.plainBytes < 0L || archive.plainBytes > MAX_ZIP_BYTES) {
                throw PlayError("too_large")
            }
            val rawArchive = fetchHttpsBytes(archive.url, maxBytes = MAX_DOWNLOAD_BYTES) ?: throw PlayError.offline
            progress(0.7)
            if (rawArchive.size.toLong() != archive.size || sha256Hex(rawArchive) != archive.sha256.lowercase()) {
                throw PlayError("wrong_release")
            }
            val plain = decryptWinZipAe2(rawArchive, archive.key, archive.plainBytes)
            progress(0.9)
            lock.withLock {
                val target = entryDir(digest)
                val draft = "$rootDir/.draft-$digest"
                fm.removeItemAtPath(draft, null)
                val filesDir = "$draft/files"
                ensureDir(filesDir)
                var offset = 0L
                for (file in archive.files) {
                    val len = file.bytes
                    if (len < 0L || offset + len > plain.size.toLong()) throw PlayError("wrong_release")
                    val safeRel = sanitizeRelativePath(file.path) ?: throw PlayError("wrong_release")
                    val dest = "$filesDir/$safeRel"
                    ensureParentDir(dest)
                    writeBytes(dest, plain.copyOfRange(offset.toInt(), (offset + len).toInt()))
                    offset += len
                }
                fm.removeItemAtPath(target, null)
                fm.moveItemAtPath(draft, toPath = target, error = null)
                evictIfNeeded(keepDigest = digest)
            }
            progress(1.0)
            val doc = storedDocument(digest, title) ?: throw PlayError("missing")
            deferred.complete(doc)
            doc
        } catch (t: Throwable) {
            deferred.completeExceptionally(t)
            throw t
        } finally {
            withContext(NonCancellable) {
                inFlightLock.withLock {
                    if (inFlight[digest] === deferred) inFlight.remove(digest)
                }
            }
        }
    }

    /** Stores a single-file bundle OR unpacks a plain `.zip` bundle onto disk. */
    suspend fun storeBundle(
        bytes: ByteArray,
        digest: String?,
        title: String,
    ): IosGameDocument = withContext(ioDispatcher) {
        if (bytes.size.toLong() > MAX_DOWNLOAD_BYTES) throw PlayError("too_large")
        val expected = digest?.trim()?.lowercase()?.takeIf(::isDigest)
        if (expected != null && sha256Hex(bytes) != expected) {
            throw PlayError("wrong_release")
        }
        val isZip =
            bytes.size >= 4 &&
                bytes[0] == 0x50.toByte() &&
                bytes[1] == 0x4B.toByte() &&
                bytes[2] == 0x03.toByte() &&
                bytes[3] == 0x04.toByte()
        if (expected == null) {
            return@withContext if (isZip) {
                val tempKey = "tmp-${sha256Hex(bytes).take(16)}"
                unpackStandardZipToDisk(bytes, tempKey, title)
            } else {
                IosGameDocument(html = normalizeBundleHtml(bytes), title = title, filesDir = null)
            }
        }
        if (isZip) {
            return@withContext unpackStandardZipToDisk(bytes, expected, title)
        }
        val html = normalizeBundleHtml(bytes)
        lock.withLock {
            val target = entryDir(expected)
            ensureDir(target)
            writeBytes("$target/bundle.html", html.encodeToByteArray())
            evictIfNeeded(keepDigest = expected)
        }
        IosGameDocument(html = html, title = title, filesDir = null, onClose = acquireDigest(expected))
    }

    /** Attempts to parse an `archive.json` manifest fetched from CDN/web; returns null if not valid JSON. */
    fun tryParseArchive(bytes: ByteArray): GameArchive? =
        runCatching { json.decodeFromString<GameArchive>(bytes.decodeToString()) }.getOrNull()

    suspend fun size(game: Game): Long? = withContext(ioDispatcher) {
        val digest = game.sha256.trim().lowercase().takeIf(::isDigest) ?: return@withContext null
        val dir = entryDir(digest)
        if (!fm.fileExistsAtPath(dir)) return@withContext null
        directorySize(dir)
    }

    suspend fun remove(game: Game): Boolean = withContext(ioDispatcher) {
        val digest = game.sha256.trim().lowercase().takeIf(::isDigest) ?: return@withContext false
        if (digest in activeSnapshot()) return@withContext false
        lock.withLock {
            val dir = entryDir(digest)
            if (!fm.fileExistsAtPath(dir)) return@withLock false
            fm.removeItemAtPath(dir, null)
        }
    }

    // -----------------------------------------------------------------------
    // WinZip AE-2 Decryption (AES-256-CTR + PBKDF2-HMAC-SHA1 + HMAC-SHA1-80)
    // -----------------------------------------------------------------------

    private fun decryptWinZipAe2(
        raw: ByteArray,
        key: String,
        plainBytes: Long,
    ): ByteArray {
        if (plainBytes < 0L || plainBytes > MAX_ZIP_BYTES) throw PlayError("wrong_release")
        val dataOffset = locateAe2Data(raw, plainBytes)
        val cipherStart = dataOffset + 18L
        val cipherEnd = cipherStart + plainBytes
        if (dataOffset < 0L || cipherEnd + 10L > raw.size.toLong()) throw PlayError("wrong_release")
        val off = dataOffset.toInt()
        val cStart = cipherStart.toInt()
        val cEnd = cipherEnd.toInt()

        val salt = raw.copyOfRange(off, off + 16)
        val verifier = raw.copyOfRange(off + 16, off + 18)
        val tag = raw.copyOfRange(cEnd, cEnd + 10)

        val derived = pbkdf2HmacSha1(key.encodeToByteArray(), salt, rounds = 1000, length = 66)
        val aesKey = derived.copyOfRange(0, 32)
        val hmacKey = derived.copyOfRange(32, 64)
        val expectedVerifier = derived.copyOfRange(64, 66)
        if (!constantTimeEquals(verifier, expectedVerifier)) throw PlayError("wrong_release")

        val ciphertext = raw.copyOfRange(cStart, cEnd)
        val computedTag = hmacSha1(hmacKey, ciphertext).copyOf(10)
        if (!constantTimeEquals(tag, computedTag)) throw PlayError("wrong_release")

        return aes256WinZipCtr(aesKey, ciphertext)
    }

    private fun locateAe2Data(
        raw: ByteArray,
        plainBytes: Long,
    ): Long {
        if (raw.size < 22) throw PlayError("wrong_release")
        val tailStart = maxOf(0, raw.size - 1024)
        var eocd = -1
        for (i in raw.size - 22 downTo tailStart) {
            if (u32(raw, i) == 0x06054B50L && i.toLong() + 22L + u16(raw, i + 20).toLong() == raw.size.toLong()) {
                eocd = i
                break
            }
        }
        if (eocd < 0) throw PlayError("wrong_release")
        val cdOffset = u32(raw, eocd + 16)
        if (cdOffset < 0L || cdOffset + 46L > eocd.toLong() || u32(raw, cdOffset.toInt()) != 0x02014B50L) {
            throw PlayError("wrong_release")
        }
        val cd = cdOffset.toInt()
        val method = u16(raw, cd + 10)
        val compSize = u32(raw, cd + 20)
        val uncompSize = u32(raw, cd + 24)
        if (method != 99 || uncompSize != plainBytes || compSize != plainBytes + 28L) throw PlayError("wrong_release")
        val localOffset = u32(raw, cd + 42)
        if (localOffset < 0L || localOffset + 30L > raw.size.toLong() || u32(raw, localOffset.toInt()) != 0x04034B50L) {
            throw PlayError("wrong_release")
        }
        val lo = localOffset.toInt()
        val nameLen = u16(raw, lo + 26).toLong()
        val extraLen = u16(raw, lo + 28).toLong()
        return localOffset + 30L + nameLen + extraLen
    }

    private fun pbkdf2HmacSha1(
        password: ByteArray,
        salt: ByteArray,
        rounds: Int,
        length: Int,
    ): ByteArray {
        val out = ByteArray(length)
        password.usePinned { pPin ->
            salt.usePinned { sPin ->
                out.usePinned { oPin ->
                    val status =
                        CCKeyDerivationPBKDF(
                            algorithm = kCCPBKDF2,
                            password = pPin.addressOf(0),
                            passwordLen = password.size.convert(),
                            salt = sPin.addressOf(0).reinterpret(),
                            saltLen = salt.size.convert(),
                            prf = kCCPRFHmacAlgSHA1,
                            rounds = rounds.toUInt(),
                            derivedKey = oPin.addressOf(0).reinterpret(),
                            derivedKeyLen = length.convert(),
                        )
                    if (status != kCCSuccess) throw PlayError("wrong_release")
                }
            }
        }
        return out
    }

    private fun hmacSha1(
        key: ByteArray,
        data: ByteArray,
    ): ByteArray {
        val mac = ByteArray(CC_SHA1_DIGEST_LENGTH)
        key.usePinned { kPin ->
            data.usePinned { dPin ->
                mac.usePinned { mPin ->
                    CCHmac(
                        algorithm = kCCHmacAlgSHA1,
                        key = kPin.addressOf(0),
                        keyLength = key.size.convert(),
                        data = if (data.isEmpty()) null else dPin.addressOf(0),
                        dataLength = data.size.convert(),
                        macOut = mPin.addressOf(0),
                    )
                }
            }
        }
        return mac
    }

    /** WinZip AE-2 CTR mode: 128-bit little-endian counter starting at 1, encrypted via AES-256-ECB. */
    private fun aes256WinZipCtr(
        aesKey: ByteArray,
        input: ByteArray,
    ): ByteArray {
        val out = input.copyOf()
        val chunkBlocks = 4096 // 64 KiB per ECB call
        val counters = ByteArray(chunkBlocks * 16)
        val keystream = ByteArray(chunkBlocks * 16)
        var counter = 1L
        var offset = 0
        while (offset < out.size) {
            val remaining = out.size - offset
            val blocks = minOf(chunkBlocks, (remaining + 15) / 16)
            val byteLen = blocks * 16
            for (b in 0 until blocks) {
                val base = b * 16
                val c = counter++
                for (i in 0 until 8) counters[base + i] = ((c ushr (i * 8)) and 0xFF).toByte()
                for (i in 8 until 16) counters[base + i] = 0
            }
            aes256EcbEncrypt(aesKey, counters, keystream, byteLen)
            val xorLen = minOf(remaining, byteLen)
            for (i in 0 until xorLen) {
                out[offset + i] = (out[offset + i].toInt() xor keystream[i].toInt()).toByte()
            }
            offset += xorLen
        }
        return out
    }

    private fun aes256EcbEncrypt(
        key: ByteArray,
        input: ByteArray,
        output: ByteArray,
        length: Int,
    ) {
        memScoped {
            val moved = alloc<size_tVar>()
            key.usePinned { kPin ->
                input.usePinned { iPin ->
                    output.usePinned { oPin ->
                        val status =
                            CCCrypt(
                                op = kCCEncrypt,
                                alg = kCCAlgorithmAES,
                                options = kCCOptionECBMode,
                                key = kPin.addressOf(0),
                                keyLength = kCCKeySizeAES256.convert(),
                                iv = null,
                                dataIn = iPin.addressOf(0),
                                dataInLength = length.convert(),
                                dataOut = oPin.addressOf(0),
                                dataOutAvailable = output.size.convert(),
                                dataOutMoved = moved.ptr,
                            )
                        if (status != kCCSuccess) throw PlayError("wrong_release")
                    }
                }
            }
        }
    }

    // -----------------------------------------------------------------------
    // Standard PKZIP (.zip) Unpacking via Darwin zlib (stored + streaming deflate)
    // -----------------------------------------------------------------------

    private suspend fun unpackStandardZipToDisk(
        zip: ByteArray,
        key: String,
        title: String,
    ): IosGameDocument {
        val entries = readZipEntries(zip)
        val dir = entryDir(key)
        val draft = "$rootDir/.draft-$key"
        val filesDir = "$dir/files"
        lock.withLock {
            fm.removeItemAtPath(draft, null)
            val draftFiles = "$draft/files"
            ensureDir(draftFiles)
            for ((path, content) in entries) {
                val dest = "$draftFiles/$path"
                ensureParentDir(dest)
                writeBytes(dest, content)
            }
            fm.removeItemAtPath(dir, null)
            fm.moveItemAtPath(draft, toPath = dir, error = null)
            evictIfNeeded(keepDigest = key)
        }
        val html =
            readBytes("$filesDir/index.html")?.decodeToString()
                ?: readBytes("$filesDir/game.js")?.let { wrapScriptHtml(it.decodeToString()) }
                ?: throw PlayError("missing")
        return IosGameDocument(html = html, title = title, filesDir = filesDir, onClose = acquireDigest(key))
    }

    private fun readZipEntries(zip: ByteArray): List<Pair<String, ByteArray>> {
        if (zip.size < 22) throw PlayError("wrong_release")
        var eocd = -1
        val minStart = maxOf(0, zip.size - 65557)
        for (i in zip.size - 22 downTo minStart) {
            if (u32(zip, i) == 0x06054B50L && i.toLong() + 22L + u16(zip, i + 20).toLong() == zip.size.toLong()) {
                eocd = i
                break
            }
        }
        if (eocd < 0) throw PlayError("wrong_release")
        val count = u16(zip, eocd + 10)
        if (count > MAX_ZIP_ENTRIES) throw PlayError("too_large")
        var pos = u32(zip, eocd + 16)
        val out = mutableListOf<Pair<String, ByteArray>>()
        var totalBytes = 0L
        repeat(count) {
            if (pos < 0L || pos + 46L > zip.size.toLong()) throw PlayError("wrong_release")
            val p = pos.toInt()
            if (u32(zip, p) != 0x02014B50L) throw PlayError("wrong_release")
            val method = u16(zip, p + 10)
            val compSize = u32(zip, p + 20)
            val uncompSize = u32(zip, p + 24)
            val nameLen = u16(zip, p + 28).toLong()
            val extraLen = u16(zip, p + 30).toLong()
            val commentLen = u16(zip, p + 32).toLong()
            val externalAttrs = u32(zip, p + 38)
            val localOffset = u32(zip, p + 42)
            if (pos + 46L + nameLen + extraLen + commentLen > zip.size.toLong()) throw PlayError("wrong_release")
            val rawName = zip.copyOfRange(p + 46, (pos + 46L + nameLen).toInt()).decodeToString()
            pos += 46L + nameLen + extraLen + commentLen

            // Reject Unix symlinks (S_IFLNK = 0120000 = 0xA000 in upper 16 bits of external attributes).
            val unixMode = ((externalAttrs ushr 16) and 0xF000L)
            if (unixMode == 0xA000L) throw PlayError("wrong_release")
            if (rawName.endsWith("/")) return@repeat

            val safe = sanitizeRelativePath(rawName) ?: throw PlayError("wrong_release")
            if (uncompSize < 0L || compSize < 0L) throw PlayError("wrong_release")
            val remainingBudget = MAX_ZIP_BYTES - totalBytes
            if (uncompSize > remainingBudget) throw PlayError("too_large")
            if (localOffset < 0L || localOffset + 30L > zip.size.toLong()) throw PlayError("wrong_release")
            val lo = localOffset.toInt()
            if (u32(zip, lo) != 0x04034B50L) throw PlayError("wrong_release")
            val lNameLen = u16(zip, lo + 26).toLong()
            val lExtraLen = u16(zip, lo + 28).toLong()
            val dataStart = localOffset + 30L + lNameLen + lExtraLen
            if (dataStart < 0L || dataStart + compSize > zip.size.toLong()) throw PlayError("wrong_release")
            val slice = zip.copyOfRange(dataStart.toInt(), (dataStart + compSize).toInt())
            val decoded =
                when (method) {
                    0 -> {
                        if (slice.size.toLong() > remainingBudget) throw PlayError("too_large")
                        slice
                    }
                    8 -> rawInflate(slice, remainingBudget)
                    else -> throw PlayError("wrong_release")
                }
            totalBytes += decoded.size.toLong()
            if (totalBytes > MAX_ZIP_BYTES) throw PlayError("too_large")
            out += safe to decoded
        }
        return out
    }

    /**
     * Streaming raw deflate decompressor using 64 KiB output chunks.
     * Requires `Z_STREAM_END` and strictly enforces [maxBytes] on actual decompressed output
     * (immune to forged central-directory uncompressed sizes / zip bombs).
     */
    private fun rawInflate(
        compressed: ByteArray,
        maxBytes: Long,
    ): ByteArray {
        if (compressed.isEmpty()) return ByteArray(0)
        val cap = maxBytes.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        val chunk = ByteArray(65_536)
        val parts = mutableListOf<ByteArray>()
        var total = 0
        memScoped {
            val stream = alloc<z_stream>()
            if (inflateInit2_(stream.ptr, -15, "1.2.11", sizeOfZStream()) != Z_OK) {
                throw PlayError("wrong_release")
            }
            try {
                compressed.usePinned { inPin ->
                    stream.next_in = inPin.addressOf(0).reinterpret()
                    stream.avail_in = compressed.size.toUInt()
                    chunk.usePinned { outPin ->
                        while (true) {
                            stream.next_out = outPin.addressOf(0).reinterpret()
                            stream.avail_out = chunk.size.toUInt()
                            val res = inflate(stream.ptr, Z_NO_FLUSH)
                            val produced = chunk.size - stream.avail_out.toInt()
                            if (produced > 0) {
                                if (total + produced > cap) throw PlayError("too_large")
                                parts += chunk.copyOf(produced)
                                total += produced
                            }
                            when (res) {
                                Z_STREAM_END -> break
                                Z_OK -> {
                                    if (produced == 0 && stream.avail_in == 0u) throw PlayError("wrong_release")
                                }
                                else -> throw PlayError("wrong_release")
                            }
                        }
                    }
                }
            } finally {
                inflateEnd(stream.ptr)
            }
        }
        if (parts.isEmpty()) return ByteArray(0)
        if (parts.size == 1) return parts[0]
        val out = ByteArray(total)
        var cursor = 0
        for (part in parts) {
            part.copyInto(out, cursor)
            cursor += part.size
        }
        return out
    }

    private fun sizeOfZStream(): Int = kotlinx.cinterop.sizeOf<z_stream>().toInt()

    // -----------------------------------------------------------------------
    // Disk & LRU Helpers
    // -----------------------------------------------------------------------

    private fun entryDir(digest: String): String = "$rootDir/$digest"

    private fun ensureDir(path: String) {
        if (!fm.fileExistsAtPath(path)) {
            fm.createDirectoryAtPath(path, withIntermediateDirectories = true, attributes = null, error = null)
        }
    }

    private fun ensureParentDir(filePath: String) {
        val parent = filePath.substringBeforeLast('/', "")
        if (parent.isNotEmpty()) ensureDir(parent)
    }

    private fun readBytes(path: String): ByteArray? =
        NSData.dataWithContentsOfFile(path)?.toByteArray()

    private fun writeBytes(
        path: String,
        bytes: ByteArray,
    ) {
        val data =
            bytes.usePinned { pinned ->
                NSData.create(
                    bytes = if (bytes.isEmpty()) null else pinned.addressOf(0),
                    length = bytes.size.toULong(),
                )
            }
        data.writeToFile(path, atomically = true)
    }

    private fun touch(path: String) {
        fm.setAttributes(mapOf(NSFileModificationDate to NSDate()), ofItemAtPath = path, error = null)
    }

    private fun directorySize(dir: String): Long {
        val enumerator = fm.enumeratorAtPath(dir) ?: return 0L
        var total = 0L
        while (true) {
            val rel = enumerator.nextObject() as? String ?: break
            val attrs = fm.attributesOfItemAtPath("$dir/$rel", error = null)
            total += (attrs?.get(NSFileSize) as? NSNumber)?.longLongValue ?: 0L
        }
        return total
    }

    private fun evictIfNeeded(keepDigest: String) {
        val active = activeSnapshot()
        val children = fm.contentsOfDirectoryAtPath(rootDir, error = null)?.filterIsInstance<String>().orEmpty()
        data class Entry(val name: String, val size: Long, val mtime: Double)
        val entries =
            children
                .filter { !it.startsWith(".") }
                .map { name ->
                    val path = "$rootDir/$name"
                    val attrs = fm.attributesOfItemAtPath(path, error = null)
                    val date = attrs?.get(NSFileModificationDate) as? NSDate
                    Entry(name, directorySize(path), date?.timeIntervalSince1970 ?: 0.0)
                }.sortedBy { it.mtime }
        var total = entries.sumOf { it.size }
        for (entry in entries) {
            if (total <= capacityBytes) break
            if (entry.name == keepDigest || entry.name in active) continue
            if (fm.removeItemAtPath("$rootDir/${entry.name}", error = null)) {
                total -= entry.size
            }
        }
    }

    private fun normalizeBundleHtml(bytes: ByteArray): String {
        val text = bytes.decodeToString()
        val trimmed = text.trimStart('\uFEFF').trimStart()
        return if (trimmed.startsWith("<!doctype", ignoreCase = true) || trimmed.startsWith("<html", ignoreCase = true)) {
            text
        } else {
            wrapScriptHtml(text)
        }
    }

    private fun wrapScriptHtml(script: String): String {
        val safeScript = SCRIPT_CLOSE_REGEX.replace(script, "<\\/script")
        return "<!doctype html><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width,initial-scale=1,maximum-scale=1,user-scalable=no,viewport-fit=cover\">" +
            "<body style=\"margin:0;overflow:hidden\"><script>$safeScript</script></body>"
    }

    companion object {
        private const val MAX_ZIP_BYTES = 128L shl 20
        private const val MAX_DOWNLOAD_BYTES = 128L shl 20
        private const val MAX_ZIP_ENTRIES = 2048
        private val SCRIPT_CLOSE_REGEX = Regex("</script", RegexOption.IGNORE_CASE)

        private val httpsRedirectGuard =
            object : NSObject(), NSURLSessionTaskDelegateProtocol {
                override fun URLSession(
                    session: NSURLSession,
                    task: NSURLSessionTask,
                    willPerformHTTPRedirection: NSHTTPURLResponse,
                    newRequest: NSURLRequest,
                    completionHandler: (NSURLRequest?) -> Unit,
                ) {
                    val allowed = newRequest.URL?.scheme?.lowercase() == "https"
                    completionHandler(if (allowed) newRequest else null)
                }
            }

        private val downloadSession: NSURLSession by lazy {
            val config =
                NSURLSessionConfiguration.ephemeralSessionConfiguration().apply {
                    HTTPShouldSetCookies = false
                    URLCache = null
                    timeoutIntervalForRequest = 15.0
                    timeoutIntervalForResource = 60.0
                }
            NSURLSession.sessionWithConfiguration(config, delegate = httpsRedirectGuard, delegateQueue = null)
        }

        /** Cancellable, HTTPS-only download with size cap and timeout (never blocks Main). */
        suspend fun fetchHttpsBytes(
            urlString: String,
            maxBytes: Long = MAX_DOWNLOAD_BYTES,
        ): ByteArray? {
            val nsUrl = NSURL.URLWithString(urlString) ?: return null
            if (nsUrl.scheme?.lowercase() != "https") return null
            return suspendCancellableCoroutine { cont ->
                val req =
                    NSMutableURLRequest.requestWithURL(
                        URL = nsUrl,
                        cachePolicy = NSURLRequestReloadIgnoringLocalCacheData,
                        timeoutInterval = 15.0,
                    )
                val task =
                    downloadSession.dataTaskWithRequest(req) { data, response, error ->
                        if (!cont.isActive) return@dataTaskWithRequest
                        if (error != null) {
                            cont.resume(null)
                            return@dataTaskWithRequest
                        }
                        val http = response as? NSHTTPURLResponse
                        if (http == null || http.statusCode !in 200L..299L) {
                            cont.resume(null)
                            return@dataTaskWithRequest
                        }
                        if (data == null) {
                            cont.resume(null)
                            return@dataTaskWithRequest
                        }
                        if (data.length.toLong() > maxBytes) {
                            cont.resumeWithException(PlayError("too_large"))
                            return@dataTaskWithRequest
                        }
                        cont.resume(data.toByteArray())
                    }
                cont.invokeOnCancellation { task.cancel() }
                task.resume()
            }
        }

        fun isDigest(value: String): Boolean =
            value.length == 64 && value.all { it in '0'..'9' || it in 'a'..'f' }

        fun sanitizeRelativePath(raw: String): String? {
            val trimmed = raw.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("/") || trimmed.length > 256) return null
            if (trimmed.any { it < ' ' || it in "\\?#%:" }) return null
            val parts = trimmed.split('/')
            if (parts.any { it.isEmpty() || it == "." || it == ".." }) return null
            return parts.joinToString("/")
        }

        fun sha256Hex(bytes: ByteArray): String {
            val digest = ByteArray(CC_SHA256_DIGEST_LENGTH)
            bytes.usePinned { inPin ->
                digest.usePinned { outPin ->
                    CC_SHA256(
                        if (bytes.isEmpty()) null else inPin.addressOf(0),
                        bytes.size.toUInt(),
                        outPin.addressOf(0).reinterpret(),
                    )
                }
            }
            return buildString(digest.size * 2) {
                for (b in digest) {
                    val v = b.toInt() and 0xFF
                    append("0123456789abcdef"[v ushr 4])
                    append("0123456789abcdef"[v and 0x0F])
                }
            }
        }

        fun mimeTypeOf(path: String): String = when (path.substringAfterLast('.', "").lowercase()) {
            "html", "htm" -> "text/html; charset=utf-8"
            "js", "mjs" -> "text/javascript; charset=utf-8"
            "css" -> "text/css; charset=utf-8"
            "json" -> "application/json"
            "wasm" -> "application/wasm"
            "png" -> "image/png"
            "jpg", "jpeg" -> "image/jpeg"
            "svg" -> "image/svg+xml"
            "webp" -> "image/webp"
            "gif" -> "image/gif"
            "mp3" -> "audio/mpeg"
            "ogg", "opus" -> "audio/ogg"
            "wav" -> "audio/wav"
            "m4a" -> "audio/mp4"
            "mp4" -> "video/mp4"
            "webm" -> "video/webm"
            "woff" -> "font/woff"
            "woff2" -> "font/woff2"
            "ttf" -> "font/ttf"
            "otf" -> "font/otf"
            "glb" -> "model/gltf-binary"
            "gltf" -> "model/gltf+json"
            "txt" -> "text/plain; charset=utf-8"
            else -> "application/octet-stream"
        }

        private fun u16(b: ByteArray, o: Int): Int =
            (b[o].toInt() and 0xFF) or ((b[o + 1].toInt() and 0xFF) shl 8)

        private fun u32(b: ByteArray, o: Int): Long =
            (b[o].toLong() and 0xFF) or
                ((b[o + 1].toLong() and 0xFF) shl 8) or
                ((b[o + 2].toLong() and 0xFF) shl 16) or
                ((b[o + 3].toLong() and 0xFF) shl 24)

        private fun constantTimeEquals(a: ByteArray, b: ByteArray): Boolean {
            if (a.size != b.size) return false
            var diff = 0
            for (i in a.indices) diff = diff or (a[i].toInt() xor b[i].toInt())
            return diff == 0
        }

        private fun NSData.toByteArray(): ByteArray {
            val len = length.toInt()
            if (len <= 0) return ByteArray(0)
            val out = ByteArray(len)
            out.usePinned { pinned -> memcpy(pinned.addressOf(0), bytes, length) }
            return out
        }
    }
}
