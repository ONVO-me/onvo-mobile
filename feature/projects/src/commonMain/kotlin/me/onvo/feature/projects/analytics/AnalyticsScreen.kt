package me.onvo.feature.projects.analytics

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import me.onvo.core.error.AppError
import me.onvo.core.format.OnvoFormat
import me.onvo.core.result.AppResult
import me.onvo.design.components.Card
import me.onvo.design.components.ChipBar
import me.onvo.design.components.Choice
import me.onvo.design.components.EmptyState
import me.onvo.design.components.ErrorState
import me.onvo.design.components.SectionHeader
import me.onvo.design.components.SegmentedPills
import me.onvo.design.components.SkeletonBox
import me.onvo.design.components.skeleton
import me.onvo.design.controls.MenuEntry
import me.onvo.design.controls.OnvoMenu
import me.onvo.design.controls.OnvoPage
import me.onvo.design.controls.OnvoTopBar
import me.onvo.design.controls.pressable
import me.onvo.design.controls.rememberTopBarState
import me.onvo.design.haptics.rememberHaptics
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tabular
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoRadius
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSize
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.build.BuildRepository
import me.onvo.domain.build.CreatorEngagement
import me.onvo.domain.build.CreatorReport
import me.onvo.domain.build.ProjectBoard
import me.onvo.feature.projects.StudioText
import me.onvo.navigation.LocalNavigator
import org.koin.compose.koinInject

private enum class AnalyticsPanel {
    Overview,
    Audience,
    Engagement,
    Discovery,
}

private enum class AnalyticsMetric(
    val key: String,
) {
    Plays("studio.insights.plays"),
    Players("studio.store.details.players"),
    Playtime("studio.insights.playtime"),
    Opens("studio.insights.opens"),
    ;

    fun value(metrics: CreatorReport.Metrics): Int =
        when (this) {
            Plays -> metrics.starts
            Players -> metrics.players
            Playtime -> metrics.seconds
            Opens -> metrics.opens
        }

    fun sourceCount(source: CreatorReport.Source): Int =
        when (this) {
            Plays -> source.starts
            Players -> source.players ?: 0
            Opens -> source.opens
            Playtime -> 0
        }

    fun format(value: Int): String =
        when (this) {
            Playtime -> InsightText.duration(value)
            else -> OnvoFormat.compact(value)
        }
}

/**
 * Creator analytics dashboard for all studio games or one selected project (`Route.Analytics`),
 * matching `apps/ios/Sources/Features/Build/Project/ProjectAnalytics.swift` (`oblien/onvo@60335b08`).
 */
