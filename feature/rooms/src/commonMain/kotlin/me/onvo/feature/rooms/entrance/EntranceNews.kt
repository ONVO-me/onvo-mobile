package me.onvo.feature.rooms.entrance

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import me.onvo.core.text.Strings
import me.onvo.design.controls.LocalToasts
import me.onvo.design.controls.Toast
import me.onvo.design.haptics.rememberHaptics
import me.onvo.domain.play.PlayCenter
import me.onvo.feature.rooms.parts.RoomText
import org.koin.compose.koinInject

/** Somebody closed the sheet while the host was still deciding. This tells how it ended. */
@Composable
internal fun EntranceNews(
    entrance: RoomEntrance = koinInject(),
    play: PlayCenter = koinInject(),
) {
    val toasts = LocalToasts.current
    val haptics = rememberHaptics()
    LaunchedEffect(entrance, toasts) {
        entrance.news.collect { news ->
            when (news) {
                is RoomEntrance.News.Arrived -> {
                    haptics.success()
                    val text =
                        if (news.isNew) {
                            Strings.text("rooms.setup.opened")
                        } else {
                            Strings.text("player.notify.admitted", "room" to RoomText.isolated(news.room))
                        }
                    toasts.success(text, Toast.Action(Strings.text("rooms.back")) { play.expand() })
                }
                is RoomEntrance.News.Refused -> toasts.error(Strings.text(news.textKey))
            }
        }
    }
}
