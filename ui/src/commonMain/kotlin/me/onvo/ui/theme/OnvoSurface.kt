package me.onvo.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

/**
 * Clean control/container surface for capsules, stat boxes, and chips.
 * Exact port of iOS `OnvoSurface.swift`: primary-tinted 0.06 fill + 1 dp primary 0.08 hairline rim.
 */
fun Modifier.onvoControlSurface(shape: Shape = RoundedCornerShape(OnvoRadius.lg)): Modifier =
    composed {
        val primary = OnvoColor.primary
        this
            .clip(shape)
            .background(color = primary.copy(alpha = 0.06f), shape = shape)
            .border(width = 1.dp, color = primary.copy(alpha = 0.08f), shape = shape)
    }
