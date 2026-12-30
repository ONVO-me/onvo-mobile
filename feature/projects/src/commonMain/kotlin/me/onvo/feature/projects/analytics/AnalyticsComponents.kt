package me.onvo.feature.projects.analytics

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.time.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import me.onvo.core.format.OnvoFormat
import me.onvo.design.components.Card
import me.onvo.design.components.SectionHeader
import me.onvo.design.controls.pressable
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tabular
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.build.CreatorEngagement

@Composable
internal fun InsightSection(
    title: String,
    content: @Composable () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm)) {
        SectionHeader(title)
        Card(Modifier.fillMaxWidth(), padding = OnvoSpacing.lg) {
            Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md)) {
                content()
            }
        }
    }
}

@Composable
internal fun InsightFactsSection(
    titleKey: String,
    rows: List<Pair<String, String>>,
    noteKey: String? = null,
) {
    InsightSection(tr(titleKey)) {
        InsightFacts(rows)
        if (noteKey != null) InsightNote(noteKey)
    }
}

@Composable
internal fun EmptyBreakdownSection(
    titleKey: String,
    emptyKey: String,
) {
    InsightSection(tr(titleKey)) {
        InsightNote(emptyKey)
    }
}

@Composable
internal fun InsightRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    val colors = OnvoTheme.colors
    Row(
        modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = OnvoTheme.type.callout,
            color = colors.textSecondary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(end = OnvoSpacing.sm),
        )
        Text(
            text = value,
            style = OnvoTheme.type.callout.tabular(),
            color = colors.text,
            textAlign = TextAlign.End,
            maxLines = 1,
        )
    }
}

@Composable
internal fun InsightFacts(rows: List<Pair<String, String>>) {
    Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm)) {
        rows.forEach { (key, value) ->
            InsightRow(label = tr(key), value = value)
        }
    }
}

@Composable
internal fun InsightNote(key: String) {
    Text(
        text = tr(key, "count" to CreatorEngagement.MINIMUM_AUDIENCE),
        style = OnvoTheme.type.meta,
        color = OnvoTheme.colors.textSecondary,
    )
}

@Composable
internal fun InsightBar(
    label: String,
    value: Int,
    maximum: Int,
    modifier: Modifier = Modifier,
) {
    val colors = OnvoTheme.colors
    val ratio = if (value > 0) (value.toFloat() / max(maximum, value).toFloat()).coerceIn(0.03f, 1f) else 0f
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        InsightRow(label = label, value = InsightText.count(value))
        Box(Modifier.fillMaxWidth().height(5.dp).clip(CircleShape).background(colors.fill)) {
            if (ratio > 0f) {
                Box(Modifier.fillMaxWidth(ratio).height(5.dp).clip(CircleShape).background(colors.ring))
            }
        }
    }
}

@Composable
internal fun InsightExpandableRow(
    key: Any,
    header: @Composable () -> Unit,
    detail: @Composable () -> Unit,
) {
    var expanded by remember(key) { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.xs)) {
        Row(
            Modifier
                .fillMaxWidth()
                .pressable(onClick = { expanded = !expanded })
                .padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
        ) {
            Box(Modifier.weight(1f)) { header() }
            Icon(
                icon = if (expanded) OnvoIcon.ChevronUp else OnvoIcon.ChevronDown,
                label = null,
                size = 16.dp,
                tint = OnvoTheme.colors.textSecondary,
            )
        }
        AnimatedVisibility(visible = expanded) {
            Column(
                Modifier.padding(start = OnvoSpacing.sm, top = OnvoSpacing.xs, bottom = OnvoSpacing.xs),
                verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
            ) {
                detail()
            }
        }
    }
}

@Composable
internal fun <T> InsightList(
    rows: List<T>,
    keyOf: (T) -> Any,
    itemContent: @Composable (T) -> Unit,
) {
    var limit by remember(rows.size) { mutableIntStateOf(6) }
    Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md)) {
        rows.take(limit).forEach { row ->
            androidx.compose.runtime.key(keyOf(row)) {
                itemContent(row)
            }
        }
        if (rows.size > limit) {
            Text(
                text = tr("feed.card.showMore"),
                style = OnvoTheme.type.callout.copy(fontWeight = FontWeight.SemiBold),
                color = OnvoTheme.colors.accent,
                modifier = Modifier.pressable(onClick = { limit += 12 }).padding(vertical = OnvoSpacing.xs),
            )
        }
    }
}

internal object InsightText {
    fun count(value: Int): String = OnvoFormat.grouped(value)

    fun percent(share: Double): String = "${(share * 100.0).roundToInt()}%"

    fun fraction(
        count: Int,
        total: Int,
    ): String {
        if (total <= 0) return "—"
        val ratio = "\u2066${OnvoFormat.grouped(count)} / ${OnvoFormat.grouped(total)}\u2069"
        return "$ratio · ${percent(count.toDouble() / total.toDouble())}"
    }

    fun duration(seconds: Int): String {
        if (seconds < 60) return "${seconds}s"
        val mins = seconds / 60
        if (mins < 60) return "${mins}m"
        val hours = mins / 60
        val rem = mins % 60
        return if (rem == 0) "${hours}h" else "${hours}h ${rem}m"
    }

    fun millis(
        total: Int,
        samples: Int = 1,
    ): String {
        if (samples <= 0) return "—"
        val ms = (total.toDouble() / samples.toDouble()).roundToInt()
        return when {
            ms < 1000 -> "${ms}ms"
            ms < 60_000 -> {
                val tenths = (ms / 100.0).roundToInt()
                "${tenths / 10}.${tenths % 10}s"
            }
            else -> duration(ms / 1000)
        }
    }

    fun bytes(bytes: Long): String {
        if (bytes < 1024L) return "${bytes} B"
        val kb = bytes / 1024.0
        if (kb < 1024.0) return "${(kb * 10).roundToInt() / 10.0} KB"
        val mb = kb / 1024.0
        return "${(mb * 10).roundToInt() / 10.0} MB"
    }

    fun utc(timestampMs: Long): String {
        if (timestampMs <= 0L) return "—"
        val dt = Instant.fromEpochMilliseconds(timestampMs).toLocalDateTime(TimeZone.UTC)
        val hh = dt.hour.toString().padStart(2, '0')
        val mm = dt.minute.toString().padStart(2, '0')
        return "$hh:$mm"
    }

    @Composable
    fun sourceLabel(source: String): String =
        when (source.lowercase()) {
            "store" -> tr("studio.insights.from.store")
            "feed", "timeline" -> tr("studio.insights.from.timeline")
            "profile" -> tr("studio.insights.from.profile")
            "room", "rooms" -> tr("studio.insights.from.room")
            "link", "share" -> tr("studio.insights.from.link")
            "direct" -> tr("studio.insights.from.direct")
            "story", "stories" -> tr("studio.insights.from.story")
            "external" -> tr("studio.insights.from.external")
            "search" -> tr("studio.insights.from.search")
            "chat", "dm" -> tr("studio.insights.from.dm")
            else -> source.replaceFirstChar { it.uppercase() }
        }

    fun regionName(areaCode: String): String =
        when (areaCode) {
            "002" -> "Africa"
            "019" -> "Americas"
            "142" -> "Asia"
            "150" -> "Europe"
            "009" -> "Oceania"
            else -> areaCode
        }
}
