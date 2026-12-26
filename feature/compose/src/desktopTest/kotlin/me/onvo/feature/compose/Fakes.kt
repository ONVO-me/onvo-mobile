package me.onvo.feature.compose

import java.lang.reflect.Proxy
import java.nio.file.Files
import kotlin.time.Instant
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import me.onvo.core.error.AppError
import me.onvo.core.error.Refusal
import me.onvo.core.paging.Page
import me.onvo.core.paging.PageSource
import me.onvo.core.result.AppResult
import me.onvo.domain.games.Game
import me.onvo.domain.games.GameCreator
import me.onvo.domain.games.GameManifest
import me.onvo.domain.games.GamesRepository
import me.onvo.domain.media.Gif
import me.onvo.domain.media.GifRepository
import me.onvo.domain.media.UploadKind
import me.onvo.domain.media.UploadedFile
import me.onvo.domain.media.UploadsRepository
import me.onvo.domain.people.Author
import me.onvo.domain.posts.Post
import me.onvo.domain.posts.PostAttachment
import me.onvo.domain.posts.PostChange
import me.onvo.domain.posts.PostDraft
import me.onvo.domain.posts.PostsRepository
import me.onvo.domain.session.MemberPermissions
import me.onvo.domain.session.SessionState
import me.onvo.domain.session.SessionStore
import me.onvo.domain.stories.StoriesRepository
import me.onvo.domain.stories.StoryParcel
import me.onvo.domain.stories.StoryPublishResult
import me.onvo.domain.stories.StoryTray
import me.onvo.feature.compose.logic.SavedPost
import me.onvo.feature.compose.store.Shelf
import me.onvo.feature.compose.story.SavedStory
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toOkioPath

/** Stands for everything a test does not ask for. */
internal inline fun <reified T : Any> unused(): T = Proxy.newProxyInstance(
    T::class.java.classLoader,
    arrayOf(T::class.java),
) { _, method, _ -> error("${method.name} is not part of this test") } as T

internal val Mia = Author(id = "1", username = "mia", displayName = "Mia")

internal class FakeSession(
    author: Author? = Mia,
    isPlus: Boolean = false,
) : SessionStore by unused() {
    override val state =
        MutableStateFlow(
            if (author ==
                null
            ) {
                SessionState.SignedOut
            } else {
                SessionState.Member(author, MemberPermissions(isPlus = isPlus))
            },
        )
}

/** @property answers one for each attempt to publish, the last one again and again. */
internal class FakePosts(
    var answers: MutableList<AppResult<Post, AppError>> = mutableListOf(),
) : PostsRepository by unused() {
    val calls = mutableListOf<String>()
    val drafts = mutableListOf<PostDraft>()
    val quotes = mutableListOf<Pair<String, String>>()
    val announced = mutableListOf<PostChange>()
    var own: () -> AppResult<Page<Post>, AppError> = { AppResult.success(Page(emptyList())) }
    var known: Post? = null
    var loaded: AppResult<Post, AppError> = AppResult.failure(refusal(404))

    private fun next(): AppResult<Post, AppError> = if (answers.size > 1) answers.removeAt(0) else answers.first()

    override suspend fun create(draft: PostDraft): AppResult<Post, AppError> {
        calls += "send"
        drafts += draft
        return next()
    }

    override suspend fun quote(
        messageId: String,
        body: String,
        photo: PostAttachment.Photo?,
    ): AppResult<Post, AppError> {
        calls += "quote"
        quotes += messageId to body
        return next()
    }

    override fun byUser(
        user: String,
        includeReplies: Boolean,
    ): PageSource<Post> = PageSource {
        calls += "find"
        own()
    }

    override fun announce(change: PostChange) {
        announced += change
    }

    override fun peek(postId: String): Post? = known?.takeIf { it.postId == postId }

    override suspend fun load(postId: String): AppResult<Post, AppError> = loaded
}

