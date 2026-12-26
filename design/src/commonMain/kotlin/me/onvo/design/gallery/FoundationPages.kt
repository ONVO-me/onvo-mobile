package me.onvo.design.gallery

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import me.onvo.design.brand.OnvoMark
import me.onvo.design.brand.OnvoWordmark
import me.onvo.design.brand.ProviderBrand
import me.onvo.design.brand.ProviderMark
import me.onvo.design.brand.SocialBrand
import me.onvo.design.brand.SocialMark
import me.onvo.design.controls.pressable
import me.onvo.design.haptics.Haptic
import me.onvo.design.haptics.rememberHaptics
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.icons.hasSolid
import me.onvo.design.motion.AnimatedCount
import me.onvo.design.motion.pop
import me.onvo.design.text.Label
import me.onvo.design.theme.OnvoColors
import me.onvo.design.theme.OnvoMotionScheme
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoTheme

internal val fadeSwap: ContentTransform = OnvoMotionScheme(isReduced = true).swap()

@Composable
internal fun ColorsPage() {
    val c = OnvoTheme.colors
    GallerySection("Surfaces") {
        Swatches(
            "canvas" to c.canvas,
            "card" to c.card,
            "cardRaised" to c.cardRaised,
            "sheet" to c.sheet,
            "fill" to c.fill,
            "fillPressed" to c.fillPressed,
            "bubble" to c.bubble,
            "hairline" to c.hairline,
        )
    }
    GallerySection("Actions") {
        Swatches(
            "action" to c.action,
            "actionPressed" to c.actionPressed,
            "onAction" to c.onAction,
            "accent" to c.accent,
            "onAccent" to c.onAccent,
            "accentSoft" to c.accentSoft,
            "ring" to c.ring,
        )
    }
    GallerySection("Text") { Swatches("text" to c.text, "textSecondary" to c.textSecondary, "textTertiary" to c.textTertiary) }
    GallerySection("Meaning") {
        Swatches(
            "danger" to c.danger,
            "dangerSoft" to c.dangerSoft,
            "warning" to c.warning,
            "star" to c.star,
            "heart" to c.heart,
            "repost" to c.repost,
            "verified" to c.verified,
        )
    }
}

@Composable
private fun Swatches(vararg colors: Pair<String, Color>) = Wrap {
    for ((name, color) in colors) {
        Column(Modifier.width(84.dp), Arrangement.spacedBy(6.dp)) {
            Box(
                Modifier.size(84.dp, 56.dp).background(color, OnvoShape.md).border(1.dp, OnvoTheme.colors.hairline, OnvoShape.md),
            )
            Text(name, style = OnvoTheme.type.caption, color = OnvoTheme.colors.textSecondary, maxLines = 1)
        }
    }
}

@Composable
internal fun TypePage() {
    val type = OnvoTheme.type
    val styles =
        listOf(
            "display" to type.display,
            "largeTitle" to type.largeTitle,
            "title" to type.title,
            "title2" to type.title2,
            "headline" to type.headline,
            "body" to type.body,
            "callout" to type.callout,
            "label" to type.label,
            "meta" to type.meta,
            "caption" to type.caption,
            "number" to type.number,
        )
    GallerySection("Scale") {
        for ((name, style) in styles) {
            Column {
                Text(name, style = type.caption, color = OnvoTheme.colors.textTertiary)
                Text("Play together العب معنا 2048", style = style)
            }
        }
    }
    GallerySection("Label") {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (text in listOf("PLAY", "Follow", "العب", "99+")) {
                Box(Modifier.background(OnvoTheme.colors.action, OnvoShape.pill).padding(20.dp, 12.dp)) {
                    Label(text, color = OnvoTheme.colors.onAction)
                }
            }
        }
    }
}

@Composable
internal fun IconsPage() = GallerySection("${OnvoIcon.entries.size} icons") {
    Wrap {
        for (icon in OnvoIcon.entries) {
            Column(Modifier.width(76.dp), Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(icon, null)
                    if (icon.hasSolid) Icon(icon, null, isSolid = true)
                }
                Text(
                    icon.name,
                    style = OnvoTheme.type.caption,
                    color = OnvoTheme.colors.textSecondary,
                    maxLines = 1,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
internal fun BrandPage() {
    GallerySection("ONVO") {
        Row(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically) {
            OnvoWordmark(height = 28.dp)
            OnvoMark(height = 28.dp)
            Box(Modifier.size(72.dp).clip(OnvoShape.xl).background(OnvoColors.Lemon), Alignment.Center) {
                OnvoMark(height = 29.dp, tint = OnvoColors.Ink)
            }
        }
    }
    GallerySection("Platforms") {
        Wrap { for (brand in SocialBrand.entries) SocialMark(brand, size = 44.dp, onDisc = true) }
        Wrap { for (brand in SocialBrand.entries) SocialMark(brand, size = 24.dp, tint = brand.glyphColor) }
    }
    GallerySection("Sign in") { Wrap { for (provider in ProviderBrand.entries) ProviderMark(provider, size = 28.dp) } }
}

@Composable
internal fun MotionPage() {
    var isLiked by remember { mutableStateOf(false) }
    var count by remember { mutableIntStateOf(1_298) }
    var isOpen by remember { mutableStateOf(true) }
    val haptics = rememberHaptics()
    val colors = OnvoTheme.colors
    GallerySection("Press, pop and count") {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .pressable(
                        onClick = {
                            isLiked = !isLiked
                            count += if (isLiked) 1 else -1
                        },
                        label = "Like",
                        haptic = Haptic.Tap,
                    ).size(48.dp),
                Alignment.Center,
            ) { Icon(OnvoIcon.Heart, null, Modifier.pop(isLiked), isLiked, tint = if (isLiked) colors.heart else colors.text) }
            AnimatedCount(count, style = OnvoTheme.type.title)
            AnimatedCount(count, style = OnvoTheme.type.title) { "$it لعبة" }
        }
    }
    GallerySection("Appear") {
        Box(
            Modifier.pressable({ isOpen = !isOpen }, shape = OnvoShape.pill).background(colors.fill, OnvoShape.pill).padding(16.dp, 12.dp),
        ) {
            Label(if (isOpen) "Hide" else "Show")
        }
        AnimatedVisibility(isOpen, enter = OnvoTheme.motion.unfold, exit = OnvoTheme.motion.fold) {
            Box(Modifier.fillMaxWidth().background(colors.card, OnvoShape.card).padding(24.dp)) { Text("Unfolds and folds") }
        }
    }
    GallerySection("Haptics") {
        Wrap {
            for (haptic in Haptic.entries) {
                Box(
                    Modifier
                        .pressable(
                            { haptics.play(haptic) },
                            shape = OnvoShape.pill,
                        ).background(colors.fill, OnvoShape.pill)
                        .padding(16.dp, 12.dp),
                ) {
                    Label(haptic.name)
                }
            }
        }
    }
}

@Composable
private fun Wrap(content: @Composable () -> Unit) =
    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) { content() }
