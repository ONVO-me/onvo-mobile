package me.onvo.feature.auth.links

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import me.onvo.design.theme.OnvoMotion

internal fun fade(): ContentTransform = fadeIn(OnvoMotion.fade()) togetherWith fadeOut(OnvoMotion.fade())