@Composable
internal fun AnalyticsRoot(
    initialGameId: String?,
    builds: BuildRepository = koinInject(),
    board: ProjectBoard = koinInject(),
) {
    val navigator = LocalNavigator.current
    val haptics = rememberHaptics()
    val scope = rememberCoroutineScope()
    val scroll = rememberScrollState()
    val boardState by board.state.collectAsStateWithLifecycle()

    var selectedGameId by remember(initialGameId) { mutableStateOf(initialGameId) }
    var period by remember { mutableStateOf(CreatorReport.Period.Month) }
    var panel by remember { mutableStateOf(AnalyticsPanel.Overview) }
    var metric by remember { mutableStateOf(AnalyticsMetric.Plays) }
    var sourceMetric by remember { mutableStateOf(AnalyticsMetric.Plays) }

    var report by remember { mutableStateOf<CreatorReport?>(null) }
    var reportLoading by remember { mutableStateOf(true) }
    var reportError by remember { mutableStateOf<AppError?>(null) }

    var detail by remember { mutableStateOf<CreatorEngagement?>(null) }
    var detailLoaded by remember { mutableStateOf(false) }
    var detailLoading by remember { mutableStateOf(true) }
    var detailError by remember { mutableStateOf<AppError?>(null) }

    val sharedGames = remember(boardState.projects) { boardState.projects.filter { it.live != null || it.link != null } }
    val projectTitles = remember(boardState.projects) { boardState.projects.associate { it.id to it.title.ifBlank { it.id } } }
    val selectedProject = remember(boardState.projects, selectedGameId) { boardState.projects.firstOrNull { it.id == selectedGameId } }

    suspend fun loadSummary() {
        reportLoading = true
        reportError = null
        when (val res = builds.report(selectedGameId, period)) {
            is AppResult.Success -> {
                report = res.value
                reportLoading = false
            }
            is AppResult.Failure -> {
                reportError = res.error
                reportLoading = false
            }
        }
    }

    suspend fun loadDetail() {
        detailLoading = true
        detailError = null
        detailLoaded = false
        when (val res = builds.engagement(selectedGameId, period)) {
            is AppResult.Success -> {
                detail = res.value
                detailLoaded = true
                detailLoading = false
            }
            is AppResult.Failure -> {
                detailError = res.error
                detailLoading = false
            }
        }
    }

    suspend fun loadBoth() = coroutineScope {
        val summary = async { loadSummary() }
        val engagement = async { loadDetail() }
        summary.await()
        engagement.await()
    }

    LaunchedEffect(Unit) {
        if (boardState.projects.isEmpty()) board.refresh()
    }
    LaunchedEffect(selectedGameId, period) { loadBoth() }

    OnvoPage(
        topBar = {
            OnvoTopBar(
                title = tr("studio.tab.analytics"),
                onBack = navigator::back,
                state = rememberTopBarState(scroll),
                isLarge = false,
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(scroll)
                .padding(padding)
                .padding(vertical = OnvoSpacing.sm),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (initialGameId == null && sharedGames.size > 1) {
                val choices =
                    buildList {
                        add(Choice<String?>(null, tr("studio.list.filter.all")))
                        sharedGames.forEach { add(Choice<String?>(it.id, StudioText.title(it))) }
                    }.toImmutableList()
                ChipBar(
                    selection = selectedGameId,
                    choices = choices,
                    onSelect = { selectedGameId = it },
                    label = tr("studio.list.filter"),
                    modifier = Modifier.widthIn(max = OnvoSize.readable).fillMaxWidth().padding(bottom = OnvoSpacing.md),
                )
            }
            val loadedReport = report
            val hasAnyActivity =
                !reportLoading &&
                    reportError == null &&
                    loadedReport != null &&
                    (!loadedReport.isEmpty || detail?.hasActivity == true)
            Column(
                Modifier
                    .widthIn(max = OnvoSize.readable)
                    .fillMaxWidth()
                    .padding(horizontal = OnvoSpacing.page)
                    .padding(bottom = OnvoSpacing.section),
                verticalArrangement = Arrangement.spacedBy(OnvoSpacing.section),
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    var periodMenuOpen by remember { mutableStateOf(false) }
                    val periodLabel =
                        when (period) {
                            CreatorReport.Period.Week -> "7d"
                            CreatorReport.Period.Month -> "30d"
                            CreatorReport.Period.Quarter -> "90d"
                        }
                    Box(Modifier.padding(end = OnvoSpacing.sm)) {
                        Row(
                            Modifier
                                .heightIn(min = 38.dp)
                                .clip(OnvoShape.pill)
                                .background(OnvoTheme.colors.fill, OnvoShape.pill)
                                .pressable({ periodMenuOpen = true }, shape = OnvoShape.pill, label = tr("insights.reportingPeriod"))
                                .padding(horizontal = 14.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                periodLabel,
                                style = OnvoTheme.type.label.copy(fontWeight = FontWeight.SemiBold),
                                color = OnvoTheme.colors.text,
                            )
                            Icon(OnvoIcon.ChevronDown, null, size = 14.dp, tint = OnvoTheme.colors.text)
                        }
                        OnvoMenu(
                            isOpen = periodMenuOpen,
                            onDismiss = { periodMenuOpen = false },
                            items =
                                listOf(
                                    MenuEntry("7d", isChecked = period == CreatorReport.Period.Week) {
                                        haptics.select()
                                        period = CreatorReport.Period.Week
                                    },
                                    MenuEntry("30d", isChecked = period == CreatorReport.Period.Month) {
                                        haptics.select()
                                        period = CreatorReport.Period.Month
                                    },
                                    MenuEntry("90d", isChecked = period == CreatorReport.Period.Quarter) {
                                        haptics.select()
                                        period = CreatorReport.Period.Quarter
                                    },
                                ),
                        )
                    }
                    if (hasAnyActivity) {
                        ChipBar(
                            selection = panel,
                            choices =
                                persistentListOf(
                                    Choice(AnalyticsPanel.Overview, tr("studio.insights.plays"), icon = OnvoIcon.Chart),
                                    Choice(AnalyticsPanel.Audience, tr("compose.visibility"), icon = OnvoIcon.People),
                                    Choice(AnalyticsPanel.Engagement, tr("insights.engagement"), icon = OnvoIcon.Games),
                                    Choice(AnalyticsPanel.Discovery, tr("insights.discovery"), icon = OnvoIcon.Compass),
                                ),
                            onSelect = {
                                haptics.select()
                                panel = it
                            },
                            label = tr("studio.tab.analytics"),
                            modifier = Modifier.weight(1f),
                        )
                    } else {
                        Spacer(Modifier.weight(1f))
                    }
                }

                when {
                    reportLoading -> AnalyticsSkeleton()
                    reportError != null -> ErrorState(reportError, onRetry = { scope.launch { loadBoth() } })
                    else -> {
                        val loaded = report ?: CreatorReport()
                        if (hasAnyActivity) {
                            when (panel) {
                                AnalyticsPanel.Overview -> {
                                    OverviewSection(
                                        report = loaded,
                                        metric = metric,
                                        onSelectMetric = {
                                            haptics.select()
                                            metric = it
                                        },
                                    )
                                    val d = detail
                                    val timing = loaded.timing
                                    if (d != null) {
                                        SessionsDetailSections(d)
                                    } else if (detailLoaded && timing != null && timing.measuredStarts > 0) {
                                        val avgSeconds =
                                            (timing.measuredSeconds.toDouble() / timing.measuredStarts.toDouble()).roundToInt()
                                        InsightFactsSection(
                                            titleKey = "insights.sessionQuality",
                                            rows = listOf("insights.recordedAverage" to InsightText.duration(avgSeconds)),
                                        )
                                    }
                                    if (selectedGameId == null && loaded.games.isNotEmpty()) {
                                        TopGamesSection(loaded.games, projectTitles)
                                    }
                                }

                                AnalyticsPanel.Audience -> {
                                    detail?.let { GeographySections(it) }
                                    AudienceSection(loaded.totals)
                                    detail?.let { PlayersDetailSections(it) }
                                    if (loaded.retention.any { it.share != null }) {
                                        RetentionSection(loaded.retention)
                                    }
                                    detail?.devices?.let { DevicesSections(it) }
                                }

                                AnalyticsPanel.Engagement -> {
                                    HabitsSection(loaded.totals)
                                    detail?.let { EngagementDetailSections(it, singleGame = selectedGameId != null) }
                                    if (selectedGameId != null) {
                                        VersionsSections(loaded.versions, detail?.releases.orEmpty())
                                    }
                                }

                                AnalyticsPanel.Discovery -> {
                                    if (loaded.sources.isNotEmpty()) {
                                        SourcesSection(
                                            sources = loaded.sources,
                                            selected = sourceMetric,
                                            onSelect = {
                                                haptics.select()
                                                sourceMetric = it
                                            },
                                        )
                                    }
                                    detail?.let { DiscoveryDetailSections(it) }
                                    if (loaded.campaigns.isNotEmpty()) {
                                        CampaignsSection(loaded.campaigns)
                                    }
                                    if (loaded.sources.isEmpty() && detail == null && loaded.campaigns.isEmpty() && detailLoaded) {
                                        AnalyticsEmpty(isUnpublished = selectedProject?.let { it.live == null && it.link == null } == true)
                                    }
                                }
                            }
                        } else if (detailLoaded) {
                            AnalyticsEmpty(isUnpublished = selectedProject?.let { it.live == null && it.link == null } == true)
                        }

                        if (detailLoading) {
                            SkeletonBox(Modifier.fillMaxWidth().height(160.dp).skeleton(), radius = OnvoRadius.card)
                        } else if (detailError != null) {
                            ErrorState(detailError, onRetry = { scope.launch { loadDetail() } })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AnalyticsEmpty(isUnpublished: Boolean) {
    EmptyState(
        title = tr("studio.insights.empty"),
        message = tr(if (isUnpublished) "studio.insights.empty.new" else "studio.insights.empty.body"),
        icon = OnvoIcon.Chart,
    )
}

@Composable
private fun OverviewSection(
    report: CreatorReport,
    metric: AnalyticsMetric,
    onSelectMetric: (AnalyticsMetric) -> Unit,
) {
    val selectedMetric = if (metric == AnalyticsMetric.Playtime && !report.hasPlaytime) AnalyticsMetric.Plays else metric
    Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm)) {
        InsightRow(
            label = tr("rooms.playingNow"),
            value = OnvoFormat.grouped(report.online),
            modifier = Modifier.padding(horizontal = OnvoSpacing.sm),
        )
        AnalyticsMetric.entries.chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm)) {
                row.forEach { item ->
                    val missing = item == AnalyticsMetric.Playtime && !report.hasPlaytime
                    MetricTile(
                        metric = item,
                        now = item.value(report.totals),
                        before = if (missing) 0 else item.value(report.previous),
                        selected = item == selectedMetric,
                        missing = missing,
                        onClick = { onSelectMetric(item) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
        val timing = report.timing
        if (timing != null && report.totals.starts > 0) {
            InsightRow(
                label = tr("studio.insights.withTime"),
                value = "\u2066${OnvoFormat.grouped(timing.measuredStarts)} / ${OnvoFormat.grouped(report.totals.starts)}\u2069",
                modifier = Modifier.padding(horizontal = OnvoSpacing.sm),
            )
        }
        DailyChartCard(report, selectedMetric)
    }
}

@Composable
private fun MetricTile(
    metric: AnalyticsMetric,
    now: Int,
    before: Int,
    selected: Boolean,
    missing: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = OnvoTheme.colors
    val share = if (before > 0) (now - before).toDouble() / before else null
    Column(
        modifier
            .clip(OnvoShape.xl)
            .background(colors.card)
            .border(1.6.dp, if (selected) colors.ring else Color.Transparent, OnvoShape.xl)
            .pressable(shape = OnvoShape.xl, enabled = !missing, onClick = onClick)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Text(tr(metric.key), style = OnvoTheme.type.meta, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(if (missing) "—" else metric.format(now), style = OnvoTheme.type.title.tabular(), color = colors.text, maxLines = 1)
        Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
            if (share != null && abs(share) >= 0.005) {
                val up = share > 0
                val tint = if (up) colors.accent else colors.textSecondary
                Icon(if (up) OnvoIcon.ArrowUp else OnvoIcon.ArrowDown, null, size = 13.dp, tint = tint)
                Text(
                    InsightText.percent(abs(share)),
                    style = OnvoTheme.type.caption.copy(fontWeight = FontWeight.SemiBold).tabular(),
                    color = tint,
                )
            } else {
                Text(if (before == 0) " " else "0%", style = OnvoTheme.type.caption.tabular(), color = colors.textSecondary)
            }
        }
    }
}

@Composable
private fun DailyChartCard(
    report: CreatorReport,
    metric: AnalyticsMetric,
) {
    val colors = OnvoTheme.colors
    val values = remember(report.daily, metric) { report.daily.map { metric.value(it.metrics).toFloat() } }
    val peak = max(values.maxOrNull() ?: 1f, 1f)

    Card(Modifier.fillMaxWidth(), padding = OnvoSpacing.lg) {
        Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm)) {
            Canvas(Modifier.fillMaxWidth().height(180.dp)) {
                val n = values.size
                if (n < 2) return@Canvas
                val gridColor = colors.hairline
                for (i in 0..2) {
                    val y = size.height * (i / 2f)
                    drawLine(gridColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1.dp.toPx())
                }
                val dx = size.width / (n - 1).coerceAtLeast(1)
                val linePath = Path()
                val fillPath = Path()
                values.forEachIndexed { idx, v ->
                    val x = idx * dx
                    val y = size.height - (v / peak) * (size.height * 0.92f) - size.height * 0.04f
                    if (idx == 0) {
                        linePath.moveTo(x, y)
                        fillPath.moveTo(x, size.height)
                        fillPath.lineTo(x, y)
                    } else {
                        val prevX = (idx - 1) * dx
                        val prevY = size.height - (values[idx - 1] / peak) * (size.height * 0.92f) - size.height * 0.04f
                        val cx = (prevX + x) / 2f
                        linePath.cubicTo(cx, prevY, cx, y, x, y)
                        fillPath.cubicTo(cx, prevY, cx, y, x, y)
                    }
                    if (idx == n - 1) {
                        fillPath.lineTo(x, size.height)
                        fillPath.close()
                    }
                }
                drawPath(
                    path = fillPath,
                    brush = Brush.verticalGradient(listOf(colors.action.copy(alpha = 0.45f), colors.action.copy(alpha = 0.02f))),
                )
                drawPath(
                    path = linePath,
                    color = colors.ring,
                    style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
            }
            if (report.daily.isNotEmpty()) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(report.daily.first().day, style = OnvoTheme.type.caption.tabular(), color = colors.textTertiary)
                    Text(report.daily.last().day, style = OnvoTheme.type.caption.tabular(), color = colors.textTertiary)
                }
            }
        }
    }
}

@Composable
private fun AudienceSection(totals: CreatorReport.Metrics) {
    val colors = OnvoTheme.colors
    val groups =
        listOf(
            Triple(tr("studio.insights.guests"), totals.guests, Color(0xFF4DB6C4)),
            Triple(tr("studio.insights.free"), totals.free, colors.text),
            Triple("Plus", totals.plus, colors.ring),
            Triple("Creator", totals.creators, Color(0xFF8A6CF0)),
        )
    val total = max(groups.sumOf { it.second }, 1)

    Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm)) {
        SectionHeader(tr("studio.insights.audience"))
        Card(Modifier.fillMaxWidth(), padding = OnvoSpacing.lg) {
            Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md)) {
                Row(
                    Modifier.fillMaxWidth().height(10.dp).clip(CircleShape),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    groups.filter { it.second > 0 }.forEach { (_, count, tint) ->
                        Box(Modifier.weight(count.toFloat()).fillMaxHeight().background(tint))
                    }
                    if (groups.all { it.second == 0 }) {
                        Box(Modifier.fillMaxSize().background(colors.fill))
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm)) {
                    groups.forEach { (label, count, tint) ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(8.dp).background(tint, CircleShape))
                            Spacer(Modifier.size(OnvoSpacing.sm))
                            Text(label, style = OnvoTheme.type.callout, color = colors.text, modifier = Modifier.weight(1f))
                            Text(
                                "${OnvoFormat.compact(count)} (${InsightText.percent(count.toDouble() / total)})",
                                style = OnvoTheme.type.callout.tabular(),
                                color = colors.textSecondary,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SourcesSection(
    sources: List<CreatorReport.Source>,
    selected: AnalyticsMetric,
    onSelect: (AnalyticsMetric) -> Unit,
) {
    val active = if (selected == AnalyticsMetric.Playtime) AnalyticsMetric.Plays else selected
    val sorted = sources.sortedByDescending { active.sourceCount(it) }
    val peak = max(sorted.maxOfOrNull { active.sourceCount(it) } ?: 1, 1)

    Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm)) {
        SectionHeader(tr("studio.insights.sources"))
        Card(Modifier.fillMaxWidth(), padding = OnvoSpacing.lg) {
            Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md)) {
                SegmentedPills(
                    selection = active,
                    choices =
                        persistentListOf(
                            Choice(AnalyticsMetric.Plays, tr("studio.insights.plays")),
                            Choice(AnalyticsMetric.Players, tr("studio.store.details.players")),
                            Choice(AnalyticsMetric.Opens, tr("studio.insights.opens")),
                        ),
                    onSelect = onSelect,
                    fullWidth = true,
                    label = tr("studio.insights.sources"),
                )
                InsightList(rows = sorted, keyOf = { it.source }) { item ->
                    InsightBar(
                        label = InsightText.sourceLabel(item.source),
                        value = active.sourceCount(item),
                        maximum = peak,
                    )
                }
            }
        }
    }
}

@Composable
private fun RetentionSection(retention: List<CreatorReport.Retention>) {
    InsightSection(tr("studio.insights.retention")) {
        retention.filter { it.share != null }.forEach { row ->
            val share = row.share ?: return@forEach
            InsightRow(
                label = "D${row.day}",
                value = "${InsightText.percent(share)} (${OnvoFormat.leftToRight("${OnvoFormat.compact(row.retained)}/${OnvoFormat.compact(row.cohort)}")})",
            )
        }
    }
}

@Composable
private fun HabitsSection(totals: CreatorReport.Metrics) {
    val rows =
        listOf(
            "studio.insights.returning" to OnvoFormat.compact(totals.returning),
            "studio.insights.impressions" to OnvoFormat.compact(totals.impressions),
            "studio.insights.rooms" to OnvoFormat.compact(totals.rooms),
            "studio.insights.joins" to OnvoFormat.compact(totals.joins),
            "studio.insights.saves" to OnvoFormat.compact(totals.saves),
            "studio.insights.ratings" to OnvoFormat.compact(totals.ratings),
            "studio.insights.shares" to OnvoFormat.compact(totals.shares),
            "studio.insights.errors" to OnvoFormat.compact(totals.errors),
        )
    InsightFactsSection("studio.insights.habits", rows)
}

@Composable
private fun AnalyticsSkeleton() {
    Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md)) {
        repeat(2) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm)) {
                SkeletonBox(Modifier.weight(1f).height(92.dp).skeleton(), radius = OnvoRadius.xl)
                SkeletonBox(Modifier.weight(1f).height(92.dp).skeleton(), radius = OnvoRadius.xl)
            }
        }
        SkeletonBox(Modifier.fillMaxWidth().height(220.dp).skeleton(), radius = OnvoRadius.card)
    }
}
