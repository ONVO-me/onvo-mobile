package me.onvo.ui.navigation

import androidx.compose.runtime.staticCompositionLocalOf
import org.jetbrains.compose.resources.DrawableResource

/**
 * Drawable handles for the [SignedInShell] left drawer ([LeftMenu]).
 *
 * Same pattern as [me.onvo.ui.feature.home.PostFooterIcons]: the resources
 * live in `:composeApp/composeResources` (`Res.drawable.menu_*`) and `:ui`
 * MUST NOT import `Res` directly (would invert the module graph). `:composeApp`
 * constructs one [DrawerIcons] and publishes it via [LocalDrawerIcons]; the
 * drawer reads it back at render time. When the local is `null` (default),
 * the drawer falls back to text glyphs so previews keep working.
 */
data class DrawerIcons(
    val profile: DrawableResource,
    val premium: DrawableResource,
    val bookmarks: DrawableResource,
    val settings: DrawableResource,
    val policy: DrawableResource,
    val support: DrawableResource,
    /**
     * RN parity (`components/home/leftMenu.jsx:151-154`): drawer header renders
     * a `Logo` mark + `LogoWord` wordmark side-by-side. The `logo` PNG is also
     * available via [LocalAppLogo] but bundling it here keeps the drawer's
     * resource binding self-contained.
     */
    val logo: DrawableResource,
    val logoWord: DrawableResource,
)

/**
 * Composition-scoped pointer to the migrated drawer PNGs. `null` means the
 * tree has not been wrapped in a `CompositionLocalProvider` for icons.
 */
val LocalDrawerIcons = staticCompositionLocalOf<DrawerIcons?> { null }
