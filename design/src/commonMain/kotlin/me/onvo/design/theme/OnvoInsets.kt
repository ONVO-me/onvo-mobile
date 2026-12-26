package me.onvo.design.theme

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.unit.dp

/**
 * How much of the lower end of the screen is covered: the system's navigation bar, the floating
 * tab bar and the capsule of a running game. Content scrolls behind them, so lists add this to
 * their bottom padding and floating buttons sit above it. On pages without the tab bar it is the
 * navigation bar alone. The keyboard is not part of it.
 */
val LocalBottomInset = compositionLocalOf { 0.dp }

/**
 * How much of the upper end is covered by a header that belongs to somebody else. It is zero almost
 * everywhere, because a page knows its own bar. The room directory inside the Games tab adds it to
 * the top padding of its list, so that rows scroll under the switch between Store, Rooms and Library.
 * The status bar is part of it.
 */
val LocalTopInset = compositionLocalOf { 0.dp }

/** False for a page beside its list: there is nothing below it to go back to, so it shows no arrow. */
val LocalHasWayBack = compositionLocalOf { true }
