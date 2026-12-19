package me.onvo.ui.feature.share

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import coil3.compose.LocalPlatformContext
import io.github.nativra.cupertino.icons.CupertinoIcon
import io.github.nativra.cupertino.icons.CupertinoIcons
import io.github.nativra.ui.sheet.AdaptiveBottomSheet
import io.github.nativra.ui.sheet.rememberAdaptiveSheetState
import kotlinx.coroutines.launch
import me.onvo.domain.feature.profile.SocialLinkKind
import me.onvo.domain.share.PostShareFormatter
import me.onvo.platform.system.Clipboard
import me.onvo.platform.system.GallerySaver
import me.onvo.platform.system.ShareSheet as PlatformShareSheet
import me.onvo.presentation.feature.share.ClientOnlyShareCardExportPolicy
import me.onvo.presentation.feature.share.ShareCardExportPolicy
import me.onvo.presentation.feature.share.ShareCardGateResult
import me.onvo.presentation.feature.share.ShareLinkIntents
import me.onvo.presentation.feature.share.ShareSocialTarget
import me.onvo.ui.common.SocialBrand
import me.onvo.ui.common.autoDirection
import me.onvo.ui.common.tr
import me.onvo.ui.image.OnvoAsyncImage
import me.onvo.ui.theme.OnvoColor
import me.onvo.ui.theme.OnvoFont
import me.onvo.ui.theme.OnvoRadius
import me.onvo.ui.theme.OnvoSpacing
import me.onvo.ui.theme.pressScale
import org.koin.compose.koinInject

/** Whether [ShareSheet] is sharing a Q&A post or a user profile. */
enum class ShareSheetKind {
    Post,
    Profile,
}

/** Active tab inside [ShareSheet]; defaults to [Link] matching iOS `ShareSheet.swift`. */
enum class ShareSheetMode {
    Card,
    Link,
}

