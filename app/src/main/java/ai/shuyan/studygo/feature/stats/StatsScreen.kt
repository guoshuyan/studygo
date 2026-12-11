package ai.shuyan.studygo.feature.stats

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ai.shuyan.studygo.core.motion.SgMotion
import ai.shuyan.studygo.data.usage.UsagePoint
import ai.shuyan.studygo.data.usage.UsageRange
import ai.shuyan.studygo.data.usage.UsageRank
import ai.shuyan.studygo.data.usage.UsageStore
import ai.shuyan.studygo.data.usage.UsageTotals
import ai.shuyan.studygo.ui.design.SgCard
import ai.shuyan.studygo.ui.design.SgEnter
import ai.shuyan.studygo.ui.design.SgSpace
import ai.shuyan.studygo.ui.icon.SgGlyph
import ai.shuyan.studygo.ui.icon.SgGlyphIcon
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import kotlinx.coroutines.delay

/** 排行里单独列出的条目数，其余并成「其他」（照 RikkaHub StatsPage.kt:82）。 */
private const val RANKING_LIMIT = 8

/** 热力图覆盖的周数（照 StatsPage.kt:219 的 53 周 = 一年）。 */
private const val HEATMAP_WEEKS = 53

private val ChartHeight: Dp = 180.dp
private val RankBarHeight: Dp = 8.dp
private val HeatCell: Dp = 11.dp
private val HeatGap: Dp = 2.dp
private val HeatCellRadius: Dp = 3.dp
private val HeatDowWidth: Dp = 15.dp
private val HeatMonthHeight: Dp = 14.dp

private val dayLabelFormatter: DateTimeFormatter =
    DateTimeFormatter.ofPattern("M月d日", Locale.CHINA)
private val monthLabelFormatter: DateTimeFormatter =
    DateTimeFormatter.ofPattern("yyyy年M月", Locale.CHINA)
private val axisDayFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("M/d", Locale.US)
private val axisMonthFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy/MM", Locale.US)


/**
 * 用量统计页：结构照 RikkaHub 的 StatsPage（ui/pages/stats/StatsPage.kt）——
 * 顶部标题 + 返回 + 时间范围分段、总数卡片网格、每日柱状图、模型/服务商排行、请求热力图。
 *
 * 差异只在依赖替换：图标用 SgGlyphIcon，配色用 MaterialTheme.colorScheme，数据来自 UsageStore。
 * 三张图全部是本文件里的 Canvas 手绘（柱状 / 排行条 / 热力图），没有图表库。
 */
@Composable
fun StatsScreen(
    usageStore: UsageStore,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    val records by usageStore.items.collectAsState()
    var range by rememberSaveable { mutableStateOf(UsageRange.MONTH) }

    val totals = remember(records, range) { usageStore.totals(range) }
    val trend = remember(records, range) { usageStore.trend(range) }
    val models = remember(records, range) { usageStore.byModel(range) }
    val providers = remember(records, range) { usageStore.byProvider(range) }
    val cost = remember(records, range) { usageStore.estimatedCost(range) }
    val perDay = remember(records) { usageStore.requestsPerDay() }
    val allTokens = remember(records) { records.sumOf { it.totalTokens.toLong() } }

    // 和提问记录页一样自带返回键处理，Lead 那边接不接进分层 BackHandler 都不会漏
    BackHandler { onBack() }

    Column(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(horizontal = SgSpace.page)
            .padding(top = 18.dp)
    ) {
        SgEnter(0) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    onClick = onBack,
                    shape = CircleShape,
                    color = scheme.surfaceContainerHigh,
                    contentColor = scheme.onSurfaceVariant
                ) {
                    SgGlyphIcon(
                        glyph = SgGlyph.ArrowBack,
                        size = 18.dp,
                        tint = scheme.onSurfaceVariant,
                        modifier = Modifier.padding(9.dp)
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "用量统计",
                        style = MaterialTheme.typography.headlineSmall,
                        color = scheme.onSurface
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = if (records.isEmpty()) {
                            "每发一次请求，这里就多一条记账"
                        } else {
                            "共 " + records.size + " 次请求 · " + formatTokens(allTokens) + " tokens"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant
                    )
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        SgEnter(1) { RangeSwitch(range = range, onSelect = { range = it }) }

        Spacer(Modifier.height(14.dp))

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(bottom = 28.dp)
        ) {
            item {
                SgEnter(2) { UsageTotalsGrid(totals = totals, cost = cost) }
            }
            if (records.isEmpty()) {
                item {
                    SgEnter(3) {
                        EmptyCard(text = "还没有用量记录。去「问」页问一个问题，回到这里就能看到柱状图和排行。")
                    }
                }
            } else {
                item {
                    SgEnter(3) {
                        UsageTrendCard(
                            points = trend.points,
                            byMonth = trend.byMonth,
                            totals = totals
                        )
                    }
                }
                item {
                    SgEnter(4) {
                        RankingCard(title = "按模型", rows = models, emptyText = "这个范围里还没有对话")
                    }
                }
                item {
                    SgEnter(5) {
                        RankingCard(title = "按服务商", rows = providers, emptyText = "这个范围里还没有对话")
                    }
                }
            }
            item {
                SgEnter(6) { HeatmapCard(requestsPerDay = perDay) }
            }
        }
    }
}

