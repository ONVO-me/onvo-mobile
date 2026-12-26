package me.onvo.upload

import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import me.onvo.upload.cdn.CdnException
import me.onvo.upload.cdn.GameCdn
import me.onvo.upload.files.GameReader
import me.onvo.upload.files.GameSource
import me.onvo.upload.files.ImportException
import me.onvo.upload.files.ImportFolder
import me.onvo.upload.files.ImportedGame

/** Opens what the system picker returned. */
fun interface SourceOpener {
    /** @throws IOException when the files can not be read any more. */
    fun open(files: PickedFiles): GameSource
}

/** Who is signed in, as far as an upload cares. */
sealed interface UploadOwner {
    /** Not known yet: the app has just started. */
    data object Unknown : UploadOwner

    data object Nobody : UploadOwner

    data class Member(
        val id: String,
    ) : UploadOwner
}

/**
 * The [GameUploads] of the app. Lives as long as the process.
 *
 * @param root a private folder that no backup contains.
 */
class UploadCenter(
    root: File,
    private val scope: CoroutineScope,
    private val opener: SourceOpener,
    private val server: UploadServer,
    private val cdn: GameCdn,
    owners: Flow<UploadOwner>,
    /** Every time the network comes back. */
    connections: Flow<Unit>,
    private val sleep: suspend (Duration) -> Unit = { delay(it) },
) : GameUploads {
    private val shelf = ImportFolder.Shelf(root)
    private val reader = GameReader(shelf)

    /** Checked, but not sent yet. */
    private val waiting = ConcurrentHashMap<String, ImportedGame>()

    private val state = MutableStateFlow<GameUpload?>(null)
    override val current: StateFlow<GameUpload?> = state.asStateFlow()

    /** The upload that [state] describes. */
    private class Active(
        val folder: ImportFolder,
        @Volatile var record: UploadRecord,
    ) {
        @Volatile var delivery: GameDelivery? = null
        var job: Job? = null
    }

    private var owner: UploadOwner = UploadOwner.Unknown

    /** Read from the threads that report progress. */
    @Volatile private var active: Active? = null

    /** Changes of [active] and [owner] come from several places and touch the disk. */
    private val gate = Mutex()
    private val firstOwner = CompletableDeferred<Unit>()

    init {
        scope.launch {
            owners.collect {
                gate.withLock {
                    use(it)
                    firstOwner.complete(Unit)
                }
            }
        }
        scope.launch { connections.collect { active?.delivery?.wake() } }
    }

    // Files

    override suspend fun check(
        files: PickedFiles,
        entry: String?,
    ): CheckResult {
        val source =
            try {
                withContext(Dispatchers.IO) { opener.open(files) }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                return CheckResult.Refused("", ImportException.of(error).refusal)
            }
        return try {
            // Startup recovery and account changes clean the same shelf. Keep
            // each import protected until its folder is registered in waiting.
            gate.withLock {
                val game = reader.read(source, entry)
                waiting[game.folder.id] = game
                CheckResult.Ready(CheckedGame(game.folder.id, game.fileName, game.source, game.size, game.suggestedTitle))
            }
        } catch (error: ImportException) {
            CheckResult.Refused(source.name, error.refusal)
        }
    }

    override fun discard(game: CheckedGame) {
        val files = waiting.remove(game.id) ?: return
        scope.launch(Dispatchers.IO) { files.folder.delete() }
    }

    // Upload

    override fun start(
        game: CheckedGame,
        target: UploadTarget,
    ) {
        scope.launch {
            firstOwner.await()
            gate.withLock {
                val member = owner as? UploadOwner.Member ?: return@withLock
                if (state.value?.isRunning == true) return@withLock
                val files = waiting.remove(game.id) ?: return@withLock
                val old = active
                val (project, title) =
                    when (target) {
                        is UploadTarget.NewGame -> target.id to target.listing.title
                        is UploadTarget.Project -> target.id to target.title
                    }
                val new = target as? UploadTarget.NewGame
                val cover =
                    new?.cover?.let { picture ->
                        withContext(Dispatchers.IO) { keep(picture, files.folder) }
                    }
                val record =
                    UploadRecord(
                        owner = member.id,
                        project = project,
                        title = title,
                        listing = new?.let { UploadRecord.Listing.of(it.listing) },
                        cover = cover,
                        fileName = files.fileName,
                        source = files.source,
                        files = files.files.map { UploadRecord.Stored(it.path, it.bytes, it.file.name) },
                    )
                val upload = Active(files.folder, record)
                active = upload
                run(upload)
                withContext(Dispatchers.IO) { old?.folder?.delete() }
            }
        }
    }

    /** Without room for it the game is worth more than its picture. */
    private fun keep(
        picture: ByteArray,
        folder: ImportFolder,
    ): String? = try {
        folder.place().apply { writeBytes(picture) }.name
    } catch (_: IOException) {
        null
    }

    override fun goOn() {
        scope.launch {
            gate.withLock {
                val upload = active ?: return@withLock
                val shown = state.value
                when {
                    shown?.isRunning == true -> upload.delivery?.wake()
                    shown?.phase !is GameUpload.Phase.Done -> run(upload)
                }
            }
        }
    }

    override fun stop() {
        scope.launch {
            gate.withLock {
                val upload = active ?: return@withLock
                if (state.value?.isRunning != true) return@withLock
                upload.job?.cancelAndJoin()
                // It may have arrived in the last moment.
                if (state.value?.phase is GameUpload.Phase.Done) return@withLock
                show(upload, GameUpload.Phase.Stopped)
                remember(upload) { copy(isStopped = true) }
            }
        }
    }

    override fun forget() {
        scope.launch { gate.withLock { drop() } }
    }

    private suspend fun drop() {
        val upload = active ?: return
        active = null
        upload.job?.cancelAndJoin()
        state.value = null
        withContext(Dispatchers.IO) { upload.folder.delete() }
    }

    private fun run(upload: Active) {
        show(upload, if (upload.record.isNew) GameUpload.Phase.Creating else GameUpload.Phase.Preparing(0f))
        upload.job =
            scope.launch {
                val phase =
                    try {
                        GameUpload.Phase.Done(send(upload))
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        GameUpload.Phase.Failed(textKey(error))
                    }
                // Nothing of the archive or its key is left behind.
                if (phase is GameUpload.Phase.Done) withContext(Dispatchers.IO) { upload.folder.delete() }
                show(upload, phase)
            }
    }

    private suspend fun send(upload: Active): Int {
        remember(upload) { copy(isStopped = false) }
        val shipment =
            GameShipment(
                files = upload.record.files(upload.folder),
                archive = upload.folder.file(UploadRecord.ARCHIVE),
                server = server,
                cdn = cdn,
                packed = upload.record.packed,
                keep = { packed -> save(upload) { copy(packed = packed) } },
                sleep = sleep,
            )
        val creation: suspend () -> Unit = { create(upload) }
        val delivery =
            GameDelivery(
                create = creation.takeIf { upload.record.isNew },
                shipment = shipment,
                report = { phase, rest -> show(upload, phase, rest) },
            )
        upload.delivery = delivery
        try {
            return delivery.send(upload.record.project)
        } finally {
            upload.delivery = null
        }
    }

    /** Each part is only done once, however often this has to be tried. */
    private suspend fun create(upload: Active) {
        upload.record.listing?.let { listing ->
            server.create(UploadTarget.NewGame(upload.record.project, listing.manifest)).orThrow()
            remember(upload) { copy(listing = null) }
        }
        upload.record.cover?.let { name ->
            val picture =
                withContext(Dispatchers.IO) {
                    upload.folder
                        .file(name)
                        .takeIf(File::isFile)
                        ?.readBytes()
                }
            if (picture != null) server.setCover(upload.record.project, picture).orThrow()
            remember(upload) { copy(cover = null) }
        }
    }

    private fun show(
        upload: Active,
        phase: GameUpload.Phase,
        rest: UploadRest? = null,
    ) {
        state.update { old ->
            // The upload may have been forgotten while this was on its way.
            if (active !== upload) return@update old
            GameUpload(upload.record.game(upload.folder), upload.record.project, upload.record.title, phase, rest)
        }
    }

    private suspend fun remember(
        upload: Active,
        change: UploadRecord.() -> UploadRecord,
    ) = withContext(Dispatchers.IO) { save(upload, change) }

    /** Without room for it the upload still goes on. It only can not survive the end of the app. */
    private fun save(
        upload: Active,
        change: UploadRecord.() -> UploadRecord,
    ) {
        upload.record = upload.record.change()
        try {
            upload.record.save(upload.folder)
        } catch (_: IOException) {
            return
        }
    }

    // Account

    private suspend fun use(next: UploadOwner) {
        if (next == owner) return
        val before = owner
        owner = next
        // A login that is only being read again changes nothing.
        if (next == UploadOwner.Unknown) return
        if (before is UploadOwner.Member) {
            drop()
            waiting.values
                .toList()
                .also { waiting.clear() }
                .forEach { withContext(Dispatchers.IO) { it.folder.delete() } }
        }
        val kept =
            withContext(Dispatchers.IO) {
                val mine =
                    (next as? UploadOwner.Member)?.let { member ->
                        shelf.folders().firstNotNullOfOrNull { folder ->
                            UploadRecord.load(folder)?.takeIf { it.owner == member.id }?.let { Active(folder, it) }
                        }
                    }
                shelf.clean(keep = waiting.keys + setOfNotNull(mine?.folder?.id))
                mine
            } ?: return
        active = kept
        if (kept.record.isStopped) show(kept, GameUpload.Phase.Stopped) else run(kept)
    }

    internal companion object {
        private const val SLOW = "studio.upload.error.slow"

        fun textKey(error: Throwable): String = when (error) {
            is ImportException -> error.problem.textKey
            is CdnException -> if (error.reason == CdnException.Reason.Slow) SLOW else "studio.upload.error.storage"
            is UnusableArchive -> "studio.upload.error.storage"
            is ServerException -> StudioProblem.textKey(error.error)
            is IOException -> ImportException.of(error).problem.textKey
            else -> "studio.error.server"
        }
    }
}
