package me.onvo.design.controls

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertTrue
import me.onvo.design.glass.Art
import me.onvo.design.glass.GlassScene
import me.onvo.design.glass.TestArt
import me.onvo.design.glass.glassSource
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.testkit.ShotSpec
import me.onvo.testkit.shoot
import me.onvo.testkit.standardShots

class ControlShots {
    private val large = ShotSpec(width = 360, height = 780, fontScale = 2f)

    private fun picture(
        name: String,
        specs: List<ShotSpec> = standardShots,
        content: @Composable () -> Unit,
    ) {
        val files = shoot(name, specs, theme = { s, c -> OnvoTheme(s.isDark, s.language) { c() } }, content = content)
        assertTrue(files.all { it.length() > 8_000 })
    }

    private val tabs =
        listOf(
            TabItem("Home", OnvoIcon.Home),
            TabItem("Games", OnvoIcon.Games),
            TabItem("Build", OnvoIcon.Hammer, isAction = true),
            TabItem("Inbox", OnvoIcon.Inbox, badge = 4),
            TabItem("You", OnvoIcon.PersonCircle, avatar = { Art(TestArt.Nightfall) }),
        )

    @Composable
    private fun Feed(
        state: LazyListState = rememberLazyListState(),
        padding: PaddingValues,
    ) {
        LazyColumn(Modifier.fillMaxSize().background(OnvoTheme.colors.canvas), state, contentPadding = padding) {
            items(24) { index ->
                Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Art(TestArt.entries[index % 3], Modifier.height(96.dp).weight(1f).clip(OnvoShape.lg))
                    Column(Modifier.weight(2f)) {
                        Text("Game number $index", style = OnvoTheme.type.headline)
                        Text(
                            "Some friends play it right now, and there is room for you.",
                            style = OnvoTheme.type.meta,
                            color = OnvoTheme.colors.textSecondary,
                        )
                    }
                }
            }
        }
    }

    @Composable
    private fun Shell(
        scrollTo: Int = 0,
        overlay: @Composable () -> Unit = {},
    ) {
        OnvoSheetHost(toasts = remember { ToastCenter() }) {
            GlassScene(Modifier.fillMaxSize()) {
                val list = rememberLazyListState()
                LaunchedEffect(Unit) { if (scrollTo > 0) list.scrollToItem(scrollTo, 40) }
                Box(Modifier.fillMaxSize().glassSource()) {
                    OnvoPage(
                        topBar = {
                            OnvoTopBar("Games", state = rememberTopBarState(list)) {
                                IconButton(OnvoIcon.Search, "Search", {})
                                Box {
                                    IconButton(OnvoIcon.Bell, "Notifications", {}, badge = 12)
                                    overlay()
                                }
                            }
                        },
                    ) { padding -> Feed(list, padding) }
                }
                GlassTabBar(tabs, 1, {}, Modifier.align(Alignment.BottomCenter), accessory = { NowPlaying() })
            }
        }
    }

    @Composable
    private fun NowPlaying() {
        Row(Modifier.fillMaxWidth().padding(6.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            Art(TestArt.Mosslight, Modifier.size(40.dp).clip(OnvoShape.pill))
            Text("Mosslight", Modifier.weight(1f), style = OnvoTheme.type.label)
            IconButton(OnvoIcon.Close, "Close", {}, size = 40.dp)
        }
    }

    @Test
    fun `tab bar and large title`() = picture("shell-top") { Shell() }

    @Test
    fun `tab bar and small title over content`() = picture("shell-scrolled") { Shell(scrollTo = 5) }

    @Test
    fun `clear buttons over art`() = picture("bar-over-art") {
        OnvoPage(topBar = {
            OnvoTopBar("Mosslight", onBack = {}, isOverArt = true, titleContent = {}) {
                IconButton(OnvoIcon.Bookmark, "Save", {}, isOn = true)
                IconButton(OnvoIcon.Share, "Share", {})
                IconButton(OnvoIcon.Bell, "Notifications", {}, badge = 120)
            }
        }) { Art(TestArt.Mosslight, Modifier.fillMaxWidth().height(420.dp)) }
    }

    @Test
    fun `menu over content`() = picture("menu") {
        Shell(scrollTo = 3) {
            OnvoMenu(
                isOpen = true,
                onDismiss = {},
                items =
                    listOf(
                        MenuEntry("Copy link", OnvoIcon.Link) {},
                        MenuEntry("Only friends", OnvoIcon.People, isChecked = true) {},
                        MenuEntry("Mute", OnvoIcon.BellOff, isEnabled = false) {},
                        MenuEntry("Report", OnvoIcon.Flag, isDestructive = true, startsSection = true) {},
                    ),
            )
        }
    }

    @Test
    fun `fitted sheet`() = picture("sheet-fitted") { Shell { ActionSheet("Share this game", choices, {}, "Mosslight") } }

    @Test
    fun `half sheet`() = picture("sheet-half") {
        Shell {
            OnvoSheet({}, SheetStyle.Half) {
                SheetHeader("Replies", subtitle = "128")
                Feed(padding = PaddingValues())
            }
        }
    }

    @Test
    fun `tall sheet`() = picture("sheet-tall") {
        Shell {
            OnvoSheet({}, SheetStyle.Tall) {
                SheetHeader(
                    "Create a room",
                    leading = { Art(TestArt.Mosslight, Modifier.size(44.dp).clip(OnvoShape.md)) },
                )
            }
        }
    }

    @Test
    fun dialog() = picture("dialog") {
        Shell {
            ConfirmDialog(
                "Delete this post?",
                "It is gone for everybody. You cannot undo this.",
                "Delete",
                {},
                {},
                isDestructive = true,
            )
        }
    }

    @Test
    fun toasts() = picture("toasts", standardShots + large) {
        val center =
            remember {
                ToastCenter().apply { success("Post deleted", Toast.Action("Undo") {}) }
            }
        OnvoSheetHost(toasts = center) { Feed(padding = PaddingValues()) }
    }

    @Test
    fun `buttons in every state`() = picture("buttons", standardShots + large) {
        Column(
            Modifier.fillMaxSize().background(OnvoTheme.colors.canvas).padding(OnvoSpacing.page),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            for (kind in ButtonKind.entries) {
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OnvoButton("Small", {}, kind = kind, size = ButtonSize.Small)
                    OnvoButton(kind.name, {}, kind = kind, icon = OnvoIcon.Play)
                    OnvoButton("Loading", {}, kind = kind, isLoading = true)
                    OnvoButton("Off", {}, kind = kind, enabled = false)
                }
            }
            OnvoButton("Play now", {}, icon = OnvoIcon.Play, size = ButtonSize.Large, fullWidth = true)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (surface in IconButtonSurface.entries) IconButton(OnvoIcon.Bookmark, "Save", {}, surface = surface, isOn = true)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (surface in IconButtonSurface.entries) IconButton(OnvoIcon.Bookmark, "Save", {}, surface = surface, enabled = false)
            }
        }
    }

    @Test
    fun `action bar over content`() = picture("action-bar") {
        OnvoPage(
            topBar = { OnvoTopBar("Mosslight", onBack = {}, subtitle = "by Onvo") { IconButton(OnvoIcon.Share, "Share", {}) } },
            bottomBar = {
                BottomActionBar {
                    OnvoButton("Invite", {}, Modifier.weight(1f), kind = ButtonKind.Glass, size = ButtonSize.Large)
                    OnvoButton(
                        "Play",
                        {},
                        Modifier.weight(1f),
                        icon = OnvoIcon.Play,
                        kind = ButtonKind.GlassAction,
                        size = ButtonSize.Large,
                    )
                }
            },
        ) { Feed(padding = it) }
    }

    private val choices =
        listOf(
            MenuEntry("Friends", OnvoIcon.People, detail = "Send it in a message") {},
            MenuEntry("Your story", OnvoIcon.PlusCircle) {},
            MenuEntry("Copy link", OnvoIcon.Link) {},
        )
}
