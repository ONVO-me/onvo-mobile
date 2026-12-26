package me.onvo.design.gallery

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.delay
import me.onvo.design.badges.BadgeArtwork
import me.onvo.design.badges.BadgeMark
import me.onvo.design.badges.BadgeRow
import me.onvo.design.badges.MemberName
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.OnvoButton
import me.onvo.design.media.AudioBar
import me.onvo.design.media.Avatar
import me.onvo.design.media.AvatarStack
import me.onvo.design.media.CodeCard
import me.onvo.design.media.CoverBackdrop
import me.onvo.design.media.CoverFit
import me.onvo.design.media.CoverImage
import me.onvo.design.media.CropShape
import me.onvo.design.media.FileCard
import me.onvo.design.media.FilmCard
import me.onvo.design.media.GroupAvatar
import me.onvo.design.media.LinkCard
import me.onvo.design.media.LinkTarget
import me.onvo.design.media.MediaGrid
import me.onvo.design.media.MediaItem
import me.onvo.design.media.MediaResource
import me.onvo.design.media.MusicCard
import me.onvo.design.media.PickedImage
import me.onvo.design.media.StackPerson
import me.onvo.design.media.StoryRingState
import me.onvo.design.media.VideoEmbed
import me.onvo.design.media.artScrim
import me.onvo.design.media.rememberCoverTone
import me.onvo.design.media.rememberCroppedPhotoInput
import me.onvo.design.media.rememberPhotoPicker
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.platform.media.PhotoSpec
import me.onvo.platform.media.PickTypes
import me.onvo.platform.media.PickedMedia

/** Relative, so they come from wherever `MediaUrl.webOrigin` points. `shoot()` has these files. */
private val covers = listOf("abyss", "alley", "archer", "dunes", "embers", "ledge", "lighthouse").map { "/covers/$it.webp" }
private val photos = listOf("island", "ramen", "street", "torii").map { "/photos/$it.webp" }

private fun face(index: Int) = "/people/$index.webp"

@Composable
internal fun CoversPage() {
    GallerySection("Wide, square and upright") {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(OnvoSpacing.md)) {
            CoverImage(covers[0], "Abyss", Modifier.weight(1f))
            CoverImage(covers[1], "Alley", Modifier.weight(1f)) {
                Box(Modifier.matchParentSize().artScrim())
                Text(
                    "Alley",
                    Modifier.align(Alignment.BottomStart).padding(OnvoSpacing.md),
                    color = Color.White,
                    style = OnvoTheme.type.label,
                )
            }
        }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(OnvoSpacing.md)) {
            CoverImage(covers[2], "Archer", Modifier.weight(1f), aspect = 1f)
            CoverImage(photos[0], "Island", Modifier.weight(1f), aspect = 1f, fit = CoverFit.BlurredEdges)
            CoverImage(covers[3], "Dunes", Modifier.weight(1f), aspect = 3f / 4)
        }
    }
    GallerySection("Without art") {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(OnvoSpacing.md)) {
            for (title in listOf("Afterglow", "Timberline", "مغامرة")) CoverImage(null, title, Modifier.weight(1f), aspect = 4f / 3)
        }
    }
    GallerySection("Tone and backdrop") {
        for (cover in listOf(covers[4], covers[6])) {
            val tone = rememberCoverTone(cover, "Embers")
            Row(horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md)) {
                CoverImage(cover, "Embers", Modifier.weight(1f))
                Box(Modifier.weight(1f).aspectRatio(16f / 9).background(tone.color, OnvoShape.xl), Alignment.Center) {
                    Text("Tone", color = Color.White, style = OnvoTheme.type.headline)
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(120.dp).clip(OnvoShape.xl)) { CoverBackdrop(covers[5], "Ledge") }
    }
}

@Composable
internal fun PeoplePage() {
    GallerySection("Stories, live and sizes") {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Avatar(face(0), "Nora", size = 66.dp, ring = StoryRingState.Unseen)
            Avatar(face(1), "Kaito", size = 66.dp, ring = StoryRingState.Seen)
            Avatar(face(2), "Dayo", size = 66.dp, ring = StoryRingState.Own)
            Avatar(face(3), "Lina", size = 66.dp, isLive = true)
            Avatar(face(4), "Marco", size = 96.dp, ring = StoryRingState.Unseen)
            Avatar(face(5), "Ivy", size = 48.dp)
            Avatar(face(6), "Otis", size = 24.dp)
        }
    }
    GallerySection("Without a photo") {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Avatar(null, "Lena", size = 66.dp, ring = StoryRingState.Unseen)
            Avatar(null, "ليلى", size = 48.dp)
            Avatar(null, "…", size = 48.dp)
            Avatar(null, "Guest", size = 48.dp, isGuest = true)
            Avatar(null, "Kim", size = 24.dp)
        }
    }
    GallerySection("Together") {
        val people = List(6) { StackPerson("$it", "Person $it", if (it == 2) null else face(it)) }
        Row(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically) {
            AvatarStack(people.take(2))
            AvatarStack(people, total = 24)
            AvatarStack(people, total = 1_240, size = 40.dp)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            GroupAvatar(listOf(face(5), face(6)))
            GroupAvatar(emptyList())
        }
    }
}

