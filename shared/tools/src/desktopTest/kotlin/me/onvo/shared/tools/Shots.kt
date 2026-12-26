package me.onvo.shared.tools

import androidx.compose.runtime.Composable
import java.io.File
import kotlin.test.assertTrue
import me.onvo.design.controls.OnvoSheetHost
import me.onvo.design.theme.OnvoTheme
import me.onvo.testkit.ShotSpec
import me.onvo.testkit.standardShots

internal fun shoot(
    name: String,
    specs: List<ShotSpec> = standardShots,
    settleMillis: Long = 1_500,
    content: @Composable () -> Unit,
): List<File> = me.onvo.testkit
    .shoot(
        name,
        specs,
        settleMillis,
        theme = { spec, screen -> OnvoTheme(spec.isDark, spec.language) { OnvoSheetHost { screen() } } },
        content = content,
    ).also { files -> assertTrue(files.all { it.length() > 5_000 }, "$name shows nothing") }
