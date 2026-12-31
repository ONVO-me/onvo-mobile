package me.onvo.feature.membership.gift

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.onvo.core.state.value
import me.onvo.design.badges.BadgeArtwork
import me.onvo.design.badges.BadgeSeal
import me.onvo.design.media.Avatar
import me.onvo.design.media.RemoteImage
import me.onvo.design.theme.OnvoColors
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.account.AccountRepository
import me.onvo.domain.people.Author
import org.koin.mp.KoinPlatform

/**
 * Fanned showcase of Plus public-page looks with a recipient pill at the bottom,
 * matching ONVO 4.0.1 `PagesStage.swift`.
 */
@Composable
internal fun PagesStage(
    person: Author?,
    modifier: Modifier = Modifier,
) {
    val accountRepo = remember { KoinPlatform.getKoinOrNull()?.getOrNull<AccountRepository>() }
    val details = accountRepo?.account?.collectAsStateWithLifecycle()?.value?.value
    val plusLookUrls =
        remember(details) {
            details
                ?.looks
                ?.filter { it.isPlus }
                ?.mapNotNull { it.linkImage?.url ?: it.image.url.takeIf(String::isNotBlank) }
                ?.take(3)
                .orEmpty()
        }
    val shape = RoundedCornerShape(30.dp)
    Box(
        modifier
            .fillMaxWidth()
            .height(214.dp)
            .clip(shape)
            .background(
                Brush.linearGradient(
                    listOf(Color(0xFF1A1724), Color(0xFF28203B), Color(0xFF14121B)),
                ),
            ).border(1.dp, Color.White.copy(alpha = 0.14f), shape),
        contentAlignment = Alignment.Center,
    ) {
        val cardOffsets = listOf(Triple((-68).dp, 12.dp, -10f), Triple(68.dp, 12.dp, 10f), Triple(0.dp, (-6).dp, 0f))
        val fallbackGradients =
            listOf(
                listOf(Color(0xFF5D3FD3), Color(0xFF2B1C63)),
                listOf(Color(0xFF0E7C7B), Color(0xFF0A3D3D)),
                listOf(Color(0xFFD93B6A), Color(0xFF59142B)),
            )
        cardOffsets.forEachIndexed { idx, (dx, dy, angle) ->
            val cardShape = RoundedCornerShape(18.dp)
            val url = plusLookUrls.getOrNull(idx)
            Box(
                Modifier
                    .offset(x = dx, y = dy)
                    .rotate(angle)
                    .zIndex(if (idx == 2) 2f else 1f)
                    .size(width = 104.dp, height = 148.dp)
                    .clip(cardShape)
                    .background(Brush.verticalGradient(fallbackGradients[idx]))
                    .border(1.dp, Color.White.copy(alpha = 0.22f), cardShape),
            ) {
                if (!url.isNullOrBlank()) {
                    RemoteImage(url, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                }
            }
        }
        if (person != null) {
            Row(
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 14.dp)
                    .zIndex(3f)
                    .background(Color.White, OnvoShape.pill)
                    .padding(start = 6.dp, end = 12.dp, top = 5.dp, bottom = 5.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Avatar(person.avatarUrl, person.name, size = 28.dp)
                Text(
                    person.name,
                    style = OnvoTheme.type.callout.copy(fontWeight = FontWeight.SemiBold),
                    color = OnvoColors.Ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                BadgeSeal(BadgeArtwork.Plus, size = 18.dp)
            }
        }
    }
}
