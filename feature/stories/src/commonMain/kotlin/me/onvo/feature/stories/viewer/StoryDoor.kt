package me.onvo.feature.stories.viewer

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned

/**
 * Where the rings of the row stand. The viewer grows out of the ring that was tapped and shrinks
 * into the ring of whoever is on screen when it closes.
 */
class StoryDoor {
    private val rings = mutableMapOf<String, LayoutCoordinates>()

    /** The person whose ring is inside of the viewer right now, so the row leaves its place empty. */
    var guest by mutableStateOf<String?>(null)

    internal fun stands(
        person: String,
        place: LayoutCoordinates,
    ) {
        rings[person] = place
    }

    internal fun leaves(person: String) {
        rings.remove(person)
    }

    /** Null when the ring is not on screen, or only a part of it is. */
    fun ring(person: String): Rect? {
        val place = rings[person]?.takeIf { it.isAttached } ?: return null
        val seen = place.boundsInWindow()
        val isWhole = seen.width >= place.size.width - 1 && seen.height >= place.size.height - 1
        return seen.takeIf { isWhole && !it.isEmpty }
    }
}

/** One for the app: the row and the viewer live far away from each other. */
val LocalStoryDoor = staticCompositionLocalOf { StoryDoor() }

/** Marks the ring of a person in the row. */
@Composable
internal fun Modifier.storyDoor(person: String): Modifier {
    val door = LocalStoryDoor.current
    DisposableEffect(door, person) { onDispose { door.leaves(person) } }
    val isAway = door.guest == person
    return onGloballyPositioned { door.stands(person, it) }.alpha(if (isAway) 0f else 1f)
}
