package me.onvo.design.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import me.onvo.design.resources.Res
import me.onvo.design.resources.arabic
import me.onvo.design.resources.gellix_bold
import me.onvo.design.resources.gellix_extrabold
import me.onvo.design.resources.gellix_medium
import me.onvo.design.resources.gellix_regular
import me.onvo.design.resources.gellix_semibold
import org.jetbrains.compose.resources.Font

@Composable
internal actual fun rememberOnvoFamily(language: String): FontFamily = if (language == "ar") {
    FontFamily(Font(Res.font.arabic))
} else {
    FontFamily(
        Font(Res.font.gellix_regular, FontWeight.Normal),
        Font(Res.font.gellix_medium, FontWeight.Medium),
        Font(Res.font.gellix_semibold, FontWeight.SemiBold),
        Font(Res.font.gellix_bold, FontWeight.Bold),
        Font(Res.font.gellix_extrabold, FontWeight.ExtraBold),
    )
}
