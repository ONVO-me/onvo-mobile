package me.onvo.design.glass

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertTrue
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.IconButton
import me.onvo.design.controls.IconButtonSurface
import me.onvo.design.controls.OnvoButton
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoTheme
import me.onvo.testkit.ShotSpec
import me.onvo.testkit.shoot

class GlassShots {
    private val both = listOf(ShotSpec(), ShotSpec(isDark = false))

    private fun picture(
        name: String,
        specs: List<ShotSpec> = both,
        content: @Composable () -> Unit,
    ) {
        val files = shoot(name, specs, theme = { s, c -> OnvoTheme(s.isDark, s.language) { c() } }, content = content)
        assertTrue(files.all { it.length() > 10_000 })
    }

    @Test
    fun `over art`() = picture("glass-art") { Surfaces { Art(TestArt.Mosslight) } }

    @Test
    fun `over dark art`() = picture("glass-dark-art") { Surfaces { Art(TestArt.Nightfall) } }

    @Test
    fun `over white and black`() = picture("glass-flat") {
        Surfaces {
            Row(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f).fillMaxSize().background(Color.White))
                Box(Modifier.weight(1f).fillMaxSize().background(Color.Black))
            }
        }
    }

    @Test
    fun `over the page`() = picture("glass-page") { Surfaces { Box(Modifier.fillMaxSize().background(OnvoTheme.colors.canvas)) } }

    @Test
    fun `blur only`() = quality(GlassQuality.Blur)

    @Test
    fun solid() = quality(GlassQuality.Solid)

    private fun quality(quality: GlassQuality) = picture("glass-${quality.name.lowercase()}") {
        CompositionLocalProvider(LocalGlassQuality provides quality) { Surfaces { Art(TestArt.Mosslight) } }
    }

    @Composable
    private fun Surfaces(content: @Composable () -> Unit) {
        GlassScene(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().glassSource()) { content() }
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(22.dp)) {
                Panel("Regular", GlassVariant.Regular)
                Panel("Clear", GlassVariant.Clear)
                Panel("Tinted", GlassVariant.Tinted(OnvoTheme.colors.danger))
                Panel("Action", GlassVariant.Action)
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(150.dp)
                        .glass(shape = OnvoShape.card)
                        .padding(20.dp),
                ) {
                    Column {
                        Text("A card of glass", style = OnvoTheme.type.title2)
                        Text(
                            "Secondary words stay readable over bright and busy pictures.",
                            style = OnvoTheme.type.meta,
                            color = OnvoTheme.colors.textSecondary,
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    for (surface in IconButtonSurface.entries) {
                        IconButton(OnvoIcon.Heart, "Like", {}, surface = surface, isOn = surface == IconButtonSurface.Glass, badge = 3)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OnvoButton("Invite", {}, icon = OnvoIcon.PersonPlus, kind = ButtonKind.Glass)
                    OnvoButton("Play", {}, icon = OnvoIcon.Play, kind = ButtonKind.GlassAction)
                }
                Box(Modifier.size(120.dp).glass(GlassVariant.Clear, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(OnvoIcon.Play, null, isSolid = true, size = 48.dp, tint = Color.White)
                }
            }
        }
    }

    @Composable
    private fun Panel(
        title: String,
        variant: GlassVariant,
    ) {
        Box(Modifier.fillMaxWidth().height(64.dp).glass(variant), contentAlignment = Alignment.Center) {
            Text(
                title,
                style = OnvoTheme.type.headline,
                color =
                    when (variant) {
                        GlassVariant.Clear -> Color.White
                        GlassVariant.Action -> OnvoTheme.colors.onAction
                        else -> OnvoTheme.colors.text
                    },
            )
        }
    }
}