@Composable
internal fun NamesPage() {
    GallerySection("Seals") {
        val seals = BadgeArtwork.entries.map { BadgeMark(it) }
        BadgeRow(seals, size = 40.dp)
        BadgeRow(seals)
    }
    GallerySection("Names") {
        MemberName("Nora Haddad", isVerified = true)
        MemberName("Kaito Mori", membershipBadge = "plus", style = OnvoTheme.type.title)
        MemberName(
            "Lina Karam",
            membershipBadge = "creator",
            creatorBadge = "crown",
            badges = listOf("onvo"),
            style = OnvoTheme.type.display,
        )
        MemberName("نورا حداد", membershipBadge = "creator", style = OnvoTheme.type.title)
        MemberName("A display name that does not fit into one line of a phone", membershipBadge = "plus", badges = listOf("play"))
        MemberName(
            "A display name that wraps on the page of a person",
            membershipBadge = "creator",
            style = OnvoTheme.type.display,
            wraps = true,
        )
    }
}

@Composable
internal fun PicturesPage() {
    for (count in listOf(1, 2, 3, 5)) {
        val items =
            remember(count) {
                MediaItem.list(List(count) { photos[it % photos.size] }).map { it.copy(caption = "Tap, pinch, pull down.") }
            }
        MediaGrid(items, maxHeight = 260.dp)
    }
}

@Composable
internal fun CardsPage() {
    for (url in listOf("https://www.example.com/articles/how-to-draw-light", "https://youtu.be/dQw4w9WgXcQ")) {
        LinkTarget.of(url)?.let { LinkCard(it) {} }
    }
    FilmCard(
        MediaResource(
            MediaResource.Kind.Film,
            "The last train",
            image = photos[3],
            backdrop = photos[2],
            overview = "A night guard finds a train that is on no timetable, and a passenger who has waited for it for years.",
            score = 78,
            minutes = 155,
            year = 2021,
        ),
    )
    MusicCard("Night drive", "Blue Harbour", covers[1], opens = true)
    FileCard("level-design-notes.pdf", "PDF, 2.4 MB", onOpen = {})
    CodeCard("val player = Player(speed = 4f)\nplayer.jump(height = 2f)", "Kotlin")
    VoiceNote(Color.Unspecified, OnvoTheme.colors.fill, isWave = true)
    VoiceNote(OnvoTheme.colors.onAction, OnvoTheme.colors.action, isWave = false)
}

@Composable
private fun VoiceNote(
    color: Color,
    background: Color,
    isWave: Boolean,
) {
    val length = 23_000L
    var isPlaying by remember { mutableStateOf(false) }
    var position by remember { mutableLongStateOf(if (isWave) 9_000L else 0L) }
    LaunchedEffect(isPlaying) {
        while (isPlaying) {
            delay(50)
            position += 50
            if (position >= length) {
                isPlaying = false
                position = 0
            }
        }
    }
    Box(Modifier.width(280.dp).background(background, OnvoShape.xl).padding(end = 14.dp)) {
        AudioBar(
            isPlaying = isPlaying,
            positionMs = position,
            durationMs = length,
            onToggle = { isPlaying = !isPlaying },
            onSeek = { position = it },
            levels = if (isWave) List(60) { 0.15f + 0.85f * abs(sin(it * 0.7f) * cos(it * 0.13f)) } else emptyList(),
            color = if (color == Color.Unspecified) OnvoTheme.colors.text else color,
        )
    }
}

@Composable
internal fun VideosPage() {
    for (index in 0..2) {
        VideoEmbed(MediaItem("/video/$index.mp4", isVideo = true, poster = covers[index], aspect = 16f / 9))
    }
}

@Composable
internal fun PhotosPage() {
    var picked by remember { mutableStateOf(emptyList<PickedMedia>()) }
    var note by remember { mutableStateOf("Nothing chosen yet") }
    val photo =
        rememberCroppedPhotoInput(listOf(CropShape.Free, CropShape.Round, CropShape.Post, CropShape.Cover), PhotoSpec.Post) {
            picked = listOf(it.media)
            note = "${it.width} x ${it.height}, ${it.bytes.size / 1024} KB"
        }
    val many =
        rememberPhotoPicker(max = 4, types = PickTypes.ImagesAndVideos) { media ->
            picked = media
            note = media.joinToString("\n") { "${it.mimeType} ${it.width} x ${it.height}" }
        }
    GallerySection("Pick, take and crop") {
        OnvoButton("Pick and crop", photo::pick, kind = ButtonKind.Secondary)
        if (photo.hasCamera) OnvoButton("Take a photo", photo::takePhoto, kind = ButtonKind.Secondary)
        OnvoButton("Pick up to four", many::pick, kind = ButtonKind.Secondary)
        Text(note, style = OnvoTheme.type.body)
        for (media in picked) {
            PickedImage(media, null, Modifier.width(220.dp).aspectRatio(media.aspect ?: 1f).clip(OnvoShape.xl))
        }
    }
}
