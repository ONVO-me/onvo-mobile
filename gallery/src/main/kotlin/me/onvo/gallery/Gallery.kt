package me.onvo.gallery

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.dp
import me.onvo.design.controls.ActionSheet
import me.onvo.design.controls.BottomActionBar
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.ConfirmDialog
import me.onvo.design.controls.GlassTabBar
import me.onvo.design.controls.IconButton
import me.onvo.design.controls.IconButtonSurface
import me.onvo.design.controls.LocalToasts
import me.onvo.design.controls.MenuEntry
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.OnvoMenu
import me.onvo.design.controls.OnvoPage
import me.onvo.design.controls.OnvoSheet
import me.onvo.design.controls.OnvoTopBar
import me.onvo.design.controls.SheetHeader
import me.onvo.design.controls.SheetStyle
import me.onvo.design.controls.TabItem
import me.onvo.design.controls.Toast
import me.onvo.design.controls.contextMenu
import me.onvo.design.controls.rememberTabBarState
import me.onvo.design.controls.rememberTopBarState
import me.onvo.design.gallery.GalleryScreen
import me.onvo.design.glass.GlassScene
import me.onvo.design.glass.GlassVariant
import me.onvo.design.glass.glass
import me.onvo.design.glass.glassSource
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.theme.LocalBottomInset
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoTheme

private enum class Open { Nothing, Fitted, Half, Tall, Cover, Dialog }

/** A shell like the one of the app: a bar over three pages. */
@Composable
fun Gallery() {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val bar = rememberTabBarState()
    val system = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val tabs =
        listOf(
            TabItem("Feed", OnvoIcon.Home),
            TabItem("Glass", OnvoIcon.Games),
            TabItem("Build", OnvoIcon.Hammer, isAction = true),
            TabItem("Inbox", OnvoIcon.Inbox, badge = 4),
            TabItem("You", OnvoIcon.PersonCircle, avatar = { Art(1) }),
        )
    GlassScene(Modifier.fillMaxSize()) {
        CompositionLocalProvider(LocalBottomInset provides system + 80.dp) {
            Box(Modifier.fillMaxSize().glassSource().nestedScroll(bar.nestedScroll)) {
                when (tab) {
                    0 -> Feed()
                    1 -> Surfaces()
                    2 -> Detail()
                    else -> GalleryScreen()
                }
            }
        }
        GlassTabBar(
            items = tabs,
            selected = tab,
            onSelect = {
                tab = it
                bar.expand()
            },
            modifier = Modifier.align(Alignment.BottomCenter),
            state = bar,
            accessory =
                if (tab == 0) {
                    { NowPlaying() }
                } else {
                    null
                },
        )
    }
}

