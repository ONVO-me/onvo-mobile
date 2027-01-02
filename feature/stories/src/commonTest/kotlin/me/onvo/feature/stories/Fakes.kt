package me.onvo.feature.stories

import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.domain.people.Author
import me.onvo.domain.session.MemberPermissions
import me.onvo.domain.session.SessionState
import me.onvo.domain.session.SessionStore
import me.onvo.domain.stories.StoriesRepository
import me.onvo.domain.stories.Story
import me.onvo.domain.stories.StoryComment
import me.onvo.domain.stories.StoryMutes
import me.onvo.domain.stories.StoryOpening
import me.onvo.domain.stories.StoryParcel
import me.onvo.domain.stories.StoryPublishResult
import me.onvo.domain.stories.StoryPublishing
import me.onvo.domain.stories.StoryTray
import me.onvo.domain.stories.StoryViewer
import me.onvo.feature.stories.viewer.PictureSaving
import me.onvo.feature.stories.viewer.StoryDesk

val epoch = Instant.fromEpochSeconds(1_800_000_000)

fun author(id: String) = Author(id, "user$id", "Person $id")

fun story(
    id: String,
    person: String = id,
    seen: Boolean = false,
    endsIn: Duration = 10.hours,
) = Story(
    id = id,
    user = author(person),
    imageUrl = "https://example.com/$id.jpg",
    createdAt = epoch,
    expiresAt = epoch + endsIn,
    seen = seen,
)

val notFound = AppResult.Failure(AppError.Network.ClientError(404))
val offline = AppResult.Failure(AppError.Network.NoConnection())
val refused = AppResult.Failure(AppError.Network.ClientError(403))

/** The wall clock of a test. It moves with the virtual time. */
@OptIn(ExperimentalCoroutinesApi::class)
fun TestScope.calendar() = object : Clock {
    override fun now(): Instant = epoch + currentTime.milliseconds
}

