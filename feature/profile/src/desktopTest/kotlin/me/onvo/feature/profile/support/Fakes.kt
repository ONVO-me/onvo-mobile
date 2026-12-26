package me.onvo.feature.profile.support

import java.lang.reflect.Proxy
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import kotlinx.collections.immutable.toPersistentSet
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import me.onvo.core.error.AppError
import me.onvo.core.paging.Page
import me.onvo.core.paging.PageSource
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.core.state.LoadState
import me.onvo.domain.account.AccountDetails
import me.onvo.domain.account.AccountLink
import me.onvo.domain.account.AccountPreferences
import me.onvo.domain.account.AccountRepository
import me.onvo.domain.account.PreferencesRepository
import me.onvo.domain.account.PreferencesState
import me.onvo.domain.account.ProfileUpdate
import me.onvo.domain.games.Game
import me.onvo.domain.games.GameCategory
import me.onvo.domain.games.GameCreator
import me.onvo.domain.games.GameManifest
import me.onvo.domain.games.GameQuery
import me.onvo.domain.games.GamesRepository
import me.onvo.domain.live.AccountTopics
import me.onvo.domain.live.LiveUpdates
import me.onvo.domain.media.UploadKind
import me.onvo.domain.media.UploadedFile
import me.onvo.domain.media.UploadsRepository
import me.onvo.domain.membership.MembershipRepository
import me.onvo.domain.membership.MembershipStatus
import me.onvo.domain.people.Author
import me.onvo.domain.people.FollowsRepository
import me.onvo.domain.people.PeopleRepository
import me.onvo.domain.people.Profile
import me.onvo.domain.people.Relationships
import me.onvo.domain.play.NowPlaying
import me.onvo.domain.play.PlayCenter
import me.onvo.domain.posts.Category
import me.onvo.domain.posts.EngagementRepository
import me.onvo.domain.posts.Engagements
import me.onvo.domain.posts.Post
import me.onvo.domain.posts.PostChange
import me.onvo.domain.posts.PostsRepository
import me.onvo.domain.rooms.ProfileRoom
import me.onvo.domain.rooms.RoomsRepository
import me.onvo.domain.session.SessionState
import me.onvo.domain.session.SessionStore
import me.onvo.domain.stories.StoriesRepository
import me.onvo.domain.stories.StoryTray

/** Everything a test does not use. A call says which part was missing. */
inline fun <reified T : Any> unused(): T =
    Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { proxy, method, args ->
        when (method.name) {
            "hashCode" -> System.identityHashCode(proxy)
            "equals" -> proxy === args?.firstOrNull()
            "toString" -> "unused ${T::class.simpleName}"
            else -> error("${T::class.simpleName}.${method.name} is not part of this test")
        }
    } as T

val offline: AppResult<Nothing, AppError> = AppResult.Failure(AppError.Network.NoConnection())
val done: EmptyResult<AppError> = AppResult.Success(Unit)

fun <T> pageOf(vararg items: T): PageSource<T> = PageSource { AppResult.Success(Page(items.toList().toImmutableList(), null)) }

fun sampleGame(
    id: String,
    creator: String,
    pinned: Boolean = false,
    plays: Int = 5,
) = Game(
    id = id,
    version = 1,
    manifest = GameManifest(title = id, category = GameCategory.Racing),
    creator = creator,
    creatorProfile = GameCreator("4"),
    pinned = pinned,
    plays = plays,
)

class FakePeople : PeopleRepository by unused() {
    val known = MutableStateFlow<Map<String, Profile>>(emptyMap())
    var answer: AppResult<Profile, AppError> = offline
    var similar: List<Author> = emptyList()
    var general: List<Author> = emptyList()
    val loads = mutableListOf<String>()

    fun put(profile: Profile) {
        known.value += mapOf(profile.id to profile, profile.username to profile)
    }

    override fun peek(user: String) = known.value[user]

    override fun observe(user: String): Flow<Profile?> = known.map { it[user] }

    override suspend fun load(user: String): AppResult<Profile, AppError> {
        loads += user
        return answer.also { if (it is AppResult.Success) put(it.value) }
    }

    override suspend fun suggested(
        limit: Int,
        similarTo: String?,
    ): AppResult<ImmutableList<Author>, AppError> = AppResult.Success((if (similarTo != null) similar else general).toImmutableList())
}

class FakeFollows : FollowsRepository by unused() {
    override val relationships = MutableStateFlow(Relationships())
    var waiting: List<Author> = emptyList()

    fun setBusy(vararg ids: String) {
        relationships.value = relationships.value.copy(busy = ids.toList().toPersistentSet())
    }

    override fun requests(): PageSource<Author> = PageSource { AppResult.Success(Page(waiting.toImmutableList(), null)) }
}

class FakeGames : GamesRepository by unused() {
    val byCreator = mutableMapOf<String, List<Game>>()
    val asked = mutableListOf<String?>()
    var pinAnswer: EmptyResult<AppError> = done
    val pins = mutableListOf<Pair<String, Boolean>>()

