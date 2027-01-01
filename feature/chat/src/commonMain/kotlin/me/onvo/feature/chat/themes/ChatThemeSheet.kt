package me.onvo.feature.chat.themes

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import me.onvo.core.result.getOrNull
import me.onvo.design.badges.LockMark
import me.onvo.design.components.CardPages
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.OnvoSheet
import me.onvo.design.controls.SheetHeader
import me.onvo.design.controls.SheetStyle
import me.onvo.design.controls.pressable
import me.onvo.design.haptics.rememberHaptics
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.media.LookLight
import me.onvo.design.media.rememberPhotoPicker
import me.onvo.design.text.tr
import me.onvo.design.theme.LocalLanguage
import me.onvo.design.theme.OnvoRadius
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.chats.ChatBackground
import me.onvo.domain.chats.ChatLine
import me.onvo.domain.chats.ChatSkin
import me.onvo.domain.chats.ChatSkinList
import me.onvo.platform.media.MediaFiles
import me.onvo.platform.media.PhotoSpec
import org.koin.compose.koinInject

private sealed interface ThemeChoice {
    val id: String

    data object Photo : ThemeChoice {
        override val id = "__photo__"
    }

    data object None : ThemeChoice {
        override val id = "__none__"
    }

    data class Server(
        val skin: ChatSkin,
    ) : ThemeChoice {
        override val id get() = skin.id
    }
}

internal data class SampleBubble(
    val text: String,
    val isMine: Boolean,
)

/**
 * Full-card swipeable chat theme & custom wallpaper picker matching ONVO 4.0.1 `ChatThemeView`:
 * `[Photo, None, ...serverThemes]` with live message preview, thumbnail strip, and Plus gating.
 */