class FakeStories(
    vararg stories: Story,
) : StoriesRepository {
    override val tray = MutableStateFlow(StoryTray(stories.toList().toImmutableList(), isLoaded = true))
    override val failures = MutableSharedFlow<AppError>(extraBufferCapacity = 4)
    override val publishing = MutableStateFlow<StoryPublishing>(StoryPublishing.Idle)
    val watching = mutableSetOf<String>()
    val seen = mutableListOf<Pair<String, Boolean>>()
    val refreshes = mutableListOf<StoriesRepository.Reason>()
    val captions = mutableListOf<String?>()
    val sentComments = mutableListOf<String>()
    var openAnswer: AppResult<StoryOpening, AppError>? = null
    var deleteAnswer: EmptyResult<AppError> = AppResult.success(Unit)
    var captionAnswer: EmptyResult<AppError> = AppResult.success(Unit)
    var commentsAnswer: AppResult<ImmutableList<StoryComment>, AppError> = AppResult.success(persistentListOf())
    var commentAnswer: suspend (String, String?, Boolean) -> AppResult<StoryComment, AppError> = { body, _, _ ->
        AppResult.success(StoryComment("saved-$body", author("me"), body, epoch))
    }
    var likeAnswer: suspend (Boolean) -> EmptyResult<AppError> = { AppResult.success(Unit) }
    var deleteCommentAnswer: EmptyResult<AppError> = AppResult.success(Unit)
    val deletedComments = mutableListOf<String>()
    val commentLikes = mutableListOf<Boolean>()

    fun edit(
        id: String,
        change: Story.() -> Story?,
    ) {
        tray.value =
            tray.value.copy(
                stories =
                    tray.value.stories
                        .mapNotNull { if (it.id == id) it.change() else it }
                        .toImmutableList(),
            )
    }

    override suspend fun refresh(reason: StoriesRepository.Reason) {
        refreshes += reason
    }

    override fun peek(id: String): Story? = tray.value.stories.firstOrNull { it.id == id }

    override fun observe(id: String): Flow<Story?> = tray.map { peek(id) }.distinctUntilChanged()

    override suspend fun open(
        id: String,
        order: List<String>?,
    ): AppResult<StoryOpening, AppError> {
        openAnswer?.let { return it }
        val story = peek(id) ?: return notFound
        val own =
            tray.value.stories
                .filter { it.user.id == story.user.id }
                .map { it.id }
        return AppResult.success(StoryOpening(story, (order?.ifEmpty { null } ?: own).toImmutableList()))
    }

    override fun startWatching(viewer: String) {
        watching += viewer
    }

    override fun stopWatching(viewer: String) {
        watching -= viewer
    }

    override fun saw(
        id: String,
        tells: Boolean,
    ) {
        seen += id to tells
        edit(id) { copy(seen = true) }
    }

    override fun setLiked(
        id: String,
        liked: Boolean,
    ) = edit(id) { with(liked) }

    override suspend fun setCaption(
        id: String,
        caption: String?,
    ): EmptyResult<AppError> {
        captions += caption
        return captionAnswer
    }

    override suspend fun delete(id: String): EmptyResult<AppError> {
        if (deleteAnswer is AppResult.Success) edit(id) { null }
        return deleteAnswer
    }

    override suspend fun viewers(id: String): AppResult<ImmutableList<StoryViewer>, AppError> =
        AppResult.success(persistentListOf(StoryViewer(author("7"), true, epoch)))

    override suspend fun likers(id: String): AppResult<ImmutableList<StoryViewer>, AppError> = offline

    override suspend fun comments(id: String) = commentsAnswer

    override suspend fun comment(
        id: String,
        body: String,
        parentId: String?,
        replyToId: String?,
        isAnonymous: Boolean,
    ): AppResult<StoryComment, AppError> {
        sentComments += body
        return commentAnswer(body, parentId, isAnonymous)
    }

    override suspend fun deleteComment(commentId: String): EmptyResult<AppError> {
        deletedComments += commentId
        return deleteCommentAnswer
    }

    override suspend fun setCommentLiked(
        commentId: String,
        liked: Boolean,
    ): EmptyResult<AppError> {
        commentLikes += liked
        return likeAnswer(liked)
    }

    override suspend fun publish(
        parcel: StoryParcel,
        me: String?,
    ): StoryPublishResult = StoryPublishResult.Busy
}

class FakeSession(
    me: String? = "me",
    isPlus: Boolean = false,
) : SessionStore {
    override val state =
        MutableStateFlow(
            if (me == null) SessionState.Guest else SessionState.Member(author(me), MemberPermissions(isPlus = isPlus)),
        )
    override val ended = MutableStateFlow(null)
    override val isRegionBlocked = MutableStateFlow(false)
    override val notice = MutableStateFlow(null)
    override val guestAvatarUrl = MutableStateFlow(null)

    override fun lookAround() = Unit

    override fun acknowledgeEnding() = Unit

    override fun dismissNotice(id: String) = Unit

    override suspend fun refresh(): EmptyResult<AppError> = AppResult.success(Unit)

    override suspend fun checkRegion(): EmptyResult<AppError> = AppResult.success(Unit)
}

class FakeMutes(
    vararg ids: String,
) : StoryMutes {
    override val people = MutableStateFlow(ids.toSet())

    override fun set(
        userId: String,
        isMuted: Boolean,
    ) {
        people.value = if (isMuted) people.value + userId else people.value - userId
    }
}

class FakeDesk : StoryDesk {
    override var isOnline = true
    val replies = mutableListOf<Pair<String, String>>()
    var replyAnswer: suspend () -> EmptyResult<AppError> = { AppResult.success(Unit) }

    override suspend fun reply(
        story: Story,
        text: String,
    ): EmptyResult<AppError> {
        replies += story.id to text
        return replyAnswer()
    }

    override suspend fun art(story: Story): String? = "https://example.com/game.jpg"

    override suspend fun save(
        address: String,
        name: String,
    ) = PictureSaving.Done
}
