package me.onvo.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import me.onvo.ui.theme.GlassVariant
import me.onvo.ui.theme.OnvoColor
import me.onvo.ui.theme.OnvoFont
import me.onvo.ui.theme.OnvoGlassButton
import me.onvo.ui.theme.OnvoSpacing

/**
 * Centered empty state with an on-brand [EmptyArtView], headline, optional body, and optional CTA.
 * Mirrors iOS `EmptyStateView.swift`.
 */
@Composable
fun EmptyStateView(
    art: EmptyArt,
    title: String,
    message: String? = null,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null,
) {
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(horizontal = OnvoSpacing.xl, vertical = OnvoSpacing.xxl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(OnvoSpacing.lg),
    ) {
        EmptyArtView(art = art)
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(OnvoSpacing.xs),
        ) {
            Text(
                text = title,
                style = OnvoFont.headline,
                color = OnvoColor.label,
                textAlign = TextAlign.Center,
            )
            if (!message.isNullOrBlank()) {
                Text(
                    text = message,
                    style = OnvoFont.subheadline,
                    color = OnvoColor.secondaryLabel,
                    textAlign = TextAlign.Center,
                )
            }
        }
        action?.invoke()
    }
}

/**
 * Offline / failed-to-load state with distinct offline art and a Liquid Glass retry CTA.
 * Mirrors iOS `ErrorStateView`.
 */
@Composable
fun ErrorStateView(
    retry: () -> Unit,
    message: String? = null,
    modifier: Modifier = Modifier,
) {
    EmptyStateView(
        art = EmptyArt.Offline,
        title = tr("error.title"),
        message = message ?: tr("error.hint"),
        modifier = modifier,
        action = {
            OnvoGlassButton(
                onClick = retry,
                variant = GlassVariant.Regular,
            ) {
                Text(tr("common.retry"))
            }
        },
    )
}
