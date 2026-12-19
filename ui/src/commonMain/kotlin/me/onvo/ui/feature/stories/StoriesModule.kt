package me.onvo.ui.feature.stories

import me.onvo.presentation.feature.stories.StoriesViewModel
import me.onvo.presentation.feature.stories.StoryDeepLinkViewModel
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

/**
 * Koin bindings for Stories ViewModels (included by `:composeApp` DI).
 */
val storiesFeatureModule = module {
    viewModel {
        StoriesViewModel(
            storiesRepository = get(),
            storyDiscussion = get(),
            userRepository = get(),
            dispatchers = get(),
        )
    }
    viewModel {
        StoryDeepLinkViewModel(
            storiesRepository = get(),
            dispatchers = get(),
        )
    }
}
