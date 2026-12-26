package me.onvo.design.gallery

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import me.onvo.design.controls.pressable
import me.onvo.design.text.Label
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme

/** One page of the gallery. Its words are for developers, so they are English only. */
class GalleryPage(
    val title: String,
    val content: @Composable () -> Unit,
)

/**
 * Every page of the gallery. Each part of the design system keeps its page in its own file in
 * this package and adds one line here.
 */
val galleryPages: List<GalleryPage> =
    listOf(
        GalleryPage("Colors") { ColorsPage() },
        GalleryPage("Type") { TypePage() },
        GalleryPage("Icons") { IconsPage() },
        GalleryPage("Brand") { BrandPage() },
        GalleryPage("Motion") { MotionPage() },
        GalleryPage("Choices") { ChoicesPage() },
        GalleryPage("Fields") { FieldsPage() },
        GalleryPage("Rows") { RowsPage() },
        GalleryPage("Status") { StatusPage() },
        GalleryPage("States") { StatesPage() },
        GalleryPage("Skeletons") { SkeletonsPage() },
        GalleryPage("Texts") { WordsPage() },
        GalleryPage("Glass") { GlassPage() },
        GalleryPage("Controls") { ControlsPage() },
        GalleryPage("Covers") { CoversPage() },
        GalleryPage("People") { PeoplePage() },
        GalleryPage("Names") { NamesPage() },
        GalleryPage("Pictures") { PicturesPage() },
        GalleryPage("Cards") { CardsPage() },
        GalleryPage("Videos") { VideosPage() },
        GalleryPage("Photos") { PhotosPage() },
    )

/** A debug tool that shows every token and component of the design system. */
@Composable
fun GalleryScreen(
    modifier: Modifier = Modifier,
    start: String = galleryPages.first().title,
) {
    var title by rememberSaveable { mutableStateOf(start) }
    val colors = OnvoTheme.colors
    Column(modifier.fillMaxSize().background(colors.canvas).safeDrawingPadding()) {
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(OnvoSpacing.page, OnvoSpacing.sm),
            Arrangement.spacedBy(OnvoSpacing.sm),
        ) {
            for (page in galleryPages) {
                val isOn = page.title == title
                Label(
                    page.title,
                    Modifier
                        .pressable({ title = page.title }, role = Role.Tab, shape = OnvoShape.pill)
                        .semantics { selected = isOn }
                        .clip(OnvoShape.pill)
                        .background(if (isOn) colors.text else colors.fill)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    color = if (isOn) colors.canvas else colors.text,
                )
            }
        }
        AnimatedContent(title, transitionSpec = { fadeSwap }) { shown ->
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(OnvoSpacing.page),
                Arrangement.spacedBy(OnvoSpacing.section),
            ) { galleryPages.find { it.title == shown }?.content?.invoke() }
        }
    }
}

/** A titled block inside a page. */
@Composable
fun GallerySection(
    title: String,
    content: @Composable () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md)) {
        Text(title, style = OnvoTheme.type.headline)
        content()
    }
}
