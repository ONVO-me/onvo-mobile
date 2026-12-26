package me.onvo.composeApp.di

import me.onvo.core.dispatcher.AppCoroutineScope
import me.onvo.data.media.UploadsRepositoryImpl
import me.onvo.data.music.StubMusicMetadataProvider
import me.onvo.data.notifications.NotificationsRepositoryImpl
import me.onvo.data.people.FollowsRepositoryImpl
import me.onvo.data.people.PeopleRepositoryImpl
import me.onvo.data.posts.EngagementRepositoryImpl
import me.onvo.data.posts.PostNews
import me.onvo.data.posts.PostsRepositoryImpl
import me.onvo.data.posts.RepliesRepositoryImpl
import me.onvo.data.reports.ReportsRepositoryImpl
import me.onvo.data.repository.DrawingRepositoryImpl
import me.onvo.data.repository.FeedRepositoryImpl
import me.onvo.data.repository.LocalAudioMusicRepository
import me.onvo.data.repository.MediaCatalogImpl
import me.onvo.data.repository.MediaRepositoryImpl
import me.onvo.data.repository.NotificationsRepositoryImpl as OldNotificationsRepositoryImpl
import me.onvo.data.repository.ReportingRepositoryImpl
import me.onvo.data.repository.SearchRepositoryImpl as OldSearchRepositoryImpl
import me.onvo.data.repository.StoriesRepositoryImpl as OldStoriesRepositoryImpl
import me.onvo.data.repository.StoryDiscussionImpl
import me.onvo.data.repository.StubAdsRepository
import me.onvo.data.search.SearchRepositoryImpl
import me.onvo.data.stories.StoriesRepositoryImpl
import me.onvo.data.stories.StoryMutesImpl
import me.onvo.domain.feature.feed.PostInteractionStore
import me.onvo.domain.feature.music.MusicMetadataProvider
import me.onvo.domain.media.UploadsRepository
import me.onvo.domain.notifications.NotificationsRepository
import me.onvo.domain.people.FollowsRepository
import me.onvo.domain.people.PeopleRepository
import me.onvo.domain.posts.EngagementRepository
import me.onvo.domain.posts.PostsRepository
import me.onvo.domain.posts.RepliesRepository
import me.onvo.domain.reports.ReportsRepository
import me.onvo.domain.repository.AdsRepository
import me.onvo.domain.repository.DrawingRepository
import me.onvo.domain.repository.FeedRepository
import me.onvo.domain.repository.MediaCatalog
import me.onvo.domain.repository.MediaRepository
import me.onvo.domain.repository.MusicRepository
import me.onvo.domain.repository.NotificationsRepository as OldNotificationsRepository
import me.onvo.domain.repository.ReportingRepository
import me.onvo.domain.repository.SearchRepository as OldSearchRepository
import me.onvo.domain.repository.StoriesRepository as OldStoriesRepository
import me.onvo.domain.repository.StoryDiscussion
import me.onvo.domain.search.SearchRepository
import me.onvo.domain.session.SessionScopedCache
import me.onvo.domain.session.SessionStore
import me.onvo.domain.session.me
import me.onvo.domain.stories.StoriesRepository
import me.onvo.domain.stories.StoryMutes
import me.onvo.platform.PlatformInfo
import me.onvo.platform.picture.PictureEncoder
import me.onvo.platform.picture.pictureEncoder
import org.koin.core.module.Module
import org.koin.core.scope.Scope
import org.koin.dsl.bind
import org.koin.dsl.module
import org.koin.dsl.onClose

/** Posts, stories, people, media, search, notifications and reports. */
val socialModule =
    module {
        single { PostNews() }
        single { EngagementRepositoryImpl(api = get(), appScope = get(), news = get()) } bind EngagementRepository::class
        single {
            val session = lazy { get<SessionStore>() }
            PostsRepositoryImpl(api = get(), appScope = get(), engagement = get(), news = get(), me = { session.value.me })
        } bind PostsRepository::class
        single {
            val session = lazy { get<SessionStore>() }
            RepliesRepositoryImpl(api = get(), appScope = get(), news = get(), me = { session.value.me })
        } bind RepliesRepository::class
        single { FollowsRepositoryImpl(api = get(), appScope = get(), news = get()) } bind FollowsRepository::class
        single<PictureEncoder> { pictureEncoder() }
        single<UploadsRepository> {
            UploadsRepositoryImpl(
                api = get(),
                http = get(),
                appScope = get(),
                encoder = get(),
                allowsLocal = get<PlatformInfo>().isDebug,
            )
        }
        single { PeopleRepositoryImpl(api = get(), follows = get(), uploads = get()) } bind PeopleRepository::class
        single {
            val session = lazy { get<SessionStore>() }
            StoriesRepositoryImpl(
                api = get(),
                appScope = get(),
                uploads = get(),
                guestAvatar = { session.value.guestAvatarUrl.value },
            )
        } bind StoriesRepository::class
        single<StoryMutes> {
            StoryMutesImpl(session = get<SessionStore>().state, store = get(), scope = get<AppCoroutineScope>().scope)
        }
        single<NotificationsRepository> { NotificationsRepositoryImpl(api = get()) }
        single { SearchRepositoryImpl(people = get()) } bind SearchRepository::class
        single<ReportsRepository> { ReportsRepositoryImpl(api = get()) }
        oldSocial()
    }

/** What must not outlive a login. */
internal fun Scope.socialCaches(): List<SessionScopedCache> = listOf(
    get<EngagementRepositoryImpl>(),
    get<PostsRepositoryImpl>(),
    get<RepliesRepositoryImpl>(),
    get<FollowsRepositoryImpl>(),
    get<PeopleRepositoryImpl>(),
    get<StoriesRepositoryImpl>(),
    get<SearchRepositoryImpl>(),
)

/** For the old screens. Goes away together with them. */
private fun Module.oldSocial() {
    single<MediaCatalog> { MediaCatalogImpl(get()) }
    single<StoryDiscussion> { StoryDiscussionImpl(get()) }
    single<FeedRepository> { FeedRepositoryImpl(http = get()) }
    single { PostInteractionStore(feedRepository = get(), dispatchers = get()) }
    single<OldStoriesRepository> { OldStoriesRepositoryImpl(http = get(), baseUrlProvider = get(), fileReader = get()) }
    single<MediaRepository> {
        MediaRepositoryImpl(http = get(), baseUrlProvider = get(), fileReader = get(), dispatchers = get())
    }
    single<OldNotificationsRepository> { OldNotificationsRepositoryImpl(http = get()) }
    single<OldSearchRepository> { OldSearchRepositoryImpl(http = get()) }
    single<MusicMetadataProvider> { StubMusicMetadataProvider() }
    single<MusicRepository> {
        LocalAudioMusicRepository(audio = get(), metadata = get(), dispatchers = get())
        // M5: cancel the metadata/playback scope (+ release audio) on Koin teardown.
    } onClose { (it as? LocalAudioMusicRepository)?.shutdown() }
    single<ReportingRepository> { ReportingRepositoryImpl(http = get()) }
    single<AdsRepository> { StubAdsRepository() }
    single<DrawingRepository> { DrawingRepositoryImpl(http = get(), baseUrlProvider = get()) }
}