internal class FakeUploads(
    var answers: MutableList<AppResult<UploadedFile, AppError>> =
        mutableListOf(AppResult.success(UploadedFile("u1", "https://cdn/u1", "image/jpeg"))),
) : UploadsRepository by unused() {
    val kinds = mutableListOf<UploadKind>()

    override suspend fun upload(
        picture: ByteArray,
        kind: UploadKind,
        onProgress: (Float) -> Unit,
    ): AppResult<UploadedFile, AppError> {
        kinds += kind
        onProgress(0.5f)
        return if (answers.size > 1) answers.removeAt(0) else answers.first()
    }
}

internal class FakeStories(
    var tray0: StoryTray = StoryTray(isLoaded = true),
    var answers: MutableList<StoryPublishResult> = mutableListOf(StoryPublishResult.Published(persistentListOf("s1"))),
) : StoriesRepository by unused() {
    override val tray = MutableStateFlow(tray0)
    val parcels = mutableListOf<StoryParcel>()

    override suspend fun refresh(reason: StoriesRepository.Reason) = Unit

    override suspend fun publish(
        parcel: StoryParcel,
        me: String?,
    ): StoryPublishResult {
        parcels += parcel
        return if (answers.size > 1) answers.removeAt(0) else answers.first()
    }
}

internal class FakeGames(
    vararg games: Game,
) : GamesRepository by unused() {
    val all = games.associateBy { it.id }.toMutableMap()
    var isKnown = true

    override fun peek(id: String): Game? = all[id].takeIf { isKnown }

    override suspend fun load(id: String): AppResult<Game, AppError> =
        all[id]?.let { AppResult.success(it) } ?: AppResult.failure(refusal(404))
}

internal class FakeGifs : GifRepository {
    override val isAvailable = true

    override suspend fun search(
        query: String,
        offset: Int,
    ): AppResult<List<Gif>, AppError> = AppResult.success(emptyList())

    override suspend fun download(gif: Gif): AppResult<ByteArray, AppError> = AppResult.success(byteArrayOf(7))
}

internal fun game(
    id: String = "pixel-run",
    title: String = "Pixel Run",
    capacity: Int = 4,
) = Game(
    id = id,
    version = 3,
    manifest = GameManifest(title = title, online = capacity > 1, capacity = capacity),
    creator = "mia",
    creatorProfile = GameCreator("1", "Mia"),
)

/** An answer of the server that refuses. 0 is a lost connection. */
internal fun refusal(
    status: Int,
    message: String? = null,
): AppError {
    val refusal = Refusal(status, "invalid_request", message)
    return when (status) {
        0 -> AppError.Network.Timeout()
        401 -> AppError.Auth.SessionExpired(refusal = refusal)
        409 -> AppError.Network.Conflict(message, refusal = refusal)
        429 -> AppError.Network.RateLimited(refusal = refusal)
        in 500..599 -> AppError.Network.ServerError(status, refusal = refusal)
        else -> AppError.Network.ClientError(status, message, refusal = refusal)
    }
}

internal fun post(
    text: String,
    at: Instant,
    quoting: String? = null,
) = Post(id = "m", postId = "p", quoteId = quoting, body = text, author = Mia, createdAt = at)

internal fun newFolder(): Path = Files
    .createTempDirectory("compose")
    .toFile()
    .apply { deleteOnExit() }
    .toOkioPath()

internal fun postShelf(
    io: CoroutineDispatcher,
    folder: Path = newFolder(),
    now: () -> Long = { 1_000 },
) = Shelf(FileSystem.SYSTEM, folder, SavedPost.serializer(), io, SavedPost::files, now = now)

internal fun storyShelf(
    io: CoroutineDispatcher,
    folder: Path = newFolder(),
    now: () -> Long = { 1_000 },
) = Shelf(FileSystem.SYSTEM, folder, SavedStory.serializer(), io, SavedStory::files, now = now)
