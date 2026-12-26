package me.onvo.feature.games.store

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.onvo.design.controls.OnvoPage
import me.onvo.design.theme.LocalTopInset
import me.onvo.feature.games.library.LibrarySection
import me.onvo.navigation.GamesSection
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.Route
import me.onvo.navigation.Sheet
import me.onvo.navigation.SignInReason
import me.onvo.navigation.Slot
import me.onvo.navigation.SlotContent

/** The Games tab: Store, Rooms and Library behind one switch. */
@Composable
fun GamesRoot() {
    val navigator = LocalNavigator.current
    val section by navigator.gamesSection.collectAsStateWithLifecycle()
    val shelf by navigator.libraryShelf.collectAsStateWithLifecycle()
    GamesFrame(
        section,
        onSection = { navigator.show(it) },
        onSearch = { navigator.open(Route.GameSearch(shelf.takeIf { section == GamesSection.Library })) },
        onHost = { navigator.asMember(SignInReason.Host) { navigator.present(Sheet.CreateRoom()) } },
    ) { header, padding ->
        when (section) {
            GamesSection.Store -> StoreRoot(header, padding)
            GamesSection.Rooms -> SlotContent(Slot.GamesRooms)
            GamesSection.Library -> LibrarySection(header, padding)
        }
    }
}

@Composable
internal fun GamesFrame(
    section: GamesSection,
    onSection: (GamesSection) -> Unit,
    onSearch: () -> Unit,
    onHost: () -> Unit,
    content: @Composable (GamesHeaderState, PaddingValues) -> Unit,
) {
    // One for each section, so that nothing of the last one stays in the header.
    val header = remember(section) { GamesHeaderState() }
    val places = rememberSaveableStateHolder()
    OnvoPage(topBar = { GamesHeader(section, onSection, onSearch, onHost, header) }) { padding ->
        places.SaveableStateProvider(section.name) {
            if (section == GamesSection.Rooms) {
                val watch = remember { ScrollWatch() }
                DisposableEffect(header) {
                    header.isCovering = { watch.hasScrolled }
                    onDispose {}
                }
                CompositionLocalProvider(LocalTopInset provides padding.calculateTopPadding()) {
                    Box(Modifier.fillMaxSize().nestedScroll(watch)) { content(header, padding) }
                }
            } else {
                content(header, padding)
            }
        }
    }
}
