package me.onvo.data.build

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.io.IOException
import kotlinx.io.buffered
import kotlinx.io.files.FileSystem
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readByteArray
import kotlinx.serialization.Serializable
import me.onvo.data.api.ApiJson
import me.onvo.domain.build.BuildRepository
import me.onvo.domain.build.GamePlan
import me.onvo.domain.games.GameCategory

/**
 * Keeps the plan and its picture on this phone, for one account. The plan of somebody else is
 * thrown away. A disk that refuses costs the draft and nothing else.
 *
 * @param folder null keeps nothing.
 */
class PlanKeeper(
    private val folder: Path?,
    private val io: CoroutineDispatcher,
    private val account: () -> String?,
    private val files: FileSystem = SystemFileSystem,
) {
    @Serializable
    private class File(
        /** Null for a plan that a guest began. It belongs to whoever signs in next. */
        val owner: String? = null,
        val plan: Plan,
    )

    private val turn = Mutex()

    private suspend fun file(): File? = read(PLAN)?.let {
        try {
            ApiJson.decodeFromString<File>(it.decodeToString())
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    /** After a sign-out nothing of that account stays on this phone. What a guest planned does. */
    suspend fun leave() {
        turn.withLock {
            val owner = file()?.owner
            if (owner != null && owner != account()) erase()
        }
    }

    suspend fun load(): BuildRepository.SavedPlan? = turn.withLock {
        val file = file() ?: return null
        val account = account()
        if (file.owner != null && file.owner != account) {
            // Without an account nobody knows yet who this is. The plan is only not shown.
            if (account != null) erase()
            return null
        }
        val picture = if (file.plan.hasPicture) read(PICTURE) else null
        BuildRepository.SavedPlan(file.plan.toGamePlan().copy(hasPicture = picture != null), picture)
    }

    suspend fun save(
        plan: GamePlan,
        picture: ByteArray?,
    ) {
        turn.withLock {
            if (plan.isEmpty) return erase()
            if (!plan.hasPicture) write(PICTURE, null) else if (picture != null) write(PICTURE, picture)
            write(PLAN, ApiJson.encodeToString(File(account(), Plan(plan))).encodeToByteArray())
        }
    }

    private suspend fun erase() {
        write(PLAN, null)
        write(PICTURE, null)
    }

    private suspend fun read(name: String): ByteArray? = disk(name) { file ->
        if (files.exists(file)) files.source(file).buffered().use { it.readByteArray() } else null
    }

    /** Null deletes it. */
    private suspend fun write(
        name: String,
        bytes: ByteArray?,
    ) {
        disk(name) { file ->
            if (bytes == null) return@disk files.delete(file, mustExist = false)
            file.parent?.let { files.createDirectories(it) }
            // Written beside it first, so that a process that ends halfway leaves the old one.
            val draft = Path("$file.new")
            files.sink(draft).buffered().use { it.write(bytes) }
            files.atomicMove(draft, file)
        }
    }

    private suspend fun <T> disk(
        name: String,
        body: (Path) -> T?,
    ): T? {
        val folder = folder ?: return null
        return withContext(io) {
            try {
                body(Path(folder, name))
            } catch (_: IOException) {
                null
            }
        }
    }

    private companion object {
        const val PLAN = "plan.json"
        const val PICTURE = "picture"
    }
}

@Serializable
private class Plan(
    val idea: String = "",
    val reference: Reference? = null,
    val hasPicture: Boolean = false,
    val answers: Map<String, String> = emptyMap(),
    val seen: List<String> = emptyList(),
    val saves: String? = null,
    val title: String = "",
    val category: String = "",
    val capacity: Int = 8,
    val guests: Boolean = true,
    val gameId: String? = null,
    val hasProject: Boolean = false,
) {
    @Serializable
    class Reference(
        val id: String,
        val title: String? = null,
        val cover: String? = null,
        val creator: String? = null,
    )

    constructor(plan: GamePlan) : this(
        idea = plan.idea,
        reference = plan.reference?.let { Reference(it.id, it.title, it.cover, it.creator) },
        hasPicture = plan.hasPicture,
        answers = plan.answers.mapKeys { it.key.wire },
        seen = plan.seen.map { it.wire },
        saves = plan.saves?.wire,
        title = plan.title,
        category = plan.category.wire,
        capacity = plan.capacity,
        guests = plan.guests,
        gameId = plan.gameId,
        hasProject = plan.hasProject,
    )

    fun toGamePlan() = GamePlan(
        idea = idea,
        reference = reference?.let { GamePlan.Reference(it.id, it.title, it.cover, it.creator) },
        hasPicture = hasPicture,
        answers = answers.mapNotNull { (topic, answer) -> topic(topic)?.let { it to answer } }.toMap(),
        seen = seen.mapNotNullTo(LinkedHashSet(), ::topic),
        saves = GamePlan.Saves.entries.firstOrNull { it.wire == saves },
        title = title,
        category = GameCategory.of(category) ?: GameCategory.Adventure,
        capacity = capacity.coerceIn(GamePlan.players),
        guests = guests,
        gameId = gameId,
        hasProject = hasProject,
    )

    private fun topic(wire: String) = GamePlan.Topic.entries.firstOrNull { it.wire == wire }
}
