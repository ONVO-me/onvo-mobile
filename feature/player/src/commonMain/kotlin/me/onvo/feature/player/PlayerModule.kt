package me.onvo.feature.player

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import me.onvo.domain.play.PlayCenter
import org.koin.core.module.Module
import org.koin.core.qualifier.named
import org.koin.dsl.bind
import org.koin.dsl.module

/**
 * Where the play service and the site are.
 *
 * @param api the versioned root, for example `https://api.example.com/v3`.
 * @param web the origin of the site.
 */
data class PlayAddresses(
    val api: String,
    val web: String,
)

/** Lives as long as the app and runs on the main thread, like everything of the player. */
internal val PlayScope = named("play.scope")

/**
 * The one play center. The app adds what it knows itself: a `PlayAccount`, a `PlayCatalog` and the
 * [PlayAddresses].
 */
internal val playerModule: Module =
    module {
        single(PlayScope) { CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate) }
        single { PlayCenterImpl(parts = get(), scope = get(PlayScope)) } bind PlayCenter::class
    }

/** What runs games on this system. It binds the `PlayParts`. */
internal expect val playerSystemModule: Module
