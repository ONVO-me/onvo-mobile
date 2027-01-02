package me.onvo.feature.compose.story

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.onvo.core.stories.RingStyle
import me.onvo.design.controls.pressable
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.media.MeltingArt
import me.onvo.design.media.RemoteImage
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoColors
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.account.PreferencesRepository
import me.onvo.domain.games.GamesRepository
import me.onvo.domain.people.Author
import me.onvo.domain.session.SessionStore
import me.onvo.domain.session.member
import me.onvo.navigation.Sheet
import me.onvo.shared.people.story.StoryRingCard
import org.koin.mp.KoinPlatform

/**
 * Redesigned ONVO 4.0.1 Story Start Page (`StoryStartPage.swift`):
 * - Large lemon Photo hero tile with fanned story preview cards (`StoryCardFan` + `StoryScenery`)
 * - 3-column compact row: Camera (`FinderCorners`), Text (`Aa` tilted pill), Game (`MeltingArt` cover)
 * - Inline `StoryRingCard` customizer (hides duplicate Explore Plus CTA when a composer notice is up)
 */
@Composable
internal fun StoryStart(
    hasNotice: Boolean,
    me: Author?,
    onLibrary: () -> Unit,
    onCamera: (() -> Unit)?,
    onText: () -> Unit,
    onGame: () -> Unit,
    modifier: Modifier = Modifier,
    onPresent: (Sheet) -> Unit = {},
    session: SessionStore? = remember { KoinPlatform.getKoinOrNull()?.getOrNull<SessionStore>() },
    preferences: PreferencesRepository? = remember { KoinPlatform.getKoinOrNull()?.getOrNull<PreferencesRepository>() },
    games: GamesRepository? = remember { KoinPlatform.getKoinOrNull()?.getOrNull<GamesRepository>() },
) {
    val sessionState = session?.state?.collectAsStateWithLifecycle()?.value
    val prefState = preferences?.preferences?.collectAsStateWithLifecycle()?.value
    val storeState = games?.store?.collectAsStateWithLifecycle()?.value

    LaunchedEffect(games) {
        if (games != null && storeState != null && storeState.featured.isEmpty() && storeState.popular.isEmpty()) {
            games.loadStore()
        }
    }

    val sampleGame =
        remember(storeState) {
            storeState?.let { (it.featured + it.popular + it.topRated).firstOrNull { g -> !g.cover.isNullOrBlank() } }
        }
    val member = sessionState?.member
    val activeAuthor = me ?: member?.author
    val hasPlus = member?.permissions?.isPlus == true
    val savedRing = prefState?.shown?.ring ?: RingStyle.parse(activeAuthor?.storyRing)

    val tall = if (hasNotice) 196.dp else 248.dp
    val low = if (hasNotice) 132.dp else 146.dp
    val colors = OnvoTheme.colors

    Box(modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier
                .widthIn(max = 520.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = OnvoSpacing.page, vertical = OnvoSpacing.md),
            verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
        ) {
            // 1. Large Lemon Photo/Video Tile
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(tall)
                    .pressable(onLibrary, shape = OnvoShape.card, label = tr("stories.composer.media"))
                    .clip(OnvoShape.card)
                    .background(OnvoColors.Lemon),
            ) {
                StoryCardFan(
                    avatarUrl = activeAuthor?.avatarUrlLarge ?: activeAuthor?.avatarUrl,
                    cardHeight = tall * 0.87f,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(end = 18.dp, bottom = 10.dp),
                )
                Icon(
                    icon = OnvoIcon.Image,
                    label = null,
                    isSolid = true,
                    size = 32.dp,
                    tint = colors.onAction,
                    modifier = Modifier.align(Alignment.TopStart).padding(18.dp),
                )
                Text(
                    text = tr("stories.composer.media"),
                    style = OnvoTheme.type.title2,
                    color = colors.onAction,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.align(Alignment.BottomStart).padding(18.dp),
                )
            }

            // 2. Three-tile Row: Camera, Text, Game
            Row(
                Modifier.fillMaxWidth().height(low),
                horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
            ) {
                if (onCamera != null) {
                    Box(
                        Modifier
                            .weight(1f)
                            .fillMaxSize()
                            .pressable(onCamera, shape = OnvoShape.card, label = tr("stories.editor.camera"))
                            .clip(OnvoShape.card)
                            .background(if (colors.isDark) Color(0xFF1C1C1C) else Color(0xFF1B1E17)),
                    ) {
                        Box(Modifier.align(Alignment.Center).offset(y = (-8).dp), Alignment.Center) {
                            FinderCorners(Modifier.size(62.dp))
                            Icon(OnvoIcon.Camera, null, isSolid = true, size = 30.dp, tint = Color.White)
                        }
                        Text(
                            text = tr("stories.editor.camera"),
                            style = OnvoTheme.type.label,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.align(Alignment.BottomStart).padding(14.dp),
                        )
                    }
                }

                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxSize()
                        .pressable(onText, shape = OnvoShape.card, label = tr("stories.composer.text"))
                        .clip(OnvoShape.card)
                        .background(if (colors.isDark) Color(0xFF1C1C1C) else Color(0xFFE9EFDC)),
                ) {
                    Box(
                        Modifier
                            .align(Alignment.Center)
                            .offset(y = (-10).dp)
                            .rotate(-7f)
                            .shadow(6.dp, RoundedCornerShape(13.dp))
                            .background(Color.White, RoundedCornerShape(13.dp))
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "Aa",
                            fontFamily = FontFamily.Serif,
                            fontSize = 30.sp,
                            fontWeight = FontWeight.Medium,
                            color = OnvoColors.Ink,
                            maxLines = 1,
                        )
                    }
                    Text(
                        text = tr("stories.composer.text"),
                        style = OnvoTheme.type.label,
                        color = colors.text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.align(Alignment.BottomStart).padding(14.dp),
                    )
                }

                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxSize()
                        .pressable(onGame, shape = OnvoShape.card, label = tr("stories.composer.game"))
                        .clip(OnvoShape.card)
                        .background(if (colors.isDark) Color(0xFF22241F) else Color(0xFF242B1A)),
                ) {
                    if (sampleGame != null) {
                        MeltingArt(
                            url = sampleGame.cover,
                            title = sampleGame.title,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Icon(
                            OnvoIcon.Games,
                            null,
                            isSolid = true,
                            size = 32.dp,
                            tint = Color.White,
                            modifier = Modifier.align(Alignment.Center).offset(y = (-8).dp),
                        )
                    }
                    Text(
                        text = tr("stories.composer.game"),
                        style = OnvoTheme.type.label,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.align(Alignment.BottomStart).padding(14.dp),
                    )
                }
            }

            // 3. Inline Custom Story Rings Card
            StoryRingCard(
                me = activeAuthor,
                savedRing = savedRing,
                hasPlus = hasPlus,
                preferences = preferences,
                isOffer = !hasNotice,
                onPresent = onPresent,
            )
        }
    }
}

