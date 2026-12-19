package me.onvo.ui.feature.misc

import androidx.compose.runtime.staticCompositionLocalOf
import org.jetbrains.compose.resources.DrawableResource

/**
 * Drawable handles shared between `:composeApp` resources and legacy `PremiumRoot` in `:ui`.
 * Kept until `feature-settings` replaces `PremiumRoot`.
 *
 * RN reference: `screens/ID/Main.jsx` ships section icons + a king crown
 * leading icon on the "Notify me when ready" CTA. Their PNGs are migrated to
 * `composeApp/src/commonMain/composeResources/drawable/`.
 *
 * Why this lives in `:ui` but the resources live in `:composeApp`: the module
 * dependency direction in CLAUDE.md forbids `:ui` from importing
 * `:composeApp`'s generated `Res` class. Instead, `:composeApp/App.kt`
 * constructs a [QrHubIcons] and publishes it through [LocalQrHubIcons]; the
 * hub reads it back at render time. When the local is `null` (default), the
 * hub falls back to text emoji glyphs (same pattern as
 * [me.onvo.ui.feature.home.PostFooterIcons]) so previews and tests render
 * without DI wiring.
 */
data class QrHubIcons(
    val getVerified: DrawableResource,
    val premiumKing: DrawableResource,
    val chevronRight: DrawableResource,
    /**
     * RN `screens/ID/Main.jsx:83` photographic backdrop (`assets/images/alo.jpg`)
     * rendered full-screen behind a 60% black overlay, matching the LoginRoot
     * `backdrop` pattern. Migrated to `qr_cover_backdrop.jpg` in `:composeApp`.
     */
    val coverBackdrop: DrawableResource,
)

/**
 * Composition-scoped pointer to the migrated Account Control PNGs. `null`
 * means the tree has not been wrapped in a `CompositionLocalProvider` for
 * these icons — in that case callers degrade to fallback glyphs.
 */
val LocalQrHubIcons = staticCompositionLocalOf<QrHubIcons?> { null }
