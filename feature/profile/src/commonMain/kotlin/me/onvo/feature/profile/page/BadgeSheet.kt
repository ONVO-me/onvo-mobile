package me.onvo.feature.profile.page

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import me.onvo.design.badges.BadgeMark
import me.onvo.design.badges.BadgeMeaning
import me.onvo.design.badges.BadgeSeal
import me.onvo.design.badges.title
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.OnvoSheet
import me.onvo.design.controls.pressable
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.navigation.AppLink
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.Route
import me.onvo.shared.people.leftToRight

/**
 * What the badge next to a name stands for. The badge sways like a charm and follows drag gestures
 * in 3D. Supports switching among multiple badges, opening an affiliated business profile, viewing
 * a business/crew's affiliates, and managing one's own crew.
 */
@Composable
internal fun BadgeSheet(
    marks: List<BadgeMark>,
    onDismiss: () -> Unit,
    businessHandle: String? = null,
    isSelf: Boolean = false,
) {
    if (marks.isEmpty()) return
    val navigator = LocalNavigator.current
    var selected by remember(marks) { mutableStateOf(marks.first()) }
    val business = marks.firstNotNullOfOrNull { it.business }
    val showsAffiliates = marks.any { it.meaning == BadgeMeaning.Business || it.meaning == BadgeMeaning.Crew } && !businessHandle.isNullOrBlank()
    val leadsIt = isSelf && selected.meaning == BadgeMeaning.Crew

    OnvoSheet(onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = OnvoSpacing.page)
                .padding(top = OnvoSpacing.xl, bottom = OnvoSpacing.xl),
            verticalArrangement = Arrangement.spacedBy(OnvoSpacing.xl),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            BadgeCharm(mark = selected)
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = selected.title,
                    color = OnvoTheme.colors.text,
                    style = OnvoTheme.type.title,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = selected.meaningText(),
                    color = OnvoTheme.colors.textSecondary,
                    style = OnvoTheme.type.callout,
                    textAlign = TextAlign.Center,
                )
            }
            if (marks.size > 1) {
                Row(horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm)) {
                    for (mark in marks) {
                        val isChosen = mark == selected
                        Box(
                            Modifier
                                .size(48.dp)
                                .background(if (isChosen) OnvoTheme.colors.accentSoft else OnvoTheme.colors.fill, CircleShape)
                                .border(1.5.dp, if (isChosen) OnvoTheme.colors.ring else Color.Transparent, CircleShape)
                                .pressable({ selected = mark }, shape = CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            BadgeSeal(mark, size = 26.dp)
                        }
                    }
                }
            }
            if (business != null) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .background(OnvoTheme.colors.cardRaised, OnvoShape.card)
                        .pressable(
                            onClick = {
                                onDismiss()
                                navigator.open(Route.Profile(business.username))
                            },
                            shape = OnvoShape.card,
                        )
                        .padding(OnvoSpacing.lg),
                    horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BadgeSeal(BadgeMark(selected.artwork, BadgeMeaning.Affiliate, business), size = 44.dp)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = if (selected.business == null) tr("badge.affiliate", "name" to business.name) else business.name,
                            style = OnvoTheme.type.callout.copy(fontWeight = FontWeight.SemiBold),
                            color = OnvoTheme.colors.text,
                        )
                        Text(
                            text = "@${business.username}".leftToRight(),
                            style = OnvoTheme.type.meta,
                            color = OnvoTheme.colors.textSecondary,
                        )
                    }
                    Icon(OnvoIcon.ChevronRight, null, size = 18.dp, tint = OnvoTheme.colors.textTertiary)
                }
            }
            if (showsAffiliates && businessHandle != null) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .background(OnvoTheme.colors.cardRaised, OnvoShape.card)
                        .pressable(
                            onClick = {
                                onDismiss()
                                navigator.open(Route.Affiliates(businessHandle))
                            },
                            shape = OnvoShape.card,
                        )
                        .padding(OnvoSpacing.lg),
                    horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        tr("badge.affiliates"),
                        Modifier.weight(1f),
                        style = OnvoTheme.type.callout.copy(fontWeight = FontWeight.SemiBold),
                        color = OnvoTheme.colors.text,
                    )
                    Icon(OnvoIcon.ChevronRight, null, size = 18.dp, tint = OnvoTheme.colors.textTertiary)
                }
            }
            if (leadsIt) {
                OnvoButton(
                    title = tr("crew.manage"),
                    onClick = {
                        onDismiss()
                        navigator.open(Route.Settings(AppLink.SettingsSection.Crew))
                    },
                    icon = OnvoIcon.People,
                    kind = ButtonKind.Secondary,
                    fullWidth = true,
                )
            }
        }
    }
}

@Composable
private fun BadgeCharm(mark: BadgeMark) {
    var dragX by remember { mutableFloatStateOf(0f) }
    var dragY by remember { mutableFloatStateOf(0f) }
    val reduceMotion = OnvoTheme.motion.isReduced
    val phase =
        if (reduceMotion) {
            null
        } else {
            rememberInfiniteTransition().animateFloat(
                initialValue = 0f,
                targetValue = (2.0 * PI).toFloat(),
                animationSpec = infiniteRepeatable(tween(4800, easing = LinearEasing), RepeatMode.Restart),
            )
        }
    Box(
        Modifier
            .size(124.dp)
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragEnd = {
                        dragX = 0f
                        dragY = 0f
                    },
                    onDragCancel = {
                        dragX = 0f
                        dragY = 0f
                    },
                    onDrag = { _, amount ->
                        dragX = (dragX + amount.x).coerceIn(-130f, 130f)
                        dragY = (dragY + amount.y).coerceIn(-130f, 130f)
                    },
                )
            }
            .graphicsLayer {
                val held = dragX != 0f || dragY != 0f
                val angle = phase?.value ?: 0f
                rotationY = if (held) dragX / 2.4f else if (phase != null) sin(angle) * 16f else 0f
                rotationX = if (held) -dragY / 2.4f else if (phase != null) cos(angle * 0.7f) * 7f else 0f
                cameraDistance = 12f * density
            },
        contentAlignment = Alignment.Center,
    ) {
        BadgeSeal(mark, size = 112.dp)
    }
}

@Composable
private fun BadgeMark.meaningText(): String = when (meaning) {
    BadgeMeaning.Plus -> tr("badge.about.plus")
    BadgeMeaning.Creator -> tr("badge.about.creator")
    BadgeMeaning.Business -> tr("badge.about.business")
    BadgeMeaning.Crew -> tr("badge.about.crew")
    BadgeMeaning.Affiliate -> tr("badge.about.affiliate", "name" to (business?.name ?: ""))
    BadgeMeaning.Verified -> tr("badge.about.verified")
    BadgeMeaning.Arcade, BadgeMeaning.Crown, BadgeMeaning.Play, BadgeMeaning.Onvo -> tr("badge.about.award")
}
