package me.onvo.design.gallery

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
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
import me.onvo.design.controls.TabItem
import me.onvo.design.controls.Toast
import me.onvo.design.glass.GlassScene
import me.onvo.design.glass.GlassVariant
import me.onvo.design.glass.glass
import me.onvo.design.glass.glassSource
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.Label
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoTheme

/** Glass over loud colors, over white and over black. */
@Composable
internal fun GlassPage() {
    val colors = OnvoTheme.colors
    GallerySection("Surfaces") {
        GlassScene(Modifier.fillMaxWidth().clip(OnvoShape.card)) {
            Stripes(Modifier.matchParentSize().glassSource())
            Column(Modifier.padding(16.dp), Arrangement.spacedBy(14.dp)) {
                Surface("Regular", GlassVariant.Regular, colors.text)
                Surface("Clear", GlassVariant.Clear, Color.White)
                Surface("Tinted", GlassVariant.Tinted(colors.danger), colors.text)
                Surface("Action", GlassVariant.Action, colors.onAction)
            }
        }
    }
    GallerySection("Tab bar") {
        var selected by remember { mutableIntStateOf(0) }
        GlassScene(Modifier.fillMaxWidth().clip(OnvoShape.card)) {
            Stripes(Modifier.matchParentSize().glassSource())
            GlassTabBar(tabs, selected, { selected = it }, Modifier.padding(top = 40.dp))
        }
    }
}

private val tabs =
    listOf(
        TabItem("Home", OnvoIcon.Home),
        TabItem("Games", OnvoIcon.Games),
        TabItem("Build", OnvoIcon.Hammer, isAction = true),
        TabItem("Inbox", OnvoIcon.Inbox, badge = 128),
        TabItem("You", OnvoIcon.PersonCircle),
    )

@Composable
private fun Surface(
    title: String,
    variant: GlassVariant,
    color: Color,
) {
    Box(Modifier.fillMaxWidth().height(60.dp).glass(variant, isInteractive = true), Alignment.Center) { Label(title, color = color) }
}

@Composable
private fun Stripes(modifier: Modifier) {
    val colors =
        listOf(Color.White, OnvoTheme.colors.heart, Color.Black, OnvoTheme.colors.verified, OnvoTheme.colors.action, OnvoTheme.colors.star)
    Canvas(modifier) {
        val width = 36.dp.toPx()
        var x = -size.height
        var index = 0
        while (x < size.width) {
            drawLine(colors[index++ % colors.size], Offset(x, size.height), Offset(x + size.height, 0f), width)
            x += width * 1.4f
        }
    }
}

/** Buttons in every state, and what opens over a page. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ControlsPage() {
    GallerySection("Buttons") {
        for (kind in ButtonKind.entries) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OnvoButton("Small", {}, kind = kind, size = ButtonSize.Small)
                OnvoButton(kind.name, {}, icon = OnvoIcon.Play, kind = kind)
                OnvoButton("Loading", {}, kind = kind, isLoading = true)
                OnvoButton("Off", {}, kind = kind, enabled = false)
            }
        }
    }
    GallerySection("Icon buttons") {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            for (surface in IconButtonSurface.entries) {
                var isOn by remember { mutableStateOf(false) }
                IconButton(OnvoIcon.Bookmark, "Save", { isOn = !isOn }, surface = surface, isOn = isOn, badge = if (isOn) 12 else 0)
            }
        }
    }
    GallerySection("Over the page") { Overlays() }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Overlays() {
    val toasts = LocalToasts.current
    var hasMenu by remember { mutableStateOf(false) }
    var asks by remember { mutableStateOf(false) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box {
            OnvoButton("Menu", { hasMenu = true }, kind = ButtonKind.Secondary)
            OnvoMenu(
                hasMenu,
                { hasMenu = false },
                listOf(
                    MenuEntry("Copy link", OnvoIcon.Link) {},
                    MenuEntry("Only friends", OnvoIcon.People, isChecked = true) {},
                    MenuEntry("Report", OnvoIcon.Flag, isDestructive = true, startsSection = true) {},
                ),
            )
        }
        OnvoButton("Dialog", { asks = true }, kind = ButtonKind.Secondary)
        OnvoButton("Message", { toasts.success("Post deleted", Toast.Action("Undo") {}) }, kind = ButtonKind.Secondary)
        OnvoButton("Error", { toasts.error("No connection") }, kind = ButtonKind.Secondary)
    }
    if (asks) ConfirmDialog("Delete this post?", "You cannot undo this.", "Delete", {}, { asks = false }, isDestructive = true)
}
