package me.onvo.design.controls

/**
 * Where a lifted item and what belongs to it stand on the screen, from top to bottom: the
 * accessory, the item, the menu. All values are pixels.
 */
internal data class LiftPlacement(
    val accessory: Int,
    val item: Int,
    val menu: Int,
) {
    companion object {
        /**
         * The item stays where it is if everything fits around it, and moves as little as possible
         * if not. One that is too tall runs out at the top and keeps its end, because the menu has
         * to be on the screen.
         *
         * @param top where the item is in its list.
         * @param accessory the height above the item, 0 without one.
         * @param from the first usable pixel, below the status bar.
         * @param to the last usable one, above the keyboard.
         */
        fun of(
            top: Int,
            item: Int,
            accessory: Int,
            menu: Int,
            gap: Int,
            from: Int,
            to: Int,
        ): LiftPlacement {
            val above = if (accessory > 0) accessory + gap else 0
            val below = if (menu > 0) menu + gap else 0
            val lowest = to - below - item
            val highest = from + above
            val y = if (lowest < highest) lowest else top.coerceIn(highest, lowest)
            return LiftPlacement(
                accessory = (y - above).coerceAtLeast(from),
                item = y,
                menu = y + item + gap,
            )
        }
    }
}
