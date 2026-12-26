package me.onvo.design.components

import androidx.compose.runtime.Immutable
import me.onvo.core.format.OnvoFormat
import me.onvo.design.icons.OnvoIcon

/** One option of [SegmentedPills], [ChipBar], [UnderlineTabs] or [ListPicker]. */
@Immutable
data class Choice<V>(
    val value: V,
    val title: String,
    val icon: OnvoIcon? = null,
    /** Shown next to the title when it is above zero. */
    val count: Int = 0,
    /** A short lemon remark, such as "17% off". */
    val note: String? = null,
)

/** Counts next to a title stay short. */
internal fun shortCount(count: Int): String = if (count > 99) OnvoFormat.leftToRight("99+") else count.toString()
