package me.onvo.feature.profile.looks

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.delay
import me.onvo.core.text.Strings
import me.onvo.design.badges.LockMark
import me.onvo.design.controls.pressable
import me.onvo.design.media.ImagePlaceholder
import me.onvo.design.media.RemoteImage
import me.onvo.design.theme.OnvoColors
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.people.LookCategory
import me.onvo.domain.people.ProfileLook
import me.onvo.domain.people.ProfileSkin
import me.onvo.domain.people.foldedForSearch

/** Renders one server-rendered public page look picture with hairline edge and optional quiet lock badge. */
@Composable
internal fun LookPicture(
    picture: ProfileLook.Picture,
    radius: Dp,
    modifier: Modifier = Modifier,
    isLocked: Boolean = false,
    motionUrl: String? = null,
) {
    val shape = RoundedCornerShape(radius)
    Box(
        modifier
            .aspectRatio(picture.ratio.coerceIn(0.45f, 2.0f))
            .clip(shape)
            .border(0.5.dp, OnvoTheme.colors.hairline, shape),
    ) {
        RemoteImage(
            url = picture.url,
            label = null,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop,
        )
        // Animated look preview rendered over the still image while it loads.
        if (motionUrl != null) {
            RemoteImage(
                url = motionUrl,
                label = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
                placeholder = ImagePlaceholder.None,
            )
        }
        if (isLocked) {
            LockMark(
                size = 22.dp,
                isQuiet = true,
                modifier = Modifier.align(Alignment.TopEnd).padding(7.dp),
            )
        }
    }
}

/**
 * Horizontal thumbnail strip for quick look switching with RTL-safe initial centering and
 * "New" lemon dots for newly released server looks.
 */
@Composable
internal fun LookStrip(
    looks: List<ProfileLook>,
    front: ProfileSkin?,
    newSkins: Set<ProfileSkin>,
    onSelect: (ProfileSkin) -> Unit,
    modifier: Modifier = Modifier,
    thumbWidth: Dp = 46.dp,
) {
    val listState = rememberLazyListState()
    val frontIndex = looks.indexOfFirst { it.skin == front }

    // Initial RTL-safe scroll (double-scroll after layout settle guards against RTL jump to 0).
    LaunchedEffect(looks.size) {
        if (frontIndex >= 0) {
            listState.scrollToItem(frontIndex)
            delay(80)
            listState.scrollToItem(frontIndex)
        }
    }

    LaunchedEffect(front) {
        if (frontIndex >= 0) {
            listState.animateScrollToItem(frontIndex)
        }
    }

    val colors = OnvoTheme.colors
    LazyRow(
        state = listState,
        modifier = modifier.height(thumbWidth * 1.25f + 10.dp),
        contentPadding = PaddingValues(horizontal = OnvoSpacing.page),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items(looks, key = { it.skin.wire }, contentType = { "look-thumb" }) { look ->
            val isSelected = look.skin == front
            val frameShape = RoundedCornerShape(12.dp)
            Box(
                Modifier
                    .pressable({ onSelect(look.skin) }, shape = frameShape, label = look.name(Strings.language.value))
                    .then(if (isSelected) Modifier.border(2.dp, colors.ring, frameShape) else Modifier)
                    .padding(3.dp),
            ) {
                LookPicture(
                    picture = look.image,
                    radius = 9.dp,
                    modifier = Modifier.width(thumbWidth),
                )
                if (look.skin in newSkins) {
                    Box(
                        Modifier
                            .align(Alignment.TopEnd)
                            .offset(x = 3.dp, y = (-3).dp)
                            .size(11.dp)
                            .background(OnvoColors.Lemon, CircleShape)
                            .border(1.5.dp, OnvoColors.Ink, CircleShape),
                    )
                }
            }
        }
    }
}

internal object LooksSearch {
    fun categoryTitle(
        category: LookCategory,
        language: String,
    ): String? {
        category.name.own(language)?.let { return it }
        val key = "looks.mood.${category.id}"
        val local = Strings.text(key, language)
        if (local != key && local.isNotBlank()) return local
        return category.name.shown(language).takeIf { it.isNotBlank() }
    }

    fun categories(looks: List<ProfileLook>): List<LookCategory> {
        val ids = linkedSetOf<String>()
        looks.forEach { look -> look.moods.forEach { if (it.isNotBlank()) ids += it } }
        return ids.map { mood ->
            LookCategory(
                id = mood,
                looks = looks.filter { mood in it.moods }.map { it.skin }.toImmutableList(),
            )
        }
    }

    fun find(
        query: String,
        category: LookCategory?,
        looks: List<ProfileLook>,
    ): List<ProfileLook> {
        val base =
            if (category == null) {
                looks
            } else {
                val bySkin = looks.associateBy { it.skin }
                category.looks.mapNotNull { bySkin[it] }
            }
        val tokens =
            foldedForSearch(query.trim())
                .split(Regex("\\s+"))
                .filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return base
        return base.filter { look ->
            val haystack = foldedForSearch((look.name.all + look.about.all).joinToString(" "))
            tokens.all { it in haystack }
        }
    }
}
