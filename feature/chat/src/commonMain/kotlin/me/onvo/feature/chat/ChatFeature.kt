package me.onvo.feature.chat

import androidx.navigation3.runtime.EntryProviderScope
import me.onvo.navigation.Feature
import me.onvo.navigation.Route

object ChatFeature : Feature {
    override val modules = listOf(chatModule)

    override fun EntryProviderScope<Route>.screens() {
        entry<Route.Direct> { ChatRoot(ChatTarget.Person(it.handle)) }
        entry<Route.Group> { ChatRoot(ChatTarget.Group(it.id)) }
    }
}