/**
 * Share sheet for a post or profile supporting both **Link** mode (default) and
 * **Card** mode (12 visual story-card templates exported offscreen at 1080×1920 PNG).
 *
 * Mirrors iOS `Features/Common/ShareSheet.swift` while fixing:
 * - RFC 3986 percent-encoding of link intent params (`&`, `=`, `+`, `#` escaped)
 * - Coil-cached avatar loading instead of uncached downloads
 * - Off-main-thread PNG encoding + bounded LRU render caching
 * - RTL-mirrored promo chevron
 * - Pluggable [ShareCardExportPolicy] supporting client gating + server enforcement hook
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShareSheet(
    url: String,
    onDismiss: () -> Unit,
    kind: ShareSheetKind = ShareSheetKind.Post,
    text: String = "",
    avatarUrl: String? = null,
    displayName: String? = null,
    username: String? = null,
    verified: Boolean = false,
    bodyText: String? = null,
    question: String? = null,
    guestAvatarUrl: String? = null,
    plusActive: Boolean = false,
    onOpenPremium: () -> Unit = {},
    initialMode: ShareSheetMode = ShareSheetMode.Link,
    exportPolicy: ShareCardExportPolicy = remember { ClientOnlyShareCardExportPolicy() },
    platformShareSheet: PlatformShareSheet = koinInject(),
    gallerySaver: GallerySaver = koinInject(),
    clipboard: Clipboard = koinInject(),
) {
    val sheetState = rememberAdaptiveSheetState(skipPartiallyExpanded = true)
    val platformContext = LocalPlatformContext.current
    val uriHandler = LocalUriHandler.current
    val scope = rememberCoroutineScope()

    var mode by remember { mutableStateOf(initialMode) }
    var template by remember { mutableStateOf(ShareCardTemplate.initial) }
    var avatarImage by remember(avatarUrl) { mutableStateOf<ImageBitmap?>(null) }
    var guestAvatarImage by remember(guestAvatarUrl) { mutableStateOf<ImageBitmap?>(null) }
    var copied by remember(url) { mutableStateOf(false) }

    LaunchedEffect(avatarUrl) {
        if (avatarImage == null && !avatarUrl.isNullOrBlank()) {
            avatarImage = loadCachedCardAvatar(avatarUrl, platformContext)
        }
    }
    LaunchedEffect(guestAvatarUrl, kind) {
        if (guestAvatarImage == null && kind == ShareSheetKind.Post && !guestAvatarUrl.isNullOrBlank()) {
            guestAvatarImage = loadCachedCardAvatar(guestAvatarUrl, platformContext)
        }
    }

    val resolvedUsername = remember(username, text) {
        username ?: text.replace("@", "")
    }
    val linkShareText = remember(kind, text, question, bodyText, url) {
        if (kind == ShareSheetKind.Profile) {
            text
        } else {
            PostShareFormatter.format(
                question = question,
                answer = bodyText ?: text,
                urlLength = url.length,
            )
        }
    }
    val cardData = remember(
        kind,
        displayName,
        resolvedUsername,
        verified,
        avatarImage,
        guestAvatarImage,
        bodyText,
        text,
        question,
        avatarUrl,
        guestAvatarUrl,
    ) {
        ShareCardData(
            kind = if (kind == ShareSheetKind.Profile) ShareCardKind.Profile else ShareCardKind.Post,
            displayName = displayName ?: resolvedUsername,
            username = resolvedUsername,
            verified = verified,
            avatar = avatarImage,
            guestAvatar = guestAvatarImage,
            headline = bodyText ?: if (kind == ShareSheetKind.Post) null else text,
            question = question,
            avatarUrl = avatarUrl,
            guestAvatarUrl = guestAvatarUrl,
        )
    }

    // Only invoke offscreen 1080×1920 rasterization while Card mode is active.
    val renderedCard = if (mode == ShareSheetMode.Card) {
        rememberRenderedShareCard(template = template, data = cardData)
    } else {
        null
    }

    val exportFileName = remember(resolvedUsername, template) {
        "onvo-${resolvedUsername.ifBlank { "card" }}-${template.rawValue}.png"
    }

    fun runGatedCardAction(action: suspend (ByteArray) -> Unit) {
        val png = renderedCard?.pngBytes ?: return
        scope.launch {
            val decision = exportPolicy.authorizeExport(
                templateId = template.rawValue,
                isPremium = template.isPremium,
                clientPlusActive = plusActive,
            )
            when (decision) {
                ShareCardGateResult.RequiresPlus -> onOpenPremium()
                ShareCardGateResult.Allowed -> action(png)
            }
        }
    }

    AdaptiveBottomSheet(
        onDismissRequest = onDismiss,
        adaptiveSheetState = sheetState,
        containerColor = OnvoColor.systemGroupedBackground,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding(),
        ) {
            ShareSheetTopBar(
                title = tr(if (kind == ShareSheetKind.Profile) "share.profileTitle" else "share.title"),
                onDone = onDismiss,
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = OnvoSpacing.lg),
                verticalArrangement = Arrangement.spacedBy(OnvoSpacing.lg),
            ) {
                ShareModeSegmentedPicker(
                    mode = mode,
                    onSelect = { mode = it },
                )

                if (mode == ShareSheetMode.Card) {
                    CardModeSection(
                        template = template,
                        data = cardData,
                        renderedCard = renderedCard,
                        plusActive = plusActive,
                        onSelectTemplate = { template = it },
                        onInstagramStory = {
                            runGatedCardAction { png ->
                                ShareCardDelivery.toInstagramStory(platformShareSheet, png)
                            }
                        },
                        onSnapchat = {
                            runGatedCardAction { png ->
                                ShareCardDelivery.toSnapchat(platformShareSheet, png, exportFileName)
                            }
                        },
                        onX = {
                            runGatedCardAction { png ->
                                ShareCardDelivery.toSystemImageShare(platformShareSheet, png, exportFileName)
                            }
                        },
                        onSaveImage = {
                            runGatedCardAction { png ->
                                ShareCardDelivery.saveToPhotos(gallerySaver, png, exportFileName)
                            }
                        },
                        onMoreApps = {
                            runGatedCardAction { png ->
                                ShareCardDelivery.toSystemImageShare(platformShareSheet, png, exportFileName)
                            }
                        },
                    )
                } else {
                    LinkModeSection(
                        url = url,
                        displayName = displayName ?: resolvedUsername,
                        linkShareText = linkShareText,
                        avatarImage = avatarImage,
                        avatarUrl = avatarUrl,
                        copied = copied,
                        onOpenTarget = { target ->
                            val intentUrl = ShareLinkIntents.buildUrl(target, url, linkShareText)
                            uriHandler.openUri(intentUrl)
                        },
                        onCopyLink = {
                            clipboard.copy(url)
                            copied = true
                        },
                        onSystemShareUrl = {
                            scope.launch {
                                platformShareSheet.shareUrl(url = url)
                            }
                        },
                        onSwitchToCard = { mode = ShareSheetMode.Card },
                    )
                }
            }
        }
    }
}

@Composable
private fun ShareSheetTopBar(
    title: String,
    onDone: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = OnvoSpacing.md, vertical = OnvoSpacing.xs),
    ) {
        Text(
            text = title,
            modifier = Modifier.align(Alignment.Center),
            style = OnvoFont.headline,
            color = OnvoColor.label,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        TextButton(
            onClick = onDone,
            modifier = Modifier.align(Alignment.CenterEnd),
        ) {
            Text(
                text = tr("common.done"),
                style = OnvoFont.headline,
                color = OnvoColor.brand,
            )
        }
    }
}

@Composable
private fun ShareModeSegmentedPicker(
    mode: ShareSheetMode,
    onSelect: (ShareSheetMode) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = OnvoSpacing.lg)
            .clip(RoundedCornerShape(OnvoRadius.md))
            .background(OnvoColor.tertiarySystemFill)
            .padding(2.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        val segments = listOf(
            ShareSheetMode.Card to tr("share.asCard"),
            ShareSheetMode.Link to tr("share.asLink"),
        )
        for ((itemMode, label) in segments) {
            val selected = mode == itemMode
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(32.dp)
                    .then(
                        if (selected) {
                            Modifier
                                .shadow(2.dp, RoundedCornerShape(OnvoRadius.sm))
                                .background(
                                    OnvoColor.secondarySystemGroupedBackground,
                                    RoundedCornerShape(OnvoRadius.sm),
                                )
                        } else {
                            Modifier
                        },
                    )
                    .clip(RoundedCornerShape(OnvoRadius.sm))
                    .clickable { onSelect(itemMode) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    style = OnvoFont.footnote.copy(
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    ),
                    color = OnvoColor.label,
                    maxLines = 1,
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Card mode
// ---------------------------------------------------------------------------

@Composable
private fun CardModeSection(
    template: ShareCardTemplate,
    data: ShareCardData,
    renderedCard: RenderedShareCard?,
    plusActive: Boolean,
    onSelectTemplate: (ShareCardTemplate) -> Unit,
    onInstagramStory: () -> Unit,
    onSnapchat: () -> Unit,
    onX: () -> Unit,
    onSaveImage: () -> Unit,
    onMoreApps: () -> Unit,
) {
    val actionsEnabled = renderedCard != null
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(OnvoSpacing.lg),
    ) {
        CardLivePreview(
            template = template,
            data = data,
            renderedCard = renderedCard,
        )

        TemplatePickerRow(
            selectedTemplate = template,
            data = data,
            plusActive = plusActive,
            onSelect = onSelectTemplate,
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = OnvoSpacing.lg),
            horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
        ) {
            CardActionButton(
                label = tr("share.instagramStory"),
                socialKind = SocialLinkKind.Instagram,
                iconCode = null,
                circleColor = SocialBrand.color(SocialLinkKind.Instagram),
                enabled = actionsEnabled,
                onClick = onInstagramStory,
                modifier = Modifier.weight(1f),
            )
            CardActionButton(
                label = tr("share.snapchat"),
                socialKind = SocialLinkKind.Snapchat,
                iconCode = null,
                circleColor = SocialBrand.color(SocialLinkKind.Snapchat),
                enabled = actionsEnabled,
                onClick = onSnapchat,
                modifier = Modifier.weight(1f),
            )
            CardActionButton(
                label = tr("share.x"),
                socialKind = SocialLinkKind.Twitter,
                iconCode = null,
                circleColor = SocialBrand.color(SocialLinkKind.Twitter),
                enabled = actionsEnabled,
                onClick = onX,
                modifier = Modifier.weight(1f),
            )
            CardActionButton(
                label = tr("share.saveImage"),
                socialKind = null,
                iconCode = CupertinoIcons.arrowDownToLine,
                circleColor = OnvoColor.secondaryLabel,
                enabled = actionsEnabled,
                onClick = onSaveImage,
                modifier = Modifier.weight(1f),
            )
            CardActionButton(
                label = tr("share.shareImage"),
                socialKind = null,
                iconCode = CupertinoIcons.ellipsis,
                circleColor = OnvoColor.secondaryLabel,
                enabled = actionsEnabled,
                onClick = onMoreApps,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun CardLivePreview(
    template: ShareCardTemplate,
    data: ShareCardData,
    renderedCard: RenderedShareCard?,
) {
    val previewShape = RoundedCornerShape(26.dp)
    val previewWidth = ShareCardCanvasSize.width * PREVIEW_SCALE
    val previewHeight = ShareCardCanvasSize.height * PREVIEW_SCALE

    Box(
        modifier = Modifier
            .size(width = previewWidth, height = previewHeight)
            .shadow(
                elevation = 18.dp,
                shape = previewShape,
                ambientColor = Color.Black.copy(alpha = 0.22f),
                spotColor = Color.Black.copy(alpha = 0.22f),
            )
            .clip(previewShape)
            .border(1.dp, Color.Black.copy(alpha = 0.06f), previewShape),
        contentAlignment = Alignment.Center,
    ) {
        Crossfade(
            targetState = template,
            animationSpec = tween(durationMillis = 200),
            label = "share_card_preview",
        ) { currentTemplate ->
            val cachedBitmap = if (currentTemplate == template) renderedCard?.bitmap else null
            if (cachedBitmap != null) {
                Image(
                    bitmap = cachedBitmap,
                    contentDescription = tr(currentTemplate.titleKey),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Box(
                    modifier = Modifier.graphicsLayer {
                        scaleX = PREVIEW_SCALE
                        scaleY = PREVIEW_SCALE
                    },
                    contentAlignment = Alignment.Center,
                ) {
                    ShareCardView(template = currentTemplate, data = data)
                }
            }
        }
    }
}

@Composable
private fun TemplatePickerRow(
    selectedTemplate: ShareCardTemplate,
    data: ShareCardData,
    plusActive: Boolean,
    onSelect: (ShareCardTemplate) -> Unit,
) {
    val templates = remember { ShareCardTemplate.entries }
    LazyRow(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = OnvoSpacing.lg),
        horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
    ) {
        items(items = templates, key = { it.rawValue }) { item ->
            TemplateThumbItem(
                template = item,
                data = data,
                selected = item == selectedTemplate,
                locked = item.isPremium && !plusActive,
                onClick = { onSelect(item) },
            )
        }
    }
}

@Composable
private fun TemplateThumbItem(
    template: ShareCardTemplate,
    data: ShareCardData,
    selected: Boolean,
    locked: Boolean,
    onClick: () -> Unit,
) {
    val thumbWidth = 58.dp
    val thumbScale = thumbWidth.value / ShareCardCanvasSize.width.value
    val thumbHeight = ShareCardCanvasSize.height * thumbScale
    val thumbShape = RoundedCornerShape(11.dp)
    val interactionSource = remember { MutableInteractionSource() }

    Column(
        modifier = Modifier
            .pressScale(interactionSource)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .size(width = thumbWidth, height = thumbHeight)
                .border(
                    width = 2.5.dp,
                    color = if (selected) OnvoColor.brand else Color.Transparent,
                    shape = thumbShape,
                )
                .clip(thumbShape),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier.graphicsLayer {
                    scaleX = thumbScale
                    scaleY = thumbScale
                },
                contentAlignment = Alignment.Center,
            ) {
                ShareCardView(template = template, data = data)
            }
            if (locked) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(4.dp)
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(OnvoColor.brand)
                        .border(1.5.dp, OnvoColor.systemBackground, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    CupertinoIcon(
                        iconCode = CupertinoIcons.lockFill,
                        size = 8.dp,
                        tint = Color.White,
                    )
                }
            }
        }
        Text(
            text = tr(template.titleKey),
            style = OnvoFont.caption2.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            ),
            color = if (selected) OnvoColor.brand else OnvoColor.secondaryLabel,
            maxLines = 1,
        )
    }
}

@Composable
private fun CardActionButton(
    label: String,
    socialKind: SocialLinkKind?,
    iconCode: Int?,
    circleColor: Color,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    Column(
        modifier = modifier
            .alpha(if (enabled) 1f else 0.5f)
            .pressScale(interactionSource)
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Box(
            modifier = Modifier
                .size(50.dp)
                .clip(CircleShape)
                .background(circleColor),
            contentAlignment = Alignment.Center,
        ) {
            if (socialKind != null) {
                Icon(
                    painter = SocialBrand.painter(socialKind),
                    contentDescription = label,
                    tint = Color.White,
                    modifier = Modifier.size(22.dp),
                )
            } else if (iconCode != null) {
                CupertinoIcon(
                    iconCode = iconCode,
                    size = 19.dp,
                    tint = Color.White,
                    contentDescription = label,
                )
            }
        }
        Text(
            text = label,
            style = OnvoFont.caption2,
            color = OnvoColor.secondaryLabel,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

// ---------------------------------------------------------------------------
// Link mode
// ---------------------------------------------------------------------------

@Composable
private fun LinkModeSection(
    url: String,
    displayName: String,
    linkShareText: String,
    avatarImage: ImageBitmap?,
    avatarUrl: String?,
    copied: Boolean,
    onOpenTarget: (ShareSocialTarget) -> Unit,
    onCopyLink: () -> Unit,
    onSystemShareUrl: () -> Unit,
    onSwitchToCard: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(OnvoSpacing.lg),
    ) {
        LinkPreviewCard(
            displayName = displayName,
            previewText = linkShareText.ifEmpty { url },
            avatarImage = avatarImage,
            avatarUrl = avatarUrl,
        )

        val targets = remember { ShareSocialTarget.entries }
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = OnvoSpacing.lg),
            horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.lg),
        ) {
            items(items = targets, key = { it.name }) { target ->
                val kind = target.toSocialLinkKind()
                LinkCircleButton(
                    label = target.displayName,
                    socialKind = kind,
                    iconCode = null,
                    circleColor = SocialBrand.color(kind),
                    onClick = { onOpenTarget(target) },
                )
            }
            item(key = "copy_link") {
                LinkCircleButton(
                    label = tr(if (copied) "share.copied" else "share.copyLink"),
                    socialKind = null,
                    iconCode = if (copied) CupertinoIcons.checkmark else CupertinoIcons.link,
                    circleColor = OnvoColor.systemGray,
                    onClick = onCopyLink,
                )
            }
            item(key = "more_link") {
                LinkCircleButton(
                    label = tr("share.more"),
                    socialKind = null,
                    iconCode = CupertinoIcons.ellipsis,
                    circleColor = OnvoColor.systemGray,
                    onClick = onSystemShareUrl,
                )
            }
        }

        HorizontalDivider(
            modifier = Modifier.padding(horizontal = OnvoSpacing.lg),
            color = OnvoColor.separator,
        )

        CardPromoRow(onClick = onSwitchToCard)
    }
}

@Composable
private fun LinkPreviewCard(
    displayName: String,
    previewText: String,
    avatarImage: ImageBitmap?,
    avatarUrl: String?,
) {
    val thumbShape = RoundedCornerShape(10.dp)
    val resolvedAvatarUrl = remember(avatarUrl) { resolveShareAssetUrl(avatarUrl) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = OnvoSpacing.lg)
            .clip(RoundedCornerShape(OnvoRadius.lg))
            .background(OnvoColor.secondarySystemGroupedBackground)
            .padding(OnvoSpacing.md),
        horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier = Modifier
                .size(46.dp)
                .clip(thumbShape)
                .border(1.dp, OnvoColor.primary.copy(alpha = 0.06f), thumbShape)
                .background(OnvoColor.tertiarySystemFill),
            contentAlignment = Alignment.Center,
        ) {
            if (avatarImage != null) {
                Image(
                    bitmap = avatarImage,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else if (resolvedAvatarUrl != null) {
                OnvoAsyncImage(
                    url = resolvedAvatarUrl,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                    placeholder = OnvoColor.tertiarySystemFill,
                )
            } else {
                CupertinoIcon(
                    iconCode = CupertinoIcons.personFill,
                    size = 20.dp,
                    tint = OnvoColor.secondaryLabel,
                )
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                text = displayName,
                style = OnvoFont.subheadline.copy(fontWeight = FontWeight.SemiBold).autoDirection(),
                color = OnvoColor.label,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = previewText,
                style = OnvoFont.caption1.autoDirection(),
                color = OnvoColor.secondaryLabel,
                maxLines = 5,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun LinkCircleButton(
    label: String,
    socialKind: SocialLinkKind?,
    iconCode: Int?,
    circleColor: Color,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    Column(
        modifier = Modifier
            .pressScale(interactionSource)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Box(
            modifier = Modifier
                .size(54.dp)
                .clip(CircleShape)
                .background(circleColor),
            contentAlignment = Alignment.Center,
        ) {
            if (socialKind != null) {
                Icon(
                    painter = SocialBrand.painter(socialKind),
                    contentDescription = label,
                    tint = Color.White,
                    modifier = Modifier.size(24.dp),
                )
            } else if (iconCode != null) {
                CupertinoIcon(
                    iconCode = iconCode,
                    size = 20.dp,
                    tint = Color.White,
                    contentDescription = label,
                )
            }
        }
        Text(
            text = label,
            style = OnvoFont.caption2,
            color = OnvoColor.secondaryLabel,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun CardPromoRow(
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = OnvoSpacing.lg)
            .pressScale(interactionSource)
            .clip(RoundedCornerShape(OnvoRadius.lg))
            .background(OnvoColor.brand.copy(alpha = 0.07f))
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            )
            .padding(vertical = OnvoSpacing.sm, horizontal = OnvoSpacing.md),
        horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(OnvoColor.brand.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center,
        ) {
            CupertinoIcon(
                iconCode = CupertinoIcons.sparkles,
                size = 19.dp,
                tint = OnvoColor.brand,
            )
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = tr("share.tryCardTitle"),
                style = OnvoFont.subheadline.copy(fontWeight = FontWeight.SemiBold),
                color = OnvoColor.label,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = tr("share.tryCardSub"),
                style = OnvoFont.caption1,
                color = OnvoColor.secondaryLabel,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy((-8).dp)) {
            PromoBrandDot(SocialLinkKind.Instagram)
            PromoBrandDot(SocialLinkKind.Snapchat)
        }

        // Mirrors cleanly in RTL (fixes iOS hardcoded chevron.right).
        CupertinoIcon(
            iconCode = if (isRtl) CupertinoIcons.chevronLeft else CupertinoIcons.chevronRight,
            size = 13.dp,
            tint = OnvoColor.tertiaryLabel,
        )
    }
}

@Composable
private fun PromoBrandDot(kind: SocialLinkKind) {
    Box(
        modifier = Modifier
            .size(26.dp)
            .clip(CircleShape)
            .background(SocialBrand.color(kind))
            .border(1.5.dp, OnvoColor.systemGroupedBackground, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = SocialBrand.painter(kind),
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(14.dp),
        )
    }
}

private fun ShareSocialTarget.toSocialLinkKind(): SocialLinkKind =
    when (this) {
        ShareSocialTarget.X -> SocialLinkKind.Twitter
        ShareSocialTarget.WhatsApp -> SocialLinkKind.WhatsApp
        ShareSocialTarget.Facebook -> SocialLinkKind.Facebook
        ShareSocialTarget.Reddit -> SocialLinkKind.Reddit
        ShareSocialTarget.LinkedIn -> SocialLinkKind.LinkedIn
    }

private const val PREVIEW_SCALE: Float = 0.5f
