package me.onvo.ui.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import io.github.nativra.cupertino.icons.CupertinoIcon
import io.github.nativra.cupertino.icons.CupertinoIcons
import io.github.nativra.ui.ExperimentalNativraUiApi
import io.github.nativra.ui.navigation.AdaptiveTopBar
import io.github.nativra.ui.navigation.UIKitUIBarButtonItem
import io.github.nativra.ui.toggle.AdaptiveSwitch
import io.github.nativra.ui.uikit.UIKitImage
import me.onvo.core.error.AppError
import me.onvo.ui.common.tr
import me.onvo.ui.common.trNow
import me.onvo.ui.theme.OnvoColor
import me.onvo.ui.theme.OnvoFont
import me.onvo.ui.theme.OnvoRadius
import me.onvo.ui.theme.OnvoSpacing
import org.koin.compose.getKoin

/** Resolves a Koin binding when registered, returning `null` in minimal test harnesses. */
@Composable
internal inline fun <reified T : Any> koinOrNull(): T? {
    val koin = getKoin()
    return remember(koin) { koin.getOrNull<T>() }
}

/**
 * Shared iOS-grouped Settings scaffold backed by Nativra `AdaptiveTopBar`.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalNativraUiApi::class)
@Composable
internal fun SettingsScaffold(
    title: String,
    onBack: (() -> Unit)? = null,
    useDoneAction: Boolean = false,
    iosTrailingItems: List<UIKitUIBarButtonItem> = emptyList(),
    materialActions: @Composable RowScope.() -> Unit = {},
    content: @Composable (Modifier) -> Unit,
) {
    val doneLabel = tr("common.done")
    val backLabel = tr("common.back")

    val leadingIos =
        if (onBack != null && !useDoneAction) {
            listOf(
                UIKitUIBarButtonItem.image(
                    image = UIKitImage.SystemName("chevron.backward"),
                    onClick = onBack,
                ).copy(accessibilityLabel = backLabel),
            )
        } else {
            emptyList()
        }

    val trailingIos =
        if (onBack != null && useDoneAction) {
            iosTrailingItems + UIKitUIBarButtonItem.title(title = doneLabel, onClick = onBack)
        } else {
            iosTrailingItems
        }

    Scaffold(
        containerColor = OnvoColor.systemGroupedBackground,
        topBar = {
            AdaptiveTopBar(
                title = {
                    Text(
                        text = title,
                        style = OnvoFont.headline,
                        color = OnvoColor.label,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    if (onBack != null && !useDoneAction) {
                        IconButton(onClick = onBack) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = backLabel,
                                tint = OnvoColor.label,
                            )
                        }
                    }
                },
                actions = {
                    materialActions()
                    if (onBack != null && useDoneAction) {
                        TextButton(onClick = onBack) {
                            Text(
                                text = doneLabel,
                                style = OnvoFont.body,
                                color = OnvoColor.brand,
                            )
                        }
                    }
                },
                colors =
                    TopAppBarDefaults.topAppBarColors(
                        containerColor = OnvoColor.systemGroupedBackground,
                        titleContentColor = OnvoColor.label,
                        navigationIconContentColor = OnvoColor.label,
                        actionIconContentColor = OnvoColor.brand,
                    ),
                iosTitle = title,
                iosLeadingItems = leadingIos,
                iosTrailingItems = trailingIos,
            )
        },
    ) { innerPadding ->
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .background(OnvoColor.systemGroupedBackground)
                    .padding(innerPadding),
        ) {
            content(Modifier.fillMaxSize())
        }
    }
}

/** Native iOS inset-grouped `List`/`Form` section container. */
@Composable
internal fun SettingsGroupCard(
    modifier: Modifier = Modifier,
    header: String? = null,
    footer: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        if (!header.isNullOrBlank()) {
            Text(
                text = header.uppercase(),
                style = OnvoFont.footnote,
                color = OnvoColor.secondaryLabel,
                modifier = Modifier.padding(start = OnvoSpacing.lg, end = OnvoSpacing.lg, bottom = 6.dp),
            )
        }
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(OnvoRadius.lg))
                    .background(OnvoColor.secondarySystemGroupedBackground),
            content = content,
        )
        if (!footer.isNullOrBlank()) {
            Text(
                text = footer,
                style = OnvoFont.footnote,
                color = OnvoColor.secondaryLabel,
                modifier = Modifier.padding(start = OnvoSpacing.lg, end = OnvoSpacing.lg, top = 6.dp),
            )
        }
    }
}

@Composable
internal fun SettingsRowDivider(startInset: Dp = OnvoSpacing.lg) {
    HorizontalDivider(
        modifier = Modifier.padding(start = startInset),
        thickness = 0.5.dp,
        color = OnvoColor.separator,
    )
}

@Composable
internal fun SettingsNavRow(
    title: String,
    subtitle: String? = null,
    trailingValue: String? = null,
    cupertinoIcon: Int? = null,
    vectorIcon: ImageVector? = null,
    iconTint: Color = OnvoColor.primary,
    onClick: () -> Unit,
) {
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = OnvoSpacing.lg, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (cupertinoIcon != null) {
            CupertinoIcon(
                iconCode = cupertinoIcon,
                size = 22.dp,
                tint = iconTint,
            )
            Spacer(Modifier.width(OnvoSpacing.md))
        } else if (vectorIcon != null) {
            Icon(
                imageVector = vectorIcon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(22.dp),
            )
            Spacer(Modifier.width(OnvoSpacing.md))
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            Text(
                text = title,
                style = OnvoFont.body,
                color = OnvoColor.label,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = OnvoFont.caption1,
                    color = OnvoColor.secondaryLabel,
                )
            }
        }
        if (!trailingValue.isNullOrBlank()) {
            Spacer(Modifier.width(OnvoSpacing.sm))
            Text(
                text = trailingValue,
                style = OnvoFont.body,
                color = OnvoColor.secondaryLabel,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(OnvoSpacing.sm))
        CupertinoIcon(
            iconCode = CupertinoIcons.chevronRight,
            size = 14.dp,
            tint = OnvoColor.tertiaryLabel,
            modifier = Modifier.graphicsLayer { scaleX = if (isRtl) -1f else 1f },
        )
    }
}

@Composable
internal fun SettingsToggleRow(
    title: String,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .alpha(if (enabled) 1f else 0.5f)
                .padding(horizontal = OnvoSpacing.lg, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = OnvoFont.body,
            color = OnvoColor.label,
            modifier = Modifier.weight(1f).padding(end = OnvoSpacing.md),
        )
        AdaptiveSwitch(
            checked = checked,
            onCheckedChange = if (enabled) onCheckedChange else null,
            enabled = enabled,
            colors =
                SwitchDefaults.colors(
                    checkedThumbColor = Color.White,
                    checkedTrackColor = OnvoColor.brand,
                    uncheckedThumbColor = Color.White,
                    uncheckedTrackColor = OnvoColor.systemFill,
                    uncheckedBorderColor = Color.Transparent,
                ),
        )
    }
}

internal fun AppError.toSettingsToastMessage(): String =
    when (this) {
        is AppError.Network.Conflict -> message?.takeIf { it.isNotBlank() } ?: trNow("toast.networkError")
        is AppError.Network.ClientError -> body?.takeIf { it.isNotBlank() && it.length < 180 } ?: trNow("toast.networkError")
        is AppError.Auth.InvalidCredentials -> message?.takeIf { it.isNotBlank() } ?: trNow("toast.networkError")
        is AppError.Auth.UsernameAlreadyTaken -> trNow("settings.account.usernameTaken")
        else -> trNow("toast.networkError")
    }
