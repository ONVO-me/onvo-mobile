package me.onvo.ui.common

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import me.onvo.ui.theme.OnvoColor
import me.onvo.ui.theme.OnvoRadius
import me.onvo.ui.theme.OnvoSpacing

/**
 * Gentle opacity breathe pulse (`1.0 -> 0.45`, 850 ms easeInOut) matching iOS `Skeleton.swift`.
 */
fun Modifier.skeleton(): Modifier =
    composed {
        val transition = rememberInfiniteTransition(label = "onvoSkeleton")
        val pulseAlpha by transition.animateFloat(
            initialValue = 1f,
            targetValue = 0.45f,
            animationSpec =
                infiniteRepeatable(
                    animation = tween(durationMillis = 850, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse,
                ),
            label = "onvoSkeletonAlpha",
        )
        alpha(pulseAlpha)
    }

/** Placeholder feed card matching iOS `SkeletonThreadCard` and `OnvoColor.cardFill`. */
@Composable
fun SkeletonThreadCard(modifier: Modifier = Modifier) {
    val fill = OnvoColor.tertiarySystemFill
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(OnvoRadius.xl))
                .background(OnvoColor.cardFill)
                .padding(OnvoSpacing.lg)
                .skeleton(),
        verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier =
                    Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(fill),
            )
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Box(
                    modifier =
                        Modifier
                            .width(130.dp)
                            .height(11.dp)
                            .clip(CircleShape)
                            .background(fill),
                )
                Box(
                    modifier =
                        Modifier
                            .width(90.dp)
                            .height(9.dp)
                            .clip(CircleShape)
                            .background(fill),
                )
            }
        }
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(12.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(fill),
        )
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(12.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(fill),
        )
        Box(
            modifier =
                Modifier
                    .width(180.dp)
                    .height(12.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(fill),
        )
        Spacer(Modifier.height(4.dp))
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(150.dp)
                    .clip(RoundedCornerShape(OnvoRadius.lg))
                    .background(fill),
        )
    }
}

/** Placeholder story rings matching iOS `StoriesSkeleton`. */
@Composable
fun StoriesSkeleton(modifier: Modifier = Modifier) {
    val fill = OnvoColor.tertiarySystemFill
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(horizontal = OnvoSpacing.md, vertical = OnvoSpacing.sm)
                .skeleton(),
        horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(6) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(
                    modifier =
                        Modifier
                            .size(62.dp)
                            .clip(CircleShape)
                            .background(fill),
                )
                Box(
                    modifier =
                        Modifier
                            .width(42.dp)
                            .height(8.dp)
                            .clip(CircleShape)
                            .background(fill),
                )
            }
        }
    }
}
