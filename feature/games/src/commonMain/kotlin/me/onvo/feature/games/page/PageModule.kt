package me.onvo.feature.games.page

import me.onvo.feature.games.replies.GameRepliesViewModel
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

/** The page of a game and the conversation below it. */
internal val gamePageModule =
    module {
        factory { GamePageSources(get(), get(), get(), get(), get(), get(), get(), get(), get(), get()) }
        viewModel { (id: String) -> GamePageViewModel(id, get()) }
        viewModel { (game: String, comment: String?) -> GameRepliesViewModel(game, comment, get(), get(), get(), get(), get()) }
    }
