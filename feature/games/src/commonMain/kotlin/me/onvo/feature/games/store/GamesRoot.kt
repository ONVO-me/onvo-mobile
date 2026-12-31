package me.onvo.feature.games.store

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import me.onvo.design.controls.OnvoPage
import me.onvo.navigation.AppLink
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.Route
import me.onvo.navigation.SignInReason

/** The Games tab: the Store, with Create, Rooms, Library and Search in the bar. */
@Composable
fun GamesRoot() {
    val navigator = LocalNavigator.current
    GamesFrame(
        onCreate = { navigator.open(Route.Create) },
        onRooms = { navigator.open(Route.Rooms(null)) },
        onLibrary = {
            navigator.asMember(SignInReason.Library) {
                navigator.open(Route.Library(AppLink.LibraryShelf.Saved))
            }
        },
        onSearch = { navigator.open(Route.GameSearch()) },
    ) { header, padding ->
        StoreRoot(header, padding)
    }
}

@Composable
internal fun GamesFrame(
    onCreate: () -> Unit,
    onRooms: () -> Unit,
    onLibrary: () -> Unit,
    onSearch: () -> Unit,
    content: @Composable (GamesHeaderState, PaddingValues) -> Unit,
) {
    val header = remember { GamesHeaderState() }
    OnvoPage(
        topBar = {
            GamesHeader(
                onCreate = onCreate,
                onRooms = onRooms,
                onLibrary = onLibrary,
                onSearch = onSearch,
                state = header,
            )
        },
    ) { padding ->
        content(header, padding)
    }
}
