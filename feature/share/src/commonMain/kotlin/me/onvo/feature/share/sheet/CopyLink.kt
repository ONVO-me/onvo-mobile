package me.onvo.feature.share.sheet

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay
import me.onvo.core.format.OnvoFormat
import me.onvo.design.components.isLargeText
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.OnvoButton
import me.onvo.design.haptics.rememberHaptics
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.feature.share.item.plainAddress

/** Copies an address and says so on the button for a moment. */
@Composable
internal fun CopyLinkButton(
    onCopy: () -> Unit,
    modifier: Modifier = Modifier,
    title: String = tr("share.copyLink"),
    done: String = tr("share.copied"),
    kind: ButtonKind = ButtonKind.Primary,
    size: ButtonSize = ButtonSize.Regular,
    fullWidth: Boolean = false,
) {
    val haptics = rememberHaptics()
    val copied = rememberCopied()
    OnvoButton(
        if (copied.isOn) done else title,
        {
            onCopy()
            haptics.success()
            copied.start()
        },
        modifier.semantics { if (copied.isOn) liveRegion = LiveRegionMode.Polite },
        icon = if (copied.isOn) OnvoIcon.Check else OnvoIcon.Copy,
        kind = kind,
        size = size,
        fullWidth = fullWidth,
    )
}

/** True for two seconds after something was copied. */
internal class Copied {
    var isOn by mutableStateOf(false)
        internal set
    internal var count by mutableIntStateOf(0)

    fun start() {
        count++
        isOn = true
    }
}

@Composable
internal fun rememberCopied(): Copied {
    val copied = remember { Copied() }
    LaunchedEffect(copied.count) {
        delay(2.seconds)
        copied.isOn = false
    }
    return copied
}

/** The address itself, with the button that copies it. */
@Composable
internal fun AddressField(
    url: String,
    onCopy: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isLarge = isLargeText()
    val shape = modifier.fillMaxWidth().background(OnvoTheme.colors.fill, OnvoShape.xl)
    val address = @Composable { place: Modifier ->
        Text(
            OnvoFormat.leftToRight(plainAddress(url)),
            place,
            style = OnvoTheme.type.callout,
            maxLines = if (isLarge) 3 else 1,
            overflow = TextOverflow.MiddleEllipsis,
        )
    }
    if (isLarge) {
        Column(shape.padding(OnvoSpacing.lg), Arrangement.spacedBy(OnvoSpacing.md)) {
            address(Modifier.fillMaxWidth())
            CopyLinkButton(onCopy, size = ButtonSize.Small, fullWidth = true)
        }
    } else {
        Row(
            shape.padding(start = OnvoSpacing.lg, end = OnvoSpacing.sm, top = OnvoSpacing.sm, bottom = OnvoSpacing.sm),
            Arrangement.spacedBy(OnvoSpacing.md),
            Alignment.CenterVertically,
        ) {
            address(Modifier.weight(1f))
            CopyLinkButton(onCopy, size = ButtonSize.Small)
        }
    }
}