/** 时间范围分段控件（照 StatsPage.kt:377-405 的 ConnectedChoiceButtons，换成本地 Surface 实现）。 */
@Composable
private fun RangeSwitch(range: UsageRange, onSelect: (UsageRange) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(shape = CircleShape, color = scheme.surfaceContainerHigh) {
        Row(
            modifier = Modifier.padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            UsageRange.entries.forEach { option ->
                val selected = option == range
                Surface(
                    onClick = { onSelect(option) },
                    shape = CircleShape,
                    color = if (selected) scheme.primaryContainer else Color.Transparent,
                    contentColor = if (selected) scheme.onPrimaryContainer else scheme.onSurfaceVariant
                ) {
                    Text(
                        text = option.label,
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 7.dp)
                    )
                }
            }
        }
    }
}

/** 四张总数卡（照 StatsPage.kt:420-465 的 UsageTotalsGrid：2×2 网格 + 可选金额）。 */
@Composable
private fun UsageTotalsGrid(totals: UsageTotals, cost: Double?) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatCard(
                modifier = Modifier.weight(1f),
                glyph = SgGlyph.Chat,
                label = "请求数",
                value = formatCount(totals.requests.toLong())
            )
            StatCard(
                modifier = Modifier.weight(1f),
                glyph = SgGlyph.Price,
                label = "总 tokens",
                value = formatTokens(totals.totalTokens)
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatCard(
                modifier = Modifier.weight(1f),
                glyph = SgGlyph.ArrowBack,
                label = "输入 tokens",
                value = formatTokens(totals.promptTokens)
            )
            StatCard(
                modifier = Modifier.weight(1f),
                glyph = SgGlyph.ArrowForward,
                label = "输出 tokens",
                value = formatTokens(totals.completionTokens)
            )
        }
        if (cost != null) {
            StatCard(
                modifier = Modifier.fillMaxWidth(),
                glyph = SgGlyph.Price,
                label = "估算花费（按价格表，仅供参考）",
                value = "≈￥" + String.format(Locale.US, "%.2f", cost)
            )
        }
    }
}

