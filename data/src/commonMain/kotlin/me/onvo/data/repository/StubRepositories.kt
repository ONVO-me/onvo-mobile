package me.onvo.data.repository

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.domain.common.PageCursor
import me.onvo.domain.common.PagedResult
import me.onvo.domain.feature.feed.Post
import me.onvo.domain.feature.feed.PostCategory
import me.onvo.domain.feature.feed.PostContent
import me.onvo.domain.feature.feed.PostThread
import me.onvo.domain.feature.messaging.InboxBucket
import me.onvo.domain.feature.messaging.InboxRules
import me.onvo.domain.feature.messaging.InboxTab
import me.onvo.domain.feature.messaging.Message
import me.onvo.domain.feature.music.Lyrics
import me.onvo.domain.feature.music.MediaTrack
import me.onvo.domain.feature.music.MusicQueue
import me.onvo.domain.feature.notifications.AppNotification
import me.onvo.domain.feature.profile.User
import me.onvo.domain.feature.profile.UserSettings
import me.onvo.domain.feature.stories.Story
import me.onvo.domain.feature.stories.StoryFeed
import me.onvo.domain.repository.AdsRepository
import me.onvo.domain.repository.BlockingRepository
import me.onvo.domain.repository.DeviceTokenRepository
import me.onvo.domain.repository.FeedRepository
import me.onvo.domain.repository.InboxPrefs
import me.onvo.domain.repository.MessagingRepository
import me.onvo.domain.repository.MusicRepository
import me.onvo.domain.repository.NotificationPrefs
import me.onvo.domain.repository.NotificationFilter
import me.onvo.domain.repository.NotificationsRepository
import me.onvo.domain.repository.ReportingRepository
import me.onvo.domain.repository.SafetySettings
import me.onvo.domain.repository.SearchRepository
import me.onvo.domain.repository.SettingsRepository
import me.onvo.domain.repository.StoriesRepository

/**
 * Phase 5 stub implementations. These satisfy the Koin DI graph so the app
 * launches and screens render — each method returns an empty success or a
 * documented `NotAvailableOnPlatform` so UI can render its empty/error state.
 *
 * Replace one repository at a time as features are wired up. The active endpoint
 * paths are documented in `ApiV3` (onvo-new-api `/v3`).
 */

class StubFeedRepository : FeedRepository {
    override suspend fun fetchTimeline(cursor: PageCursor) = AppResult.success(PagedResult.empty<Post>())

    override suspend fun fetchCategoryFeed(
        category: PostCategory,
        cursor: PageCursor,
    ) = AppResult.success(PagedResult.empty<Post>())

    override suspend fun fetchUserPosts(
        userId: String,
        cursor: PageCursor,
    ) = AppResult.success(PagedResult.empty<Post>())

    override suspend fun fetchUserReposts(
        userId: String,
        cursor: PageCursor,
    ) = AppResult.success(PagedResult.empty<Post>())

    override suspend fun fetchUserLikes(
        userId: String,
        cursor: PageCursor,
    ) = AppResult.success(PagedResult.empty<Post>())

    override suspend fun fetchPost(
        id: String,
        threadId: String?,
    ): AppResult<Post, AppError> = AppResult.failure(AppError.Local.NotFound(id))

    override suspend fun fetchThread(
        rootId: String,
        threadId: String?,
    ): AppResult<PostThread, AppError> = AppResult.failure(AppError.Local.NotFound(rootId))

    override suspend fun createPost(
        content: PostContent,
        anonymous: Boolean,
    ): AppResult<Post, AppError> = AppResult.failure(AppError.Unknown())

    override suspend fun deletePost(id: String): EmptyResult<AppError> = AppResult.success(Unit)

    override suspend fun undoDelete(id: String): EmptyResult<AppError> = AppResult.success(Unit)

    override suspend fun like(id: String): EmptyResult<AppError> = AppResult.success(Unit)

    override suspend fun unlike(id: String): EmptyResult<AppError> = AppResult.success(Unit)

    override suspend fun repost(id: String): EmptyResult<AppError> = AppResult.success(Unit)

    override suspend fun unrepost(id: String): EmptyResult<AppError> = AppResult.success(Unit)

    override suspend fun bookmark(id: String): EmptyResult<AppError> = AppResult.success(Unit)

    override suspend fun unbookmark(id: String): EmptyResult<AppError> = AppResult.success(Unit)

    override suspend fun fetchBookmarks(cursor: PageCursor) = AppResult.success(PagedResult.empty<Post>())

    override suspend fun fetchPostLikers(
        postId: String,
        cursor: PageCursor,
    ) = AppResult.success(PagedResult.empty<User>())

    override suspend fun fetchReposters(
        messageId: String,
        cursor: PageCursor,
    ) = AppResult.success(PagedResult.empty<User>())
}

class StubStoriesRepository : StoriesRepository {
    override suspend fun fetchStoriesFeed(cursor: PageCursor): AppResult<StoryFeed, AppError> = AppResult.success(StoryFeed())

    override suspend fun fetchStoryViews(
        storyId: String,
        cursor: PageCursor,
    ) = AppResult.success(
        me.onvo.domain.feature.stories.StoryViewersPage(
            viewers = persistentListOf(),
            totalCount = 0,
            nextCursor = null,
            hasMore = false,
        ),
    )

    override suspend fun markViewed(storyId: String) = AppResult.success(Unit)

    override suspend fun like(storyId: String) = AppResult.success(Unit)

    override suspend fun unlike(storyId: String) = AppResult.success(Unit)

    override suspend fun delete(storyId: String) = AppResult.success(Unit)

    override suspend fun createStory(
        imageLocalPath: String,
        caption: String?,
    ): AppResult<Story, AppError> = AppResult.failure(AppError.Unknown())
}

