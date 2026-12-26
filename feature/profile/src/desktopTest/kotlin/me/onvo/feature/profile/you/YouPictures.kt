package me.onvo.feature.profile.you

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import kotlin.test.Test
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.membership.Membership
import me.onvo.feature.profile.support.inApp
import me.onvo.testkit.extremeShots
import me.onvo.testkit.shoot
import me.onvo.testkit.standardShots

class YouPictures {
    @Test
    fun theMenu() {
        shoot("you-menu", standardShots + extremeShots, theme = inApp) {
            Box(Modifier.fillMaxSize().background(OnvoTheme.colors.sheet)) {
                YouMenu(Membership.Creator, unread = 3, isInRoom = false, onOpen = {}, onSignOut = {})
            }
        }
    }

    @Test
    fun guests() {
        shoot("you-guest", standardShots + extremeShots, theme = inApp) { GuestScreen({}, {}) }
    }
}