@Composable
private fun StatCard(modifier: Modifier, glyph: SgGlyph, label: String, value: String) {
    val scheme = MaterialTheme.colorScheme
    SgCard(modifier = modifier, contentPadding = 15.dp) {
        SgGlyphIcon(glyph = glyph, size = 18.dp, tint = scheme.primary)
        Spacer(Modifier.height(8.dp))
        Text(text = value, style = MaterialTheme.typography.headlineSmall, color = scheme.onSurface)
        Spacer(Modifier.height(2.dp))
        Text(text = label, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
    }
}


/** 柱状趋势卡：读数行 + 柱状图（照 StatsPage.kt:473-510 的 UsageTrendCard）。 */
@Composable
private fun UsageTrendCard(points: List<UsagePoint>, byMonth: Boolean, totals: UsageTotals) {
    val scheme = MaterialTheme.colorScheme
    var selectedIndex by rememberSaveable(byMonth) { mutableStateOf<Int?>(null) }
    val selected = selectedIndex?.let { points.getOrNull(it) }
    val label = selected?.date?.format(if (byMonth) monthLabelFormatter else dayLabelFormatter)
        ?: "所选范围合计"
    val promptTokens = selected?.promptTokens ?: totals.promptTokens
    val completionTokens = selected?.completionTokens ?: totals.completionTokens

    SgCard(contentPadding = 16.dp) {
        Text(
            text = if (byMonth) "每月用量" else "每日用量",
            style = MaterialTheme.typography.titleMedium,
            color = scheme.onSurface
        )
        Spacer(Modifier.height(10.dp))
        Text(text = label, style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
        Text(
            text = formatTokens(promptTokens + completionTokens),
            style = MaterialTheme.typography.headlineSmall,
            color = scheme.onSurface
        )
        Spacer(Modifier.height(2.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = "输入 " + formatTokens(promptTokens),
                style = MaterialTheme.typography.labelMedium,
                color = scheme.onSurfaceVariant
            )
            Text(
                text = "输出 " + formatTokens(completionTokens),
                style = MaterialTheme.typography.labelMedium,
                color = scheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.height(12.dp))
        UsageColumnChart(
            points = points,
            byMonth = byMonth,
            selectedIndex = selectedIndex,
            onSelect = { index -> selectedIndex = index.takeIf { it != selectedIndex } }
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "按住某根柱子看那一天的明细",
            style = MaterialTheme.typography.labelSmall,
            color = scheme.onSurfaceVariant
        )
    }
}

/**
 * 手绘柱状图（照 StatsPage.kt:540-632 的 UsageColumnChart）。
 *
 * 绘制参数：高 180dp；三条横向参考线（最大值 / 一半 / 0，1px outlineVariant）；
 * y 轴刻度左对齐排在最左，其宽度即绘图区左边界 axisWidth + 8dp；
 * 柱宽 min(24dp, 槽宽 - 间隙)、间隙 min(2dp, 槽宽×0.3)，柱高按 niceCeil 取整后的轴上限换算；
 * 只给顶端两角圆角 min(4dp, 柱宽/2)，贴基线的一端保持方角；
 * 选中柱用 primary、其余 primary@0.35；x 轴只标首/中/末三处；点柱子选中、再点同一根取消。
 */
@Composable
private fun UsageColumnChart(
    points: List<UsagePoint>,
    byMonth: Boolean,
    selectedIndex: Int?,
    onSelect: (Int) -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val labelStyle = MaterialTheme.typography.labelSmall.copy(color = scheme.onSurfaceVariant)
    val textMeasurer = rememberTextMeasurer()
    val axisMax = remember(points) { niceCeil(points.maxOfOrNull { it.totalTokens } ?: 0L) }
    val yLabels = remember(axisMax, labelStyle) {
        listOf(axisMax, axisMax / 2, 0L).map { textMeasurer.measure(formatAxis(it), labelStyle) }
    }
    val xFormatter = remember(byMonth) { if (byMonth) axisMonthFormatter else axisDayFormatter }
    val xLabels = remember(points, labelStyle, xFormatter) {
        val indexes = if (points.size >= 3) {
            listOf(0, points.lastIndex / 2, points.lastIndex)
        } else {
            points.indices.toList()
        }
        indexes.map { index -> index to textMeasurer.measure(points[index].date.format(xFormatter), labelStyle) }
    }
    val axisWidth = (yLabels.maxOfOrNull { it.size.width } ?: 0).toFloat()
    val grow = remember { Animatable(0f) }
    LaunchedEffect(points, byMonth) {
        grow.snapTo(0f)
        grow.animateTo(1f, tween(SgMotion.EMPHASIS, easing = SgMotion.Emphasized))
    }

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(ChartHeight)
            .pointerInput(points.size, axisWidth) {
                detectTapGestures { offset ->
                    val plotLeft = axisWidth + 8.dp.toPx()
                    if (points.isEmpty() || offset.x < plotLeft) return@detectTapGestures
                    val slot = (size.width - plotLeft) / points.size
                    onSelect(((offset.x - plotLeft) / slot).toInt().coerceIn(points.indices))
                }
            }
    ) {
        val plotLeft = axisWidth + 8.dp.toPx()
        val xLabelHeight = (xLabels.maxOfOrNull { it.second.size.height } ?: 0) + 6.dp.toPx()
        val plotTop = yLabels.first().size.height / 2f
        val plotBottom = size.height - xLabelHeight
        val plotHeight = plotBottom - plotTop
        val plotWidth = size.width - plotLeft

        yLabels.forEachIndexed { index, text ->
            val y = plotTop + plotHeight * index / 2f
            drawLine(
                color = scheme.outlineVariant,
                start = Offset(plotLeft, y),
                end = Offset(size.width, y),
                strokeWidth = 1f
            )
            drawText(text, topLeft = Offset(axisWidth - text.size.width, y - text.size.height / 2f))
        }

        if (points.isEmpty() || axisMax <= 0) return@Canvas
        val slot = plotWidth / points.size
        val gap = minOf(2.dp.toPx(), slot * 0.3f)
        val barWidth = minOf(24.dp.toPx(), slot - gap).coerceAtLeast(1f)
        val radius = minOf(4.dp.toPx(), barWidth / 2)
        points.forEachIndexed { index, point ->
            if (point.totalTokens <= 0) return@forEachIndexed
            val height = (point.totalTokens.toFloat() / axisMax * plotHeight * grow.value)
                .coerceAtLeast(1.dp.toPx())
            val left = plotLeft + slot * index + (slot - barWidth) / 2
            val color = if (selectedIndex == null || selectedIndex == index) {
                scheme.primary
            } else {
                scheme.primary.copy(alpha = 0.35f)
            }
            val path = Path().apply {
                addRoundRect(
                    RoundRect(
                        left = left,
                        top = plotBottom - height,
                        right = left + barWidth,
                        bottom = plotBottom,
                        topLeftCornerRadius = CornerRadius(radius),
                        topRightCornerRadius = CornerRadius(radius),
                        bottomLeftCornerRadius = CornerRadius.Zero,
                        bottomRightCornerRadius = CornerRadius.Zero
                    )
                )
            }
            drawPath(path, color)
        }

        xLabels.forEach { (index, text) ->
            val center = plotLeft + slot * (index + 0.5f)
            val x = (center - text.size.width / 2f).coerceIn(plotLeft, size.width - text.size.width)
            drawText(text, topLeft = Offset(x, size.height - text.size.height))
        }
    }
}


/** 排行卡：单色横条，条长按第一名缩放，右侧标「token 数 · 占比」（照 StatsPage.kt:636-666）。 */
@Composable
private fun RankingCard(title: String, rows: List<UsageRank>, emptyText: String) {
    val scheme = MaterialTheme.colorScheme
    val merged = remember(rows) {
        if (rows.size <= RANKING_LIMIT) {
            rows
        } else {
            rows.take(RANKING_LIMIT - 1) + UsageRank(
                key = "other",
                label = "其他",
                sublabel = "",
                tokens = rows.drop(RANKING_LIMIT - 1).sumOf { it.tokens }
            )
        }
    }
    val total = merged.sumOf { it.tokens }
    val max = merged.maxOfOrNull { it.tokens } ?: 0L

    SgCard(contentPadding = 16.dp) {
        Text(text = title, style = MaterialTheme.typography.titleMedium, color = scheme.onSurface)
        Spacer(Modifier.height(10.dp))
        if (merged.isEmpty() || total <= 0 || max <= 0) {
            Text(
                text = emptyText,
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant
            )
        } else {
            merged.forEachIndexed { index, item ->
                RankingRow(
                    label = if (item.sublabel.isBlank()) item.label else item.label + " · " + item.sublabel,
                    tokens = item.tokens,
                    fraction = item.tokens.toFloat() / max,
                    share = item.tokens.toFloat() / total,
                    index = index
                )
                if (index != merged.lastIndex) Spacer(Modifier.height(12.dp))
            }
        }
    }
}

@Composable
private fun RankingRow(label: String, tokens: Long, fraction: Float, share: Float, index: Int) {
    val scheme = MaterialTheme.colorScheme
    val grow = remember(label) { Animatable(0f) }
    LaunchedEffect(label) {
        grow.snapTo(0f)
        delay((index.coerceAtMost(8) * SgMotion.STAGGER).toLong())
        grow.animateTo(1f, tween(SgMotion.STANDARD, easing = SgMotion.Enter))
    }
    Column {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = formatTokens(tokens) + " · " + String.format(Locale.US, "%.0f", share * 100) + "%",
                style = MaterialTheme.typography.labelMedium,
                color = scheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.height(6.dp))
        Canvas(modifier = Modifier.fillMaxWidth().height(RankBarHeight)) {
            val width = (size.width * fraction * grow.value)
                .coerceAtLeast(if (fraction > 0f) size.height else 0f)
            val radius = CornerRadius(minOf(4.dp.toPx(), size.height / 2))
            val path = Path().apply {
                addRoundRect(
                    RoundRect(
                        left = 0f,
                        top = 0f,
                        right = width,
                        bottom = size.height,
                        topLeftCornerRadius = CornerRadius.Zero,
                        bottomLeftCornerRadius = CornerRadius.Zero,
                        topRightCornerRadius = radius,
                        bottomRightCornerRadius = radius
                    )
                )
            }
            drawPath(path, scheme.primary)
        }
    }
}


/** 热力图卡：最近 53 周 × 7 天的小方块 + 图例（照 StatsPage.kt:174-342）。 */
@Composable
private fun HeatmapCard(requestsPerDay: Map<LocalDate, Int>) {
    val scheme = MaterialTheme.colorScheme
    SgCard(contentPadding = 16.dp) {
        Text(text = "请求热力图", style = MaterialTheme.typography.titleMedium, color = scheme.onSurface)
        Spacer(Modifier.height(4.dp))
        Text(
            text = "最近一年每天发起的请求次数",
            style = MaterialTheme.typography.labelSmall,
            color = scheme.onSurfaceVariant
        )
        Spacer(Modifier.height(12.dp))
        if (requestsPerDay.isEmpty()) {
            Text(
                text = "还没有请求记录，热力图会在你第一次提问后出现",
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant
            )
        } else {
            RequestsHeatmap(requestsPerDay = requestsPerDay)
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(text = "少", style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
                Spacer(Modifier.width(2.dp))
                listOf(0f, 0.25f, 0.5f, 0.75f, 1f).forEach { alpha ->
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(MaterialTheme.shapes.extraSmall)
                            .background(heatColor(alpha, scheme.surfaceVariant, scheme.primary))
                    )
                }
                Spacer(Modifier.width(2.dp))
                Text(text = "多", style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
            }
        }
    }
}

private fun heatColor(alpha: Float, empty: Color, active: Color): Color = when {
    alpha < 0f -> empty.copy(alpha = 0.3f)
    alpha == 0f -> empty
    else -> active.copy(alpha = alpha)
}

/**
 * 热力图本体（照 StatsPage.kt:212-327 的 ChatHeatmap，把 371 个 Box 换成一次 Canvas 绘制）。
 *
 * 绘制参数：格子 11dp、间距 2dp、圆角 3dp；左侧星期标签列 15dp（只标一/三/五）；
 * 顶部月份标签行 14dp（每周里出现 1 号就标那个月，1 月标年份）；起点是 52 周前的周日、共 53 周；
 * 未来的格子不画；计数按非零天数的四分位分档 → alpha 0.25 / 0.5 / 0.75 / 1。
 */
@Composable
private fun RequestsHeatmap(requestsPerDay: Map<LocalDate, Int>) {
    val scheme = MaterialTheme.colorScheme
    val today = LocalDate.now()
    val startSunday = today
        .with(TemporalAdjusters.previousOrSame(DayOfWeek.SUNDAY))
        .minusWeeks((HEATMAP_WEEKS - 1).toLong())
    val activeColor = scheme.primary
    val emptyColor = scheme.surfaceVariant
    val labelStyle = MaterialTheme.typography.labelSmall.copy(
        color = scheme.onSurfaceVariant,
        fontSize = MaterialTheme.typography.labelSmall.fontSize * 0.72f
    )
    val textMeasurer = rememberTextMeasurer()
    val scroll = rememberScrollState(initial = Int.MAX_VALUE)

    val thresholds = remember(requestsPerDay) {
        val active = requestsPerDay.values.filter { it > 0 }.sorted()
        listOf(
            active.getOrElse((active.size * 0.25).toInt()) { 1 },
            active.getOrElse((active.size * 0.50).toInt()) { 2 },
            active.getOrElse((active.size * 0.75).toInt()) { 3 }
        )
    }
    val dowLabels = remember(labelStyle) {
        listOf(1, 3, 5).map { dow ->
            dow to textMeasurer.measure(if (dow == 1) "一" else if (dow == 3) "三" else "五", labelStyle)
        }
    }
    val monthLabels = remember(startSunday, labelStyle) {
        (0 until HEATMAP_WEEKS).mapNotNull { week ->
            val weekStart = startSunday.plusDays((week * 7).toLong())
            val firstOfMonth = (0..6)
                .map { weekStart.plusDays(it.toLong()) }
                .firstOrNull { it.dayOfMonth == 1 }
                ?: return@mapNotNull null
            val text = if (firstOfMonth.monthValue == 1) {
                firstOfMonth.year.toString()
            } else {
                firstOfMonth.monthValue.toString() + "月"
            }
            Triple(week, text, textMeasurer.measure(text, labelStyle))
        }
    }

    val gridWidth = HeatDowWidth + (HeatCell + HeatGap) * HEATMAP_WEEKS - HeatGap
    val gridHeight = HeatMonthHeight + (HeatCell + HeatGap) * 7 - HeatGap

    Canvas(
        modifier = Modifier
            .horizontalScroll(scroll)
            .width(gridWidth)
            .height(gridHeight)
    ) {
        val cell = HeatCell.toPx()
        val step = cell + HeatGap.toPx()
        val left = HeatDowWidth.toPx()
        val top = HeatMonthHeight.toPx()
        val radius = CornerRadius(HeatCellRadius.toPx())

        dowLabels.forEach { (dow, text) ->
            drawText(
                text,
                topLeft = Offset(
                    left - text.size.width - 4.dp.toPx(),
                    top + dow * step + (cell - text.size.height) / 2f
                )
            )
        }

        monthLabels.forEach { entry ->
            drawText(
                entry.third,
                topLeft = Offset(left + entry.first * step, top - entry.third.size.height - 1.dp.toPx())
            )
        }

        for (week in 0 until HEATMAP_WEEKS) {
            for (dow in 0 until 7) {
                val date = startSunday.plusDays((week * 7 + dow).toLong())
                if (date.isAfter(today)) continue
                val count = requestsPerDay[date] ?: 0
                val alpha = when {
                    count == 0 -> 0f
                    count <= thresholds[0] -> 0.25f
                    count <= thresholds[1] -> 0.5f
                    count <= thresholds[2] -> 0.75f
                    else -> 1f
                }
                drawRoundRect(
                    color = heatColor(alpha, emptyColor, activeColor),
                    topLeft = Offset(left + week * step, top + dow * step),
                    size = Size(cell, cell),
                    cornerRadius = radius
                )
            }
        }
    }
}

@Composable
private fun EmptyCard(text: String) {
    val scheme = MaterialTheme.colorScheme
    SgCard(contentPadding = 20.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(scheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                SgGlyphIcon(glyph = SgGlyph.Price, size = 20.dp, tint = scheme.onPrimaryContainer)
            }
            Spacer(Modifier.width(14.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

// 坐标轴上限取 (1, 1.5, 2, 2.5, 3, 4, 5, 6, 8, 10) × 10^n 里不小于最大值的那个（照 StatsPage.kt:766-773）
private fun niceCeil(value: Long): Long {
    if (value <= 0) return 0
    var magnitude = 1L
    while (magnitude * 10 <= value) magnitude *= 10
    return listOf(10L, 15L, 20L, 25L, 30L, 40L, 50L, 60L, 80L, 100L)
        .map { it * magnitude / 10 }
        .first { it >= value }
}

// 刻度用的紧凑数字，去掉末尾多余的 0：500K / 2.5M 而不是 500.0K（照 StatsPage.kt:776-784）
private fun formatAxis(count: Long): String {
    val value = when {
        count >= 1_000_000_000 -> count / 1_000_000_000.0 to "B"
        count >= 1_000_000 -> count / 1_000_000.0 to "M"
        count >= 1_000 -> count / 1_000.0 to "K"
        else -> count.toDouble() to ""
    }
    val number = value.first
    val unit = value.second
    val text = if (number == number.toLong().toDouble()) {
        number.toLong().toString()
    } else {
        String.format(Locale.US, "%.1f", number).trimEnd('0').trimEnd('.')
    }
    return text + unit
}

private fun formatCount(count: Long): String = when {
    count >= 1_000_000 -> String.format(Locale.US, "%.1fM", count / 1_000_000.0)
    count >= 1_000 -> String.format(Locale.US, "%.1fK", count / 1_000.0)
    else -> count.toString()
}

private fun formatTokens(count: Long): String = when {
    count >= 1_000_000_000 -> String.format(Locale.US, "%.2fB", count / 1_000_000_000.0)
    count >= 1_000_000 -> String.format(Locale.US, "%.2fM", count / 1_000_000.0)
    count >= 1_000 -> String.format(Locale.US, "%.1fK", count / 1_000.0)
    else -> count.toString()
}