@Composable
private fun NowPlaying() {
    Row(Modifier.fillMaxWidth().padding(6.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        Art(0, Modifier.size(40.dp).clip(OnvoShape.pill))
        Text("Mosslight", Modifier.weight(1f), style = OnvoTheme.type.label)
        IconButton(OnvoIcon.Close, "Leave", {}, size = 40.dp)
    }
}

@Composable
private fun Feed() {
    val toasts = LocalToasts.current
    val list = rememberLazyListState()
    var open by remember { mutableStateOf(Open.Nothing) }
    var hasMenu by remember { mutableStateOf(false) }
    OnvoPage(
        topBar = {
            OnvoTopBar("Gallery", state = rememberTopBarState(list)) {
                IconButton(
                    OnvoIcon.Bell,
                    "Message",
                    { toasts.success("Post deleted", Toast.Action("Undo") { toasts.info("Post is back") }) },
                    badge = 3,
                )
                Box {
                    IconButton(OnvoIcon.More, "More", { hasMenu = true })
                    OnvoMenu(
                        isOpen = hasMenu,
                        onDismiss = { hasMenu = false },
                        items =
                            listOf(
                                MenuEntry("Fitted sheet", OnvoIcon.List) { open = Open.Fitted },
                                MenuEntry("Half sheet", OnvoIcon.Chat) { open = Open.Half },
                                MenuEntry("Tall sheet", OnvoIcon.Document) { open = Open.Tall },
                                MenuEntry("Cover", OnvoIcon.Fullscreen) { open = Open.Cover },
                                MenuEntry("Upload", OnvoIcon.Upload) { toasts.progress("Uploading", 0.4f) },
                                MenuEntry("Dialog", OnvoIcon.Trash, isDestructive = true, startsSection = true) { open = Open.Dialog },
                            ),
                    )
                }
            }
        },
    ) { padding -> Games(list, padding) }
    val close = { open = Open.Nothing }
    when (open) {
        Open.Nothing -> Unit
        Open.Fitted -> ActionSheet("Share this game", choices(), close, "Mosslight")
        Open.Half ->
            OnvoSheet(close, SheetStyle.Half) {
                SheetHeader("Replies", subtitle = "128")
                Games(rememberLazyListState(), PaddingValues(), Modifier.weight(1f))
                Field()
            }
        Open.Tall ->
            OnvoSheet(close, SheetStyle.Tall) {
                SheetHeader("Create a room")
                Field()
            }
        Open.Cover ->
            OnvoSheet(close, SheetStyle.Cover) {
                Column(Modifier.safeDrawingPadding()) {
                    SheetHeader("New post")
                    Field()
                }
            }
        Open.Dialog ->
            ConfirmDialog(
                title = "Delete this post?",
                message = "It is gone for everybody. You cannot undo this.",
                confirmTitle = "Delete",
                onConfirm = { toasts.error("That did not work. Try again.") },
                onDismiss = close,
                isDestructive = true,
            )
    }
}

@Composable
private fun Field() {
    var text by remember { mutableStateOf("Write here") }
    BasicTextField(
        value = text,
        onValueChange = { text = it },
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(16.dp)
                .background(OnvoTheme.colors.fill, OnvoShape.pill)
                .padding(16.dp),
        textStyle = OnvoTheme.type.body.copy(color = OnvoTheme.colors.text),
    )
}

private fun choices() = listOf(
    MenuEntry("Friends", OnvoIcon.People, detail = "Send it in a message") {},
    MenuEntry("Your story", OnvoIcon.PlusCircle) {},
    MenuEntry("Copy link", OnvoIcon.Link) {},
)

@Composable
private fun Games(
    list: LazyListState,
    padding: PaddingValues,
    modifier: Modifier = Modifier.fillMaxSize(),
) {
    LazyColumn(modifier, list, contentPadding = padding) {
        items(200, key = { it }) { index ->
            Row(
                Modifier.fillMaxWidth().contextMenu(choices()).padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Art(index, Modifier.size(120.dp, 90.dp).clip(OnvoShape.lg))
                Column(Modifier.weight(1f)) {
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
private fun Surfaces() {
    var art by remember { mutableIntStateOf(0) }
    GlassScene(Modifier.fillMaxSize()) {
        Art(art, Modifier.fillMaxSize().glassSource())
        Column(Modifier.safeDrawingPadding().padding(20.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            val variants =
                listOf(
                    "Regular" to GlassVariant.Regular,
                    "Clear" to GlassVariant.Clear,
                    "Tinted" to GlassVariant.Tinted(OnvoTheme.colors.danger),
                    "Action" to GlassVariant.Action,
                )
            for ((name, variant) in variants) {
                Box(Modifier.fillMaxWidth().height(60.dp).glass(variant, isInteractive = true), contentAlignment = Alignment.Center) {
                    val color =
                        when (variant) {
                            GlassVariant.Clear -> Color.White
                            GlassVariant.Action -> OnvoTheme.colors.onAction
                            else -> OnvoTheme.colors.text
                        }
                    Text(name, style = OnvoTheme.type.headline, color = color)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                IconButton(OnvoIcon.Heart, "Like", {}, surface = IconButtonSurface.Glass)
                IconButton(OnvoIcon.Heart, "Like", {}, surface = IconButtonSurface.GlassClear)
                OnvoButton("Next picture", { art++ }, kind = ButtonKind.GlassAction)
            }
            Box(Modifier.size(150.dp).glass(GlassVariant.Clear, OnvoShape.pill))
        }
    }
}

@Composable
private fun Detail() {
    val list = rememberLazyListState()
    OnvoPage(
        topBar = { OnvoTopBar("Mosslight", onBack = {}, subtitle = "Adventure", state = rememberTopBarState(list)) },
        bottomBar = {
            BottomActionBar {
                OnvoButton("Invite", {}, Modifier.weight(1f), kind = ButtonKind.Glass, size = ButtonSize.Large)
                OnvoButton("Play", {}, Modifier.weight(1f), icon = OnvoIcon.Play, kind = ButtonKind.GlassAction, size = ButtonSize.Large)
            }
        },
    ) { Games(list, it) }
}
