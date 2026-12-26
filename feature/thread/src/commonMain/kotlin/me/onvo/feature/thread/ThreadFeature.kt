package me.onvo.feature.thread

import androidx.navigation3.runtime.EntryProviderScope
import me.onvo.navigation.Feature
import me.onvo.navigation.Route
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

private val threadModule =
    module {
        viewModel { (postId: String, focus: String?, writes: Boolean) ->
            ThreadViewModel(postId, focus, writes, get(), get(), get(), get())
        }
    }

/** A post with its replies. */
object ThreadFeature : Feature {
    override val modules = listOf(threadModule)

    override fun EntryProviderScope<Route>.screens() {
        entry<Route.Thread> { ThreadRoot(it) }
    }
}
