package me.onvo.design.brand

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Accounts a person can sign in with. */
enum class ProviderBrand { Google, Apple, X }

/** The logo for a sign-in button. Google keeps its own colors, as its rules ask. */
@Composable
fun ProviderMark(
    provider: ProviderBrand,
    modifier: Modifier = Modifier,
    size: Dp = 20.dp,
    tint: Color = LocalContentColor.current,
) {
    val vector =
        when (provider) {
            ProviderBrand.Google -> BrandVectors.google
            ProviderBrand.Apple -> BrandVectors.apple
            ProviderBrand.X -> BrandVectors.x
        }
    Image(
        painter = rememberVectorPainter(vector),
        contentDescription = null,
        modifier = modifier.size(size),
        colorFilter = if (provider == ProviderBrand.Google) null else ColorFilter.tint(tint),
    )
}
