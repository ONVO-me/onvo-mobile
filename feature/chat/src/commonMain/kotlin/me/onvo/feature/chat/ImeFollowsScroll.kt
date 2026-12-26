package me.onvo.feature.chat

import androidx.compose.ui.Modifier

/** The keyboard leaves together with the finger that pulls the messages down, where the system can do that. */
internal expect fun Modifier.imeFollowsScroll(): Modifier