@Composable
private fun StoryCardFan(
    avatarUrl: String?,
    cardHeight: Dp,
    modifier: Modifier = Modifier,
) {
    val rtl = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1f else 1f
    val cardWidth = cardHeight * 0.61f
    val shape = RoundedCornerShape(16.dp)
    Box(modifier.size(cardWidth * 1.38f, cardHeight)) {
        // Back card: daytime hills & sun
        Box(
            Modifier
                .align(Alignment.CenterStart)
                .size(cardWidth, cardHeight * 0.94f)
                .rotate(-10f * rtl)
                .shadow(8.dp, shape)
                .clip(shape)
                .border(2.dp, Color.White, shape),
        ) {
            StoryScenery(isEvening = false)
            StoryTopBars()
        }
        // Front card: user avatar or evening scenery
        Box(
            Modifier
                .align(Alignment.CenterEnd)
                .size(cardWidth, cardHeight * 0.96f)
                .rotate(6f * rtl)
                .shadow(10.dp, shape)
                .clip(shape)
                .border(2.dp, Color.White, shape),
        ) {
            if (!avatarUrl.isNullOrBlank()) {
                RemoteImage(avatarUrl, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            } else {
                StoryScenery(isEvening = true)
            }
            StoryTopBars()
        }
    }
}

@Composable
private fun StoryTopBars() {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        repeat(3) { index ->
            Box(
                Modifier
                    .weight(1f)
                    .height(2.5.dp)
                    .background(Color.White.copy(alpha = if (index == 0) 0.95f else 0.42f), OnvoShape.pill),
            )
        }
    }
}

@Composable
private fun StoryScenery(isEvening: Boolean) {
    Canvas(Modifier.fillMaxSize()) {
        drawRect(
            brush =
                Brush.verticalGradient(
                    if (isEvening) {
                        listOf(Color(0xFF1F2B4D), Color(0xFF6B4E71), Color(0xFFD98A6C))
                    } else {
                        listOf(Color(0xFF70B9F5), Color(0xFFAEDDFC), Color(0xFFEBF6DF))
                    },
                ),
        )
        drawCircle(
            color = if (isEvening) Color(0xFFFFD8A8) else Color(0xFFFFF3B0),
            radius = size.width * 0.16f,
            center = Offset(size.width * 0.72f, size.height * 0.28f),
        )
        val backHill =
            Path().apply {
                moveTo(0f, size.height * 0.72f)
                quadraticTo(size.width * 0.35f, size.height * 0.56f, size.width, size.height * 0.70f)
                lineTo(size.width, size.height)
                lineTo(0f, size.height)
                close()
            }
        drawPath(backHill, if (isEvening) Color(0xFF2B324B) else Color(0xFF6AA85E))
        val frontHill =
            Path().apply {
                moveTo(0f, size.height * 0.80f)
                quadraticTo(size.width * 0.62f, size.height * 0.66f, size.width, size.height * 0.82f)
                lineTo(size.width, size.height)
                lineTo(0f, size.height)
                close()
            }
        drawPath(frontHill, if (isEvening) Color(0xFF181D2E) else Color(0xFF427A3B))
    }
}

@Composable
private fun FinderCorners(modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val stroke = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round)
        val color = Color.White.copy(alpha = 0.55f)
        val arm = size.minDimension * 0.24f
        val r = 10.dp.toPx()
        val w = size.width
        val h = size.height

        fun corner(
            x0: Float,
            y0: Float,
            dx: Float,
            dy: Float,
        ) {
            val p =
                Path().apply {
                    moveTo(x0, y0 + dy * arm)
                    lineTo(x0, y0 + dy * r)
                    quadraticTo(x0, y0, x0 + dx * r, y0)
                    lineTo(x0 + dx * arm, y0)
                }
            drawPath(p, color, style = stroke)
        }
        corner(0f, 0f, 1f, 1f)
        corner(w, 0f, -1f, 1f)
        corner(0f, h, 1f, -1f)
        corner(w, h, -1f, -1f)
    }
}
