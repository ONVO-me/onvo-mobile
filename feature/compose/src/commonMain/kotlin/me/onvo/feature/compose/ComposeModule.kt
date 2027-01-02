package me.onvo.feature.compose

import kotlin.time.Duration.Companion.hours
import kotlinx.coroutines.launch
import me.onvo.core.dispatcher.AppCoroutineScope
import me.onvo.core.dispatcher.DispatcherProvider
import me.onvo.domain.session.SessionScopedCache
import me.onvo.feature.compose.logic.SavedPost
import me.onvo.feature.compose.outbox.OutboxStatusViewModel
import me.onvo.feature.compose.outbox.PostOutbox
import me.onvo.feature.compose.outbox.StoryOutbox
import me.onvo.feature.compose.post.ComposeViewModel
import me.onvo.feature.compose.store.Shelf
import me.onvo.feature.compose.story.CoverLoader
import me.onvo.feature.compose.story.SavedStory
import me.onvo.feature.compose.story.StoryComposerViewModel
import me.onvo.navigation.Handover
import org.koin.core.module.Module
import org.koin.core.module.dsl.viewModel
import org.koin.core.qualifier.named
import org.koin.dsl.bind
import org.koin.dsl.module

private val PostShelf = named("compose.posts")
private val StoryShelf = named("compose.stories")

/** Where unsent things lie, how the outbox is woken, and how a cover is loaded. */
internal expect val composePlatformModule: Module

/** The folder of this device for what is not published yet. It is in no backup. */
internal class ComposeFolder(
    val path: String,
    val files: okio.FileSystem,
)

internal val composeModule =
    module {
        single(PostShelf) {
            val folder = get<ComposeFolder>()
            Shelf.at(folder.files, folder.path + "/posts", SavedPost.serializer(), get<DispatcherProvider>().io, SavedPost::files)
        }
        single(StoryShelf) {
            val folder = get<ComposeFolder>()
            // A story is about today.
            Shelf.at(
                folder.files,
                folder.path + "/stories",
                SavedStory.serializer(),
                get<DispatcherProvider>().io,
                SavedStory::files,
                24.hours,
            )
        }
        single(PostShelf) { Handover<String>() }
        single(StoryShelf) { Handover<String>() }
        single { PostOutbox(get<Shelf<SavedPost>>(PostShelf), get(), get(), get(), get<AppCoroutineScope>().scope, get()) }
        single {
            StoryOutbox(
                get<Shelf<SavedStory>>(StoryShelf),
                get(),
                get(),
                get<AppCoroutineScope>().scope,
                get(),
                uploads = get(),
            )
        }
        single {
            Leftovers(get<Shelf<SavedPost>>(PostShelf), get<Shelf<SavedStory>>(StoryShelf), get<AppCoroutineScope>())
        } bind SessionScopedCache::class

        viewModel {
            ComposeViewModel(
                shelf = get<Shelf<SavedPost>>(PostShelf),
                outbox = get(),
                posts = get(),
                games = get(),
                gifs = get(),
                session = get(),
                reopened = get<Handover<String>>(PostShelf),
                afterwards = get<AppCoroutineScope>().scope,
                saved = get(),
            )
        }
        viewModel {
            StoryComposerViewModel(
                shelf = get<Shelf<SavedStory>>(StoryShelf),
                outbox = get(),
                stories = get(),
                games = get(),
                session = get(),
                covers = get<CoverLoader>(),
                reopened = get<Handover<String>>(StoryShelf),
                afterwards = get<AppCoroutineScope>().scope,
                worker = get<DispatcherProvider>().default,
                saved = get(),
                uploads = get(),
            )
        }
        viewModel {
            OutboxStatusViewModel(
                posts = get<Shelf<SavedPost>>(PostShelf),
                stories = get<Shelf<SavedStory>>(StoryShelf),
                postOutbox = get(),
                storyOutbox = get(),
                session = get(),
                reopenedPost = get<Handover<String>>(PostShelf),
                reopenedStory = get<Handover<String>>(StoryShelf),
            )
        }
    }

/** Nothing of an account stays on the phone after signing out. */
private class Leftovers(
    private val posts: Shelf<SavedPost>,
    private val stories: Shelf<SavedStory>,
    private val scope: AppCoroutineScope,
) : SessionScopedCache {
    override fun clearSession() {
        scope.scope.launch {
            posts.wipe()
            stories.wipe()
        }
    }
}