    override fun games(query: GameQuery): PageSource<Game> = PageSource {
        asked += query.creator
        AppResult.Success(Page(byCreator[query.creator?.lowercase()].orEmpty().toImmutableList(), null))
    }

    override suspend fun setPinned(
        id: String,
        isPinned: Boolean,
    ): EmptyResult<AppError> {
        pins += id to isPinned
        return pinAnswer
    }

    override fun card(id: String): Flow<LoadState<Game>> = flowOf(
        byCreator.values
            .flatten()
            .firstOrNull { it.id == id }
            ?.let { LoadState.Loaded(it) } ?: LoadState.Loading,
    )
}

class FakePosts : PostsRepository by unused() {
    override val changes = MutableSharedFlow<PostChange>()
    val opened = mutableListOf<String>()

    override fun byUser(
        user: String,
        includeReplies: Boolean,
    ): PageSource<Post> = source("posts/$user")

    override fun answers(user: String): PageSource<Post> = source("answers/$user")

    override fun bookmarks(category: Category?): PageSource<Post> = source("saved")

    private fun source(name: String) = PageSource<Post> {
        opened += name
        AppResult.Success(Page(emptyList<Post>().toImmutableList(), null))
    }
}

class FakeEngagement : EngagementRepository by unused() {
    override val engagements = MutableStateFlow(Engagements())
}

class FakeStories : StoriesRepository by unused() {
    override val tray = MutableStateFlow(StoryTray())

    override suspend fun refresh(reason: StoriesRepository.Reason) = Unit
}

class FakeSession(
    start: SessionState,
) : SessionStore by unused() {
    override val state = MutableStateFlow(start)
    var refreshes = 0

    override suspend fun refresh(): EmptyResult<AppError> {
        refreshes++
        return done
    }
}

class FakeRooms : RoomsRepository by unused() {
    val room = MutableStateFlow<ProfileRoom?>(null)
    val asked = mutableListOf<String>()

    override fun liveRoomOf(member: String): Flow<ProfileRoom?> {
        asked += member
        return room
    }
}

class FakeLive : LiveUpdates by unused() {
    override fun changes(of: AccountTopics): Flow<AccountTopics> = emptyFlow()
}

class FakePlay : PlayCenter by unused() {
    override val nowPlaying = MutableStateFlow<NowPlaying?>(null)
}

class FakeAccount(
    var details: AccountDetails,
) : AccountRepository by unused() {
    var loadAnswer: AppResult<AccountDetails, AppError>? = null
    var taken = setOf<String>()
    var isOffline = false
    var updateAnswer: EmptyResult<AppError> = done
    var linksAnswer: EmptyResult<AppError> = done
    val checks = mutableListOf<String>()
    val names = mutableListOf<String>()
    val updates = mutableListOf<ProfileUpdate>()
    val links = mutableListOf<List<AccountLink>>()

    override suspend fun load(force: Boolean) = loadAnswer ?: AppResult.Success(details)

    override suspend fun checkUsername(username: String): AppResult<Boolean, AppError> {
        checks += username
        return if (isOffline) offline else AppResult.Success(username !in taken)
    }

    override suspend fun setUsername(username: String): EmptyResult<AppError> {
        if (username in taken) return AppResult.Failure(AppError.Auth.UsernameAlreadyTaken())
        names += username
        return done
    }

    override suspend fun updateProfile(changes: ProfileUpdate): EmptyResult<AppError> {
        if (updateAnswer is AppResult.Success) updates += changes
        return updateAnswer
    }

    override suspend fun setLinks(links: List<AccountLink>): EmptyResult<AppError> {
        if (linksAnswer is AppResult.Success) this.links += links
        return linksAnswer
    }
}

class FakePreferences(
    start: AccountPreferences = AccountPreferences(),
) : PreferencesRepository by unused() {
    override val preferences = MutableStateFlow(PreferencesState(shown = start))
    val badges = mutableListOf<String>()
    val privacy = mutableListOf<Boolean>()

    override suspend fun loadPreferences(force: Boolean): EmptyResult<AppError> = done

    override suspend fun setPrivate(isPrivate: Boolean): EmptyResult<AppError> = done.also { privacy += isPrivate }

    override suspend fun setCreatorBadge(badge: String): EmptyResult<AppError> = done.also { badges += badge }
}

class FakeMembership : MembershipRepository by unused() {
    override val status = MutableStateFlow<LoadState<MembershipStatus>>(LoadState.Idle)
}

class FakeUploads : UploadsRepository by unused() {
    var answer = CompletableDeferred<AppResult<UploadedFile, AppError>>()
    var onProgress: (Float) -> Unit = {}
    val kinds = mutableListOf<UploadKind>()

    override suspend fun upload(
        picture: ByteArray,
        kind: UploadKind,
        onProgress: (Float) -> Unit,
    ): AppResult<UploadedFile, AppError> {
        kinds += kind
        this.onProgress = onProgress
        return answer.await()
    }
}
