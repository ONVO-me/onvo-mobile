package me.onvo.design.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import me.onvo.core.error.AppError
import me.onvo.core.error.FailureKind
import me.onvo.core.error.kind
import me.onvo.core.error.textKey
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.OnvoButton
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme

/** What went wrong for a reader, with the connection of the phone taken into account. */
@Composable
@ReadOnlyComposable
fun failureOf(error: AppError?): FailureKind {
    val isOnline = LocalIsOnline.current
    return when (val kind = error?.kind ?: FailureKind.Unreachable) {
        // A phone without a connection and a server that does not answer look the same to a request.
        FailureKind.Offline, FailureKind.Unreachable -> if (isOnline) FailureKind.Unreachable else FailureKind.Offline
        FailureKind.Other -> if (isOnline) kind else FailureKind.Offline
        else -> kind
    }
}

/** Trying again cannot bring back a page that is gone or closed to this person. */
val FailureKind.canRetry: Boolean
    get() =
        when (this) {
            FailureKind.NotFound, FailureKind.Forbidden, FailureKind.RegionBlocked,
            FailureKind.SignedOut, FailureKind.Suspended, FailureKind.PlanRequired,
            -> false
            else -> true
        }

val FailureKind.art: EmptyArt
    get() =
        when (this) {
            FailureKind.Offline, FailureKind.Unreachable -> EmptyArt.Offline
            FailureKind.NotFound -> EmptyArt.Search
            FailureKind.Forbidden, FailureKind.RegionBlocked, FailureKind.SignedOut, FailureKind.Suspended, FailureKind.PlanRequired,
            -> EmptyArt.Locked
            FailureKind.RateLimited -> EmptyArt.Wait
            FailureKind.Server, FailureKind.Other -> EmptyArt.Broken
        }

/**
 * Shown when a page could not load and there is nothing older to show instead.
 *
 * Without [onRetry], or when trying again cannot help, there is no button. [message] replaces the
 * sentence with words of the screen itself, and [action] the button, for example to see the plans.
 */
@Composable
fun ErrorState(
    error: AppError?,
    modifier: Modifier = Modifier,
    onRetry: (() -> Unit)? = null,
    message: String? = null,
    isRetrying: Boolean = false,
    action: (@Composable () -> Unit)? = null,
) {
    val failure = failureOf(error)
    val retry: (@Composable () -> Unit)? =
        if (onRetry == null || !failure.canRetry) {
            null
        } else {
            { OnvoButton(tr("common.retry"), onRetry, icon = OnvoIcon.Refresh, kind = ButtonKind.Secondary, isLoading = isRetrying) }
        }
    EmptyState(
        tr(failure.titleKey),
        modifier.semantics { liveRegion = LiveRegionMode.Polite },
        art = failure.art,
        message = message?.ifEmpty { null } ?: tr(failure.messageKey),
        action = action ?: retry,
    )
}

/** The small form for the end of a list, or for a section, when the rest of the page is there. */
@Composable
fun InlineErrorState(
    error: AppError?,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    message: String? = null,
) {
    val failure = failureOf(error)
    val isConnection = failure == FailureKind.Offline || failure == FailureKind.Unreachable
    val words = message ?: tr(if (error == null || isConnection) failure.shortKey else error.textKey)
    Row(
        modifier.fillMaxWidth().padding(horizontal = OnvoSpacing.page, vertical = OnvoSpacing.md),
        Arrangement.spacedBy(OnvoSpacing.md),
        Alignment.CenterVertically,
    ) {
        Text(
            words,
            Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
            style = OnvoTheme.type.meta,
            color = OnvoTheme.colors.textSecondary,
        )
        if (failure.canRetry) OnvoButton(tr("common.retry"), onRetry, kind = ButtonKind.Secondary, size = ButtonSize.Small)
    }
}
