package me.onvo.shared.posts

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.koin.dsl.module

/** What cards, menus and sheets of posts take from Koin. The home feature brings it into the app. */
val postsModule =
    module {
        single {
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
            PostServices(get(), get(), get(), get(), get(), get(), scope, get())
        }
    }
