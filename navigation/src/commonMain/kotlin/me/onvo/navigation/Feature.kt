package me.onvo.navigation

import androidx.compose.runtime.Composable
import androidx.navigation3.runtime.EntryProviderScope
import kotlin.reflect.KClass
import org.koin.core.module.Module

/**
 * What a `:feature:*` module offers to the app. The shell lists all features in
 * `composeApp/.../Features.kt`; nothing else knows them.
 *
 * ```kotlin
 * object GamesFeature : Feature {
 *     override val modules = listOf(gamesModule)
 *     override fun EntryProviderScope<Route>.screens() {
 *         entry<Route.Game> { GameRoot(it.id, it.focus) }
 *     }
 *     override fun SheetScope.sheets() {
 *         sheet<Sheet.CreateRoom> { CreateRoomRoot(it.gameId) }
 *     }
 *     override val tabs = mapOf<AppTab, @Composable () -> Unit>(AppTab.Games to { GamesRoot() })
 *     override val slots = mapOf<Slot, @Composable () -> Unit>(Slot.GamesLibrary to { LibrarySection() })
 * }
 * ```
 */
interface Feature {
    /** Koin definitions of the feature: view models and what only this feature uses. */
    val modules: List<Module> get() = emptyList()

    /** The first screen of a tab. */
    val tabs: Map<AppTab, @Composable () -> Unit> get() = emptyMap()

    /** Parts that other features or the shell show, see [Slot]. */
    val slots: Map<Slot, @Composable () -> Unit> get() = emptyMap()

    fun EntryProviderScope<Route>.screens() {}

    fun SheetScope.sheets() {}
}

/** How a sheet covers the screen. */
enum class SheetStyle {
    /** Grows with its content, up to the top. */
    Fitted,

    /** Starts at half height and can be pulled up. */
    Half,

    /** Almost the whole screen, closed with a swipe. */
    Tall,

    /** Everything, without a handle: the composer. */
    Cover,

    /** Everything, and the content comes and goes in its own way: the story viewer. */
    Stage,
}

class SheetScope {
    class Entry(
        val style: SheetStyle,
        val content: @Composable (Sheet) -> Unit,
    )

    val entries: Map<KClass<out Sheet>, Entry> get() = registered
    private val registered = mutableMapOf<KClass<out Sheet>, Entry>()

    inline fun <reified S : Sheet> sheet(
        style: SheetStyle = SheetStyle.Tall,
        noinline content: @Composable (S) -> Unit,
    ) = register(S::class, Entry(style) { content(it as S) })

    fun register(
        type: KClass<out Sheet>,
        entry: Entry,
    ) {
        check(registered.put(type, entry) == null) { "Two features offer ${type.simpleName}" }
    }
}
