package me.onvo.ui.feature.auth

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Crisp monochrome Apple glyph for Sign in with Apple controls.
 * Bundled here because the MIT-licensed `CupertinoIcons` font omits `apple.logo`.
 */
internal val AppleLogoVector: ImageVector by lazy {
    ImageVector
        .Builder(
            name = "AppleLogo",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(fill = SolidColor(Color.Black)) {
                moveTo(16.365f, 1.43f)
                curveTo(16.475f, 2.57f, 16.03f, 3.71f, 15.355f, 4.53f)
                curveTo(14.68f, 5.34f, 13.575f, 5.97f, 12.49f, 5.885f)
                curveTo(12.36f, 4.775f, 12.885f, 3.605f, 13.525f, 2.86f)
                curveTo(14.22f, 2.045f, 15.405f, 1.47f, 16.365f, 1.43f)
                close()
                moveTo(20.525f, 17.07f)
                curveTo(20.065f, 18.14f, 19.84f, 18.615f, 19.245f, 19.555f)
                curveTo(18.415f, 20.855f, 17.245f, 22.475f, 15.795f, 22.49f)
                curveTo(14.51f, 22.505f, 14.175f, 21.65f, 12.43f, 21.66f)
                curveTo(10.685f, 21.67f, 10.315f, 22.505f, 9.03f, 22.49f)
                curveTo(7.58f, 22.475f, 6.475f, 21.015f, 5.645f, 19.72f)
                curveTo(3.32f, 16.08f, 3.075f, 11.81f, 4.51f, 9.56f)
                curveTo(5.53f, 7.96f, 7.145f, 7.02f, 8.665f, 7.02f)
                curveTo(10.21f, 7.02f, 11.18f, 7.87f, 12.46f, 7.87f)
                curveTo(13.7f, 7.87f, 14.455f, 7.02f, 16.245f, 7.02f)
                curveTo(17.595f, 7.02f, 19.025f, 7.755f, 20.04f, 9.025f)
                curveTo(16.705f, 10.855f, 17.245f, 15.63f, 20.525f, 17.07f)
                close()
            }
        }.build()
}