class StubMessagingRepository : MessagingRepository {
    override suspend fun fetchInbox(
        tab: InboxTab,
        cursor: PageCursor,
    ): AppResult<InboxBucket, AppError> = AppResult.success(InboxBucket(tab, persistentListOf(), hasMore = false))

    override suspend fun fetchConversation(
        id: String,
        cursor: PageCursor,
    ) = AppResult.success(PagedResult.empty<Message>())

    override suspend fun sendDirectMessage(
        toUserId: String,
        content: PostContent,
        anonymous: Boolean,
    ) = AppResult.success(Unit)

    override suspend fun replyToPost(
        messageId: String,
        threadId: String?,
        content: PostContent,
        anonymous: Boolean,
    ) = AppResult.success(Unit)

    override suspend fun archive(conversationId: String) = AppResult.success(Unit)

    override suspend fun unarchive(conversationId: String) = AppResult.success(Unit)

    override suspend fun mute(conversationId: String) = AppResult.success(Unit)

    override suspend fun unmute(conversationId: String) = AppResult.success(Unit)

    override suspend fun deleteConversation(conversationId: String) = AppResult.success(Unit)

    override suspend fun fetchInboxRules(): AppResult<InboxRules, AppError> = AppResult.success(InboxRules(false, false, false, null))

    override suspend fun updateInboxRules(rules: InboxRules) = AppResult.success(Unit)
}

class StubNotificationsRepository : NotificationsRepository {
    override suspend fun fetch(cursor: PageCursor, filter: NotificationFilter) = AppResult.success(PagedResult.empty<AppNotification>())

    override suspend fun markRead(id: String) = AppResult.success(Unit)

    override suspend fun remove(id: String) = AppResult.success(Unit)
    override suspend fun muteSource(postId: String) = AppResult.success(Unit)
}

class StubDeviceTokenRepository : DeviceTokenRepository {
    override suspend fun registerPushToken(
        token: String?,
        platform: String,
    ): EmptyResult<AppError> = AppResult.success(Unit)
}

class StubSearchRepository : SearchRepository {
    override suspend fun searchUsers(query: String): AppResult<ImmutableList<User>, AppError> = AppResult.success(persistentListOf())
}

class StubMusicRepository : MusicRepository {
    override val nowPlaying = MutableStateFlow<MediaTrack?>(null).asStateFlow()
    override val queue = MutableStateFlow(MusicQueue(persistentListOf(), 0)).asStateFlow()
    override val isPlaying = MutableStateFlow(false).asStateFlow()
    override val positionMs = MutableStateFlow(0L).asStateFlow()
    override val lyrics = MutableStateFlow<Lyrics?>(null).asStateFlow()
    override val related = MutableStateFlow<ImmutableList<MediaTrack>>(persistentListOf()).asStateFlow()

    override suspend fun play(track: MediaTrack) = Unit

    override fun pause() = Unit

    override fun resume() = Unit

    override fun stop() = Unit

    override suspend fun seekTo(positionMs: Long) = Unit

    override fun next() = Unit

    override fun previous() = Unit

    override fun toggleSaved(track: MediaTrack) = Unit

    override suspend fun search(query: String): AppResult<ImmutableList<MediaTrack>, AppError> = AppResult.success(persistentListOf())

    override suspend fun recentlyPlayed(): AppResult<ImmutableList<MediaTrack>, AppError> = AppResult.success(persistentListOf())

    override suspend fun logPlay(track: MediaTrack) = AppResult.success(Unit)
}

class StubSettingsRepository : SettingsRepository {
    override suspend fun fetch(): AppResult<UserSettings, AppError> = AppResult.success(
        UserSettings(
            onlyRegisteredCanMessage = false,
            onlyVerifiedCanMessage = false,
            filterProfanity = false,
            countryFilter = null,
            hideStoryViews = false,
            notifyOnNewQuestion = true,
            notifyOnFollower = true,
            notifyOnReply = true,
            notifyOnRecommendation = true,
            notifyOnStoryLike = true,
            notifyOnStoryView = true,
        ),
    )

    override suspend fun update(
        section: String,
        key: String,
        value: Boolean,
    ) = AppResult.success(Unit)

    override suspend fun changePassword(
        current: String,
        new: String,
    ) = AppResult.success(Unit)

    override suspend fun deleteAccount(type: me.onvo.domain.repository.AccountDeletionType) = AppResult.success(Unit)

    override suspend fun setCountry(code: String) = AppResult.success(Unit)
    override suspend fun setCountryRule(
        channel: me.onvo.domain.repository.CountryChannel,
        rule: me.onvo.domain.repository.CountryRule,
    ) = AppResult.success(Unit)

    override suspend fun fetchSafety(): AppResult<SafetySettings, AppError> = AppResult.success(SafetySettings())

    override suspend fun fetchInboxPrefs(): AppResult<InboxPrefs, AppError> = AppResult.success(InboxPrefs())

    override suspend fun fetchNotificationPrefs(): AppResult<NotificationPrefs, AppError> = AppResult.success(NotificationPrefs())
}

class StubBlockingRepository : BlockingRepository {
    override suspend fun fetchBlocked(): AppResult<ImmutableList<User>, AppError> = AppResult.success(persistentListOf())

    override suspend fun block(userId: String) = AppResult.success(Unit)

    override suspend fun unblock(userId: String) = AppResult.success(Unit)
}

class StubReportingRepository : ReportingRepository {
    override suspend fun report(
        target: me.onvo.domain.repository.ReportTarget,
        targetId: String,
        reason: String,
    ) = AppResult.success(Unit)
}

class StubAdsRepository : AdsRepository {
    override suspend fun showInterstitial() = AppResult.success(Unit)

    override suspend fun showAfterReply() = AppResult.success(Unit)
}
