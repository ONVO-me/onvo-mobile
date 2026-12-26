package me.onvo.shared.tools.code

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import me.onvo.design.theme.OnvoTheme
import me.onvo.shared.tools.CodeBlock
import me.onvo.shared.tools.CodeEditor
import me.onvo.shared.tools.CodeLanguage
import me.onvo.shared.tools.CodeSnippet
import me.onvo.shared.tools.shoot
import me.onvo.testkit.ShotSpec
import me.onvo.testkit.standardShots

internal val jump =
    """
    // Jump, but only from the ground
    const JUMP_SPEED = 12.5;

    function update(player, input) {
      if (input.pressed("Space") && player.onGround) {
        player.velocity.y = -JUMP_SPEED;
        player.onGround = false;
        sounds.play(`jump-${'$'}{player.skin}`);
      }
      player.velocity.y += 0.6; /* gravity */
      player.position.add(player.velocity);
      return new Player(player);
    }
    """.trimIndent()

class CodeShots {
    @Test
    fun `the editor`() {
        shoot("code-editor") { CodeEditor({}, {}, initial = CodeSnippet(jump, CodeLanguage.JavaScript), onPicture = { _, _ -> }) }
        shoot("code-editor-small", listOf(ShotSpec(width = 320, height = 560, fontScale = 2f, isDark = false))) {
            CodeEditor({}, {}, initial = CodeSnippet(jump, CodeLanguage.JavaScript), maxLength = 100, onPicture = { _, _ -> })
        }
    }

    @Test
    fun `blocks in posts`() {
        shoot("code-block", standardShots) {
            Column(
                Modifier.fillMaxSize().background(OnvoTheme.colors.canvas).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                CodeBlock(jump, CodeLanguage.JavaScript, collapsedLines = 6)
                CodeBlock("def hi(name: str) -> None:\n    print(f\"Hi {name}\")  # wave", CodeLanguage.Python, showsLineNumbers = true)
                CodeBlock("<canvas id=\"game\" width=\"320\"></canvas>", CodeLanguage.Html)
            }
        }
    }

    @Test
    fun `code as a picture`() {
        val measurer = TextMeasurer(createFontFamilyResolver(), Density(1f), LayoutDirection.Ltr, cacheSize = 0)
        val style = TextStyle(fontFamily = FontFamily.Monospace, lineHeight = 1.5.em)
        val painter = CodePainter(measurer, style, style)
        for ((name, code) in mapOf("short" to "print(1)", "usual" to jump, "long" to List(9) { jump }.joinToString("\n"))) {
            val picture = runBlocking { painter.picture(CodeSnippet(code, CodeLanguage.JavaScript)) }
            File("build/shots/code-picture-$name.png").apply { parentFile.mkdirs() }.writeBytes(picture.png)
            assertEquals(1080, picture.width)
            assertTrue(picture.height in 720..1350 && picture.png.size > 5_000, name)
        }
    }
}
