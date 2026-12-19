package me.onvo.ui.feature.home

import me.onvo.domain.repository.FeedEvent
import me.onvo.domain.repository.FeedRepository
import me.onvo.presentation.feature.home.HomeViewModel
import me.onvo.presentation.feature.home.ThreadListViewModel
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

/**
 * Koin bindings for the home timeline and shared thread-list feeds.
 * Kept in `:ui` so `:presentation` remains Koin-free (matching shell's module convention).
 */
val feedFeatureModule = module {
    viewModel {
        val feedRepository: FeedRepository = get()
        HomeViewModel(
            savedStateHandle = get(),
            feedRepository = feedRepository,
            interactions = get(),
            dispatchers = get(),
            exploreFetcher = { cursor -> feedRepository.fetchExplore(cursor) },
            seenFlusher = { ids ->
                feedRepository.markSeen(ids)
                feedRepository.recordFeedEvents(ids.map { id -> FeedEvent(id = id, type = "impression") })
            },
        )
    }
    viewModel {
        ThreadListViewModel(
            feedRepository = get(),
            interactions = get(),
            dispatchers = get(),
        )
    }
}