@Composable
internal fun ChatThemeSheet(
    savedThemeId: String?,
    savedBackground: ChatBackground?,
    catalog: ChatSkinList,
    recentLines: List<ChatLine>,
    hasPlus: Boolean,
    isApplying: Boolean,
    onApplyTheme: (String?) -> Unit,
    onApplyPhoto: (ByteArray, Int, Int) -> Unit,
    onUpgrade: () -> Unit,
    onDismiss: () -> Unit,
) {
    val language = LocalLanguage.current
    val haptics = rememberHaptics()
    val scope = rememberCoroutineScope()
    val media = koinInject<MediaFiles>()

    val choices =
        remember(catalog.items) {
            listOf(ThemeChoice.Photo, ThemeChoice.None) + catalog.items.map { ThemeChoice.Server(it) }
        }
    val initialId =
        remember(savedThemeId, savedBackground) {
            when {
                savedBackground != null -> ThemeChoice.Photo.id
                savedThemeId != null -> savedThemeId
                else -> ThemeChoice.None.id
            }
        }
    var selectedId by remember(initialId) { mutableStateOf(initialId) }
    var pickedPhoto by remember { mutableStateOf<Triple<ByteArray, Int, Int>?>(null) }

    val picker =
        rememberPhotoPicker { items ->
            val first = items.firstOrNull() ?: return@rememberPhotoPicker
            scope.launch {
                val prepared = media.preparePhoto(first, PhotoSpec.Header).getOrNull() ?: return@launch
                pickedPhoto = Triple(prepared.bytes, prepared.width, prepared.height)
                selectedId = ThemeChoice.Photo.id
            }
        }

    val samples =
        remember(recentLines) {
            recentLines
                .filter { !it.message.removed && !it.message.body.isNullOrBlank() }
                .takeLast(6)
                .map { SampleBubble(it.message.body!!.trim(), it.isMine) }
        }
    val fallbackSamples =
        listOf(
            SampleBubble(tr("chat.idea.hello"), isMine = false),
            SampleBubble(tr("chat.idea.play"), isMine = true),
            SampleBubble(tr("chat.idea.tonight"), isMine = false),
        )
    val previewMessages = samples.ifEmpty { fallbackSamples }

    val currentChoice = choices.firstOrNull { it.id == selectedId } ?: ThemeChoice.None
    val glowUrl =
        when (currentChoice) {
            ThemeChoice.Photo -> savedBackground?.side(OnvoTheme.colors.isDark)?.image?.url
            ThemeChoice.None -> null
            is ThemeChoice.Server -> currentChoice.skin.side(OnvoTheme.colors.isDark).image?.url
        }

    val needsPlus =
        when (currentChoice) {
            ThemeChoice.Photo -> !hasPlus && catalog.photoNeedsPlus
            ThemeChoice.None -> false
            is ThemeChoice.Server -> !hasPlus && currentChoice.skin.isPlus
        }
    val hasChanged =
        when (currentChoice) {
            ThemeChoice.Photo -> pickedPhoto != null
            ThemeChoice.None -> savedThemeId != null || savedBackground != null
            is ThemeChoice.Server -> currentChoice.skin.id != savedThemeId || savedBackground != null
        }

    OnvoSheet(onDismiss, SheetStyle.Tall) {
        Box(Modifier.fillMaxWidth()) {
            LookLight(url = glowUrl, modifier = Modifier.matchParentSize())
            Column(Modifier.fillMaxWidth()) {
                SheetHeader(tr("inbox.theme.title"), onClose = onDismiss)
                CardPages(
                    items = choices,
                    idOf = { it.id },
                    front = selectedId,
                    onFrontChange = {
                        haptics.select()
                        selectedId = it
                    },
                    ratio = 0.68f,
                    modifier = Modifier.fillMaxWidth().height(340.dp),
                    maxHeight = 340.dp,
                    onTapFront = { choice -> if (choice == ThemeChoice.Photo) picker.pick() },
                ) { choice ->
                    ThemePreviewCard(
                        choice = choice,
                        savedBackground = savedBackground,
                        pickedBytes = pickedPhoto?.first,
                        samples = previewMessages,
                        language = language,
                        isLocked =
                            !hasPlus &&
                                when (choice) {
                                    ThemeChoice.Photo -> catalog.photoNeedsPlus
                                    ThemeChoice.None -> false
                                    is ThemeChoice.Server -> choice.skin.isPlus
                                },
                    )
                }

                Spacer(Modifier.height(OnvoSpacing.md))

                LazyRow(
                    contentPadding = PaddingValues(horizontal = OnvoSpacing.page, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(choices, key = { it.id }) { choice ->
                        ThemeThumb(
                            choice = choice,
                            savedBackground = savedBackground,
                            pickedBytes = pickedPhoto?.first,
                            isSelected = choice.id == selectedId,
                            isLocked =
                                !hasPlus &&
                                    when (choice) {
                                        ThemeChoice.Photo -> catalog.photoNeedsPlus
                                        ThemeChoice.None -> false
                                        is ThemeChoice.Server -> choice.skin.isPlus
                                    },
                            language = language,
                            onClick = {
                                haptics.select()
                                selectedId = choice.id
                                if (choice == ThemeChoice.Photo && pickedPhoto == null) picker.pick()
                            },
                        )
                    }
                }

                Text(
                    tr("inbox.theme.everybody"),
                    style = OnvoTheme.type.meta,
                    color = OnvoTheme.colors.textSecondary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = OnvoSpacing.page, vertical = OnvoSpacing.sm),
                )

                val buttonTitle =
                    when {
                        currentChoice == ThemeChoice.Photo && pickedPhoto == null -> tr("inbox.theme.photo.choose")
                        needsPlus -> tr("membership.action.explorePlus")
                        else -> tr("inbox.theme.set")
                    }
                OnvoButton(
                    title = buttonTitle,
                    onClick = {
                        when {
                            currentChoice == ThemeChoice.Photo && pickedPhoto == null -> picker.pick()
                            needsPlus -> onUpgrade()
                            currentChoice == ThemeChoice.Photo -> {
                                val (bytes, w, h) = pickedPhoto ?: return@OnvoButton
                                onApplyPhoto(bytes, w, h)
                            }
                            currentChoice == ThemeChoice.None -> onApplyTheme(null)
                            currentChoice is ThemeChoice.Server -> onApplyTheme(currentChoice.skin.id)
                        }
                    },
                    size = ButtonSize.Large,
                    fullWidth = true,
                    isLoading = isApplying,
                    enabled = !isApplying && (hasChanged || (currentChoice == ThemeChoice.Photo && pickedPhoto == null) || needsPlus),
                    modifier = Modifier.padding(horizontal = OnvoSpacing.page).padding(bottom = OnvoSpacing.lg),
                )
            }
        }
    }
}

