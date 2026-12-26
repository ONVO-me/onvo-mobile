package me.onvo.composeApp.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.EntryProviderScope
import me.onvo.design.controls.IconButton
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.OnvoPage
import me.onvo.design.controls.OnvoTopBar
import me.onvo.design.controls.rememberTopBarState
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoTheme
import me.onvo.navigation.AppTab
import me.onvo.navigation.Feature
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.Route
import me.onvo.navigation.Sheet
import me.onvo.navigation.SheetScope
import me.onvo.navigation.SheetStyle
import me.onvo.navigation.SignInReason
import me.onvo.navigation.Slot
import me.onvo.navigation.coverDestination
import me.onvo.navigation.coverSource

/** Screens as simple as they can be, to test the frame around them. */
internal class FakeFeature : Feature {
    /** Pages on screen, to see that covered ones are let go. */
    val shown = mutableListOf<String>()

    override val tabs: Map<AppTab, @Composable () -> Unit> =
        mapOf(
            AppTab.Home to { Root(AppTab.Home) },
            AppTab.Games to { Root(AppTab.Games) },
            AppTab.Inbox to { Root(AppTab.Inbox) },
            AppTab.You to { Root(AppTab.You) },
        )

    override val slots: Map<Slot, @Composable () -> Unit> =
        mapOf(Slot.NowPlaying to { Capsule() })

    override fun EntryProviderScope<Route>.screens() {
        entry<Route.Game> { GamePage(it.id) }
        entry<Route.Direct> { Page("Chat with ${it.handle}") }
    }

    override fun SheetScope.sheets() {
        sheet<Sheet.SignIn>(SheetStyle.Fitted) { Text("Sign in for ${it.reason}", Modifier.padding(24.dp)) }
        sheet<Sheet.CreateRoom>(SheetStyle.Half) { Text("A new room", Modifier.padding(24.dp)) }
    }

    @Composable
    private fun Root(tab: AppTab) {
        Seen("root $tab")
        val navigator = LocalNavigator.current
        var taps by rememberSaveable { mutableIntStateOf(0) }
        val list = rememberLazyListState()
        LaunchedEffect(tab) { navigator.retaps(tab).collect { list.scrollToItem(0) } }
        OnvoPage(
            topBar = {
                OnvoTopBar(
                    "$tab root",
                    state = rememberTopBarState(list),
                    actions = { IconButton(OnvoIcon.Search, "Search", {}) },
                )
            },
        ) { padding ->
            LazyColumn(Modifier.fillMaxSize(), list, contentPadding = padding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item { OnvoButton("$tab taps $taps", onClick = { taps += 1 }) }
                item { OnvoButton("Chat with sam", onClick = { navigator.choose(Route.Direct("sam")) }) }
                item {
                    OnvoButton("Host", onClick = { navigator.asMember(SignInReason.Host) { navigator.present(Sheet.CreateRoom()) } })
                }
                items(12) { index ->
                    Box(
                        Modifier
                            .padding(horizontal = 16.dp)
                            .fillMaxWidth()
                            .height(190.dp)
                            .coverSource("cover-$index", OnvoShape.xl)
                            .background(art(index), OnvoShape.xl)
                            .clickable { navigator.open(Route.Game("game-$index"), "cover-$index") }
                            .padding(16.dp),
                        Alignment.BottomStart,
                    ) { Text("Game $index", color = Color.White, style = OnvoTheme.type.title2) }
                }
            }
        }
    }

    @Composable
    private fun GamePage(id: String) {
        Seen(id)
        val navigator = LocalNavigator.current
        OnvoPage(topBar = { OnvoTopBar("Page of $id", onBack = navigator::back) }) { padding ->
            LazyColumn(Modifier.fillMaxSize(), contentPadding = padding) {
                item {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(320.dp)
                            .coverDestination()
                            .background(art(id.last().digitToInt())),
                    )
                }
                item { Text("The end of $id", Modifier.padding(16.dp)) }
            }
        }
    }

    @Composable
    private fun Page(title: String) {
        val navigator = LocalNavigator.current
        OnvoPage(topBar = { OnvoTopBar(title, onBack = navigator::back) }) { padding -> Text("Messages", Modifier.padding(padding)) }
    }

    @Composable
    private fun Capsule() {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 16.dp),
        ) { Text("Mosslight is paused", style = OnvoTheme.type.callout) }
    }

    @Composable
    private fun Seen(name: String) {
        DisposableEffect(name) {
            shown += name
            onDispose { shown -= name }
        }
    }

    private fun art(index: Int): Brush {
        val hue = index * 47f % 360
        return Brush.linearGradient(listOf(Color.hsv(hue, 0.55f, 0.75f), Color.hsv((hue + 60) % 360, 0.8f, 0.3f)))
    }
}