@Composable
private fun ThemePreviewCard(
    choice: ThemeChoice,
    savedBackground: ChatBackground?,
    pickedBytes: ByteArray?,
    samples: List<SampleBubble>,
    language: String,
    isLocked: Boolean,
) {
    val look =
        when (choice) {
            ThemeChoice.Photo -> ChatLook.of(skin = null, background = savedBackground, localPhotoBytes = pickedBytes)
            ThemeChoice.None -> ChatLook.of(null)
            is ThemeChoice.Server -> ChatLook.of(choice.skin)
        }
    val localBytes = if (choice == ThemeChoice.Photo) pickedBytes else null
    val title =
        when (choice) {
            ThemeChoice.Photo -> tr("inbox.theme.photo")
            ThemeChoice.None -> tr("inbox.theme.none")
            is ThemeChoice.Server -> choice.skin.name.shown(language).ifBlank { choice.skin.id }
        }
    val shape = RoundedCornerShape(28.dp)
    Box(
        Modifier
            .fillMaxSize()
            .clip(shape)
            .border(1.dp, OnvoTheme.colors.hairline, shape),
    ) {
        ChatGround(look, Modifier.fillMaxSize(), localPhotoBytes = localBytes)
        Column(
            Modifier.fillMaxSize().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.Bottom),
        ) {
            if (choice == ThemeChoice.Photo && pickedBytes == null && savedBackground == null) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            Modifier.size(54.dp).background(OnvoTheme.colors.fill, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(OnvoIcon.ImagePlus, null, size = 24.dp, tint = OnvoTheme.colors.text)
                        }
                        Text(
                            tr("inbox.theme.photo.choose"),
                            style = OnvoTheme.type.label,
                            color = OnvoTheme.colors.textSecondary,
                        )
                    }
                }
            }
            for (bubble in samples) {
                Box(
                    Modifier.fillMaxWidth(),
                    contentAlignment = if (bubble.isMine) Alignment.CenterEnd else Alignment.CenterStart,
                ) {
                    val bubbleModifier =
                        if (bubble.isMine) {
                            Modifier.background(look.mineBrush, RoundedCornerShape(16.dp))
                        } else {
                            Modifier.background(look.theirs, RoundedCornerShape(16.dp))
                        }
                    Text(
                        text = bubble.text,
                        style = OnvoTheme.type.meta,
                        color = if (bubble.isMine) look.onMine else look.onTheirs,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = bubbleModifier.widthIn(max = 170.dp).padding(horizontal = 11.dp, vertical = 7.dp),
                    )
                }
            }
            Row(
                Modifier
                    .align(Alignment.CenterHorizontally)
                    .padding(top = 4.dp)
                    .background(Color.Black.copy(alpha = 0.45f), OnvoShape.pill)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(title, style = OnvoTheme.type.caption.copy(fontWeight = FontWeight.SemiBold), color = Color.White)
                if (isLocked) LockMark(size = 12.dp)
            }
        }
    }
}

@Composable
private fun ThemeThumb(
    choice: ThemeChoice,
    savedBackground: ChatBackground?,
    pickedBytes: ByteArray?,
    isSelected: Boolean,
    isLocked: Boolean,
    language: String,
    onClick: () -> Unit,
) {
    val look =
        when (choice) {
            ThemeChoice.Photo -> ChatLook.of(null, savedBackground, pickedBytes)
            ThemeChoice.None -> ChatLook.of(null)
            is ThemeChoice.Server -> ChatLook.of(choice.skin)
        }
    val colors = OnvoTheme.colors
    val label =
        when (choice) {
            ThemeChoice.Photo -> tr("inbox.theme.photo")
            ThemeChoice.None -> tr("inbox.theme.none")
            is ThemeChoice.Server -> choice.skin.name.shown(language).ifBlank { choice.skin.id }
        }
    Column(
        Modifier.width(68.dp).pressable(onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box(
            Modifier
                .size(width = 64.dp, height = 82.dp)
                .border(2.dp, if (isSelected) colors.text else Color.Transparent, OnvoShape.xl)
                .padding(3.dp)
                .clip(RoundedCornerShape(OnvoRadius.lg))
                .border(1.dp, colors.hairline, RoundedCornerShape(OnvoRadius.lg)),
        ) {
            ChatGround(look, Modifier.fillMaxSize(), localPhotoBytes = if (choice == ThemeChoice.Photo) pickedBytes else null)
            if (choice == ThemeChoice.Photo && pickedBytes == null && savedBackground == null) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Icon(OnvoIcon.ImagePlus, null, size = 20.dp, tint = colors.textSecondary)
                }
            } else {
                Column(Modifier.fillMaxSize().padding(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box(Modifier.width(26.dp).height(10.dp).background(look.theirs, CircleShape))
                    Spacer(Modifier.weight(1f))
                    Box(Modifier.align(Alignment.End).width(30.dp).height(10.dp).background(look.mineBrush, CircleShape))
                }
            }
            if (isLocked) {
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(4.dp)
                        .size(18.dp)
                        .background(Color.Black.copy(alpha = 0.55f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    LockMark(size = 11.dp)
                }
            }
        }
        Text(
            text = label,
            style = OnvoTheme.type.caption.copy(fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal),
            color = if (isSelected) colors.text else colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
