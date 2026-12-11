package ai.shuyan.studygo.ui.render

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow

/* ---------------- 绘图块 ---------------- */

/** 多曲线配色：第一条用主题曲线色，其余按序取这三种。 */
private val PLOT_EXTRA_TINTS = listOf(
    Color(0xFFE53935),
    Color(0xFF1E88E5),
    Color(0xFF43A047)
)

/** 绘图边距：左留纵轴数字，上留纵轴名，下留横轴数字与横轴名，右留箭头与横轴名。 */
private val PAD_LEFT = 34.dp
private val PAD_RIGHT = 20.dp
private val PAD_TOP = 26.dp
private val PAD_BOTTOM = 30.dp

/**
 * 绘图块：y=f(x) / 参数方程 / 极坐标 / 隐函数，四种输入都从 payload 里解析（见 PlotModel）。
 *
 * 视窗按采样数据自适应（PlotModel.autoWindow）：尽量包含 0，横轴是时间 t 时从 0 起，
 * 参数/极坐标/隐函数按点集包围盒。拖动/缩放后转手动，复位回到自适应。
 * 曲线一律裁剪在绘图矩形内，坐标轴、刻度、轴标签都画在矩形边上，绝不溢出组件。
 */
@Composable
fun NativePlot(
    payload: String,
    color: Color,
    modifier: Modifier = Modifier,
    curveColor: Color = MaterialTheme.colorScheme.primary
) {
    // 解析 + 采样只做一次：隐函数要跑 200×200 网格，绝不能每帧重算
    val spec = remember(payload) { PlotModel.analyze(payload) }
    // 自适应视窗也只算一次（改 payload 才重算）
    val auto = remember(spec) { PlotModel.autoWindow(spec) }
    // 手动视窗；null = 自适应（复位回到这里）
    var manual by remember(spec) { mutableStateOf<PlotWindow?>(null) }
    val view = manual ?: auto
    val latest by rememberUpdatedState(view)

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 4.dp),
            horizontalArrangement = Arrangement.End
        ) {
            Text(
                text = "双指缩放 · 单指拖动",
                style = MaterialTheme.typography.labelSmall,
                color = color.copy(alpha = 0.45f),
                modifier = Modifier.padding(end = 6.dp)
            )
            Box(
                modifier = Modifier
                    .background(color.copy(alpha = 0.08f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            ) {
                Text(
                    text = "复位",
                    style = MaterialTheme.typography.labelSmall,
                    color = color.copy(alpha = 0.75f),
                    modifier = Modifier.clickable { manual = null }
                )
            }
        }

        Canvas(
            Modifier
                .fillMaxWidth()
                .height(240.dp)
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        // 手势回调在组合之外，用 rememberUpdatedState 读到最新视窗
                        val base = latest
                        val w = size.width.toFloat().coerceAtLeast(1f)
                        val h = size.height.toFloat().coerceAtLeast(1f)
                        val spanX = ((base.xMax - base.xMin) / zoom).coerceIn(0.2f, 400f)
                        val spanY = ((base.yMax - base.yMin) / zoom).coerceIn(0.2f, 400f)
                        val cx = (base.xMin + base.xMax) / 2f - pan.x / w * spanX
                        val cy = (base.yMin + base.yMax) / 2f + pan.y / h * spanY
                        manual = PlotWindow(
                            xMin = cx - spanX / 2f,
                            xMax = cx + spanX / 2f,
                            yMin = cy - spanY / 2f,
                            yMax = cy + spanY / 2f
                        )
                    }
                }
        ) {
            drawPlot(spec, view, color, curveColor)
        }
    }
}

/** 画一幅图：网格 → 裁剪在矩形内的曲线 → 坐标轴 / 刻度 / 轴标签。 */
private fun DrawScope.drawPlot(
    spec: PlotSpec,
    view: PlotWindow,
    color: Color,
    curveColor: Color
) {
    if (spec.curves.isEmpty()) return
    val w = size.width
    val h = size.height
    val frameL = PAD_LEFT.toPx()
    val frameT = PAD_TOP.toPx()
    val frameR = w - PAD_RIGHT.toPx()
    val frameB = h - PAD_BOTTOM.toPx()
    val plotW = frameR - frameL
    val plotH = frameB - frameT
    if (plotW < 40f || plotH < 40f) return

    val xMin = view.xMin
    val xMax = view.xMax
    val yMin = view.yMin
    val yMax = view.yMax

    fun px(x: Float) = frameL + (x - xMin) / (xMax - xMin) * plotW
    fun py(y: Float) = frameB - (y - yMin) / (yMax - yMin) * plotH

    // 网格：按 1/2/5 步长取整，最多 6 格
    val stepX = niceStep(xMax - xMin, 6)
    val stepY = niceStep(yMax - yMin, 5)
    val xTicks = ticks(xMin, xMax, stepX)
    val yTicks = ticks(yMin, yMax, stepY)
    val gridInk = color.copy(alpha = 0.07f)
    for (t in xTicks) {
        val gx = px(t)
        drawLine(gridInk, Offset(gx, frameT), Offset(gx, frameB), 1f)
    }
    for (t in yTicks) {
        val gy = py(t)
        drawLine(gridInk, Offset(frameL, gy), Offset(frameR, gy), 1f)
    }

    // 曲线：一律裁剪在绘图矩形内，绝不画到轴外
    clipRect(frameL, frameT, frameR, frameB) {
        spec.curves.forEachIndexed { index, curve ->
            val tint = if (index == 0) curveColor else PLOT_EXTRA_TINTS[index % PLOT_EXTRA_TINTS.size]
            when (curve) {
                is PlotCurve.Fn -> {
                    val steps = (plotW / 3f).toInt().coerceIn(160, 480)
                    var prev: Offset? = null
                    for (k in 0..steps) {
                        val x = xMin + (xMax - xMin) * k / steps
                        val y = curve.fn(x)
                        if (!drawableValue(y)) {
                            prev = null
                            continue
                        }
                        val cur = Offset(px(x), py(y))
                        val last = prev
                        if (last != null && !leapsPlot(last.y, cur.y, frameT, frameB, plotH)) {
                            drawLine(tint, last, cur, 3f, StrokeCap.Round)
                        }
                        prev = cur
                    }
                }

                is PlotCurve.Polyline -> {
                    var prev: Offset? = null
                    for (k in curve.xs.indices) {
                        val x = curve.xs[k]
                        val y = curve.ys[k]
                        if (!drawableValue(x) || !drawableValue(y)) {
                            prev = null
                            continue
                        }
                        val cur = Offset(px(x), py(y))
                        val last = prev
                        if (last != null && !leapsPlot(last.y, cur.y, frameT, frameB, plotH)) {
                            drawLine(tint, last, cur, 3f, StrokeCap.Round)
                        }
                        prev = cur
                    }
                }

                is PlotCurve.Iso -> {
                    var k = 0
                    while (k + 3 < curve.segments.size) {
                        val x0 = curve.segments[k]
                        val y0 = curve.segments[k + 1]
                        val x1 = curve.segments[k + 2]
                        val y1 = curve.segments[k + 3]
                        if (drawableValue(x0) && drawableValue(y0) &&
                            drawableValue(x1) && drawableValue(y1)
                        ) {
                            drawLine(
                                tint,
                                Offset(px(x0), py(y0)),
                                Offset(px(x1), py(y1)),
                                2.6f,
                                StrokeCap.Round
                            )
                        }
                        k += 4
                    }
                }
            }
        }
    }

    // 坐标轴：0 在视窗内就画在 0 上，否则贴到对应的边（v-t 图就是左 / 下两条边）
    val insideX0 = xMin <= 0f && xMax >= 0f
    val insideY0 = yMin <= 0f && yMax >= 0f
    val axisY = when {
        insideY0 -> py(0f)
        yMin > 0f -> frameB
        else -> frameT
    }
    val axisX = when {
        insideX0 -> px(0f)
        xMin > 0f -> frameL
        else -> frameR
    }
    val ink = color.copy(alpha = 0.75f)
    val arrow = 4.dp.toPx()
    // 横轴 + 箭头（箭头伸进右侧留白，仍在组件内）
    drawLine(ink, Offset(frameL - 2f, axisY), Offset(frameR + arrow * 2f, axisY), 2f, StrokeCap.Round)
    drawLine(ink, Offset(frameR + arrow * 2f, axisY), Offset(frameR + arrow * 0.1f, axisY - arrow), 2f, StrokeCap.Round)
    drawLine(ink, Offset(frameR + arrow * 2f, axisY), Offset(frameR + arrow * 0.1f, axisY + arrow), 2f, StrokeCap.Round)
    // 纵轴 + 箭头
    drawLine(ink, Offset(axisX, frameB + 2f), Offset(axisX, frameT - arrow * 2f), 2f, StrokeCap.Round)
    drawLine(ink, Offset(axisX, frameT - arrow * 2f), Offset(axisX - arrow, frameT - arrow * 0.1f), 2f, StrokeCap.Round)
    drawLine(ink, Offset(axisX, frameT - arrow * 2f), Offset(axisX + arrow, frameT - arrow * 0.1f), 2f, StrokeCap.Round)

    val canvas = drawContext.canvas.nativeCanvas
    val tickPaint = android.graphics.Paint().apply {
        this.color = color.copy(alpha = 0.55f).toArgb()
        textSize = 10.sp.toPx()
        isAntiAlias = true
    }
    val namePaint = android.graphics.Paint().apply {
        this.color = color.copy(alpha = 0.7f).toArgb()
        textSize = 13.sp.toPx()
        isAntiAlias = true
    }
    val tickHalf = 3.dp.toPx()
    val gap = 3.dp.toPx()
    val originShown = insideX0 && insideY0

    // 横轴刻度：数字压在轴下方（轴贴底时正好落进下边距）
    tickPaint.textAlign = android.graphics.Paint.Align.CENTER
    val xTextBase = if (axisY + tickHalf + gap + tickPaint.textSize <= h - 1f) {
        axisY + tickHalf + gap + tickPaint.textSize
    } else {
        axisY - tickHalf - gap
    }
    for (t in xTicks) {
        if (originShown && abs(t) < stepX * 0.4f) continue
        val gx = px(t)
        drawLine(ink, Offset(gx, axisY - tickHalf), Offset(gx, axisY + tickHalf), 1.4f)
        canvas.drawText(formatTick(t, stepX), gx, xTextBase, tickPaint)
    }

    // 纵轴刻度：数字靠轴左（轴贴左时正好落进左边距），放不下就改到右侧
    for (t in yTicks) {
        if (originShown && abs(t) < stepY * 0.4f) continue
        val gy = py(t)
        drawLine(ink, Offset(axisX - tickHalf, gy), Offset(axisX + tickHalf, gy), 1.4f)
        val text = formatTick(t, stepY)
        val base = gy + tickPaint.textSize * 0.35f
        val rightEdge = axisX - tickHalf - gap
        if (rightEdge - tickPaint.measureText(text) < 1f) {
            tickPaint.textAlign = android.graphics.Paint.Align.LEFT
            canvas.drawText(text, axisX + tickHalf + gap, base, tickPaint)
            tickPaint.textAlign = android.graphics.Paint.Align.RIGHT
        } else {
            tickPaint.textAlign = android.graphics.Paint.Align.RIGHT
            canvas.drawText(text, rightEdge, base, tickPaint)
        }
    }

    // 原点标记（两轴都穿过视窗内部时才画，替掉 0 刻度数字）
    if (originShown) {
        tickPaint.textAlign = android.graphics.Paint.Align.RIGHT
        canvas.drawText("O", axisX - tickHalf - gap, axisY + tickPaint.textSize + gap, tickPaint)
    }

    // 轴标签：横轴名贴箭头右上，纵轴名画在纵轴上方（跟表达式走：t / v / x / y / θ）
    namePaint.textAlign = android.graphics.Paint.Align.RIGHT
    val xNameBase = if (axisY + gap * 2f + namePaint.textSize <= h - 1f) {
        axisY + gap * 2f + namePaint.textSize
    } else {
        axisY - gap
    }
    canvas.drawText(spec.xLabel, w - 2f, xNameBase, namePaint)
    namePaint.textAlign = android.graphics.Paint.Align.LEFT
    val nameTop = frameT - gap * 2f
    if (axisX + gap * 2f + namePaint.measureText(spec.yLabel) > w - 2f) {
        namePaint.textAlign = android.graphics.Paint.Align.RIGHT
        canvas.drawText(spec.yLabel, axisX - gap, nameTop, namePaint)
    } else {
        canvas.drawText(spec.yLabel, axisX + gap * 2f, nameTop, namePaint)
    }
}

private fun drawableValue(v: Float): Boolean = !v.isNaN() && !v.isInfinite() && abs(v) < 1e5f

/** 相邻两点各在绘图区一侧很远：中间是渐近线，不要连成一条竖线。 */
private fun leapsPlot(aY: Float, bY: Float, top: Float, bottom: Float, height: Float): Boolean =
    (aY < top - height && bY > bottom + height) || (bY < top - height && aY > bottom + height)

/** 刻度步长取 1/2/5×10^k，让视窗里最多出现 count 格。 */
private fun niceStep(span: Float, count: Int): Float {
    if (!(span > 0f) || !span.isFinite()) return 1f
    val raw = span / count
    val power = 10f.pow(floor(log10(raw)))
    val unit = raw / power
    val factor = when {
        unit >= 7.5f -> 10f
        unit >= 3.5f -> 5f
        unit >= 1.5f -> 2f
        else -> 1f
    }
    return factor * power
}

private fun ticks(min: Float, max: Float, step: Float): List<Float> {
    if (!(step > 0f) || !(max > min)) return emptyList()
    val first = ceil(min / step - 1e-4f).toInt()
    val last = floor(max / step + 1e-4f).toInt()
    if (last < first || last - first > 40) return emptyList()
    return (first..last).map { it * step }
}

/** 刻度数字：按步长定小数位，去掉尾随 0（不写科学计数法，板书要能读）。 */
private fun formatTick(value: Float, step: Float): String {
    val decimals = when {
        step >= 1f -> 0
        step >= 0.1f -> 1
        step >= 0.01f -> 2
        else -> 3
    }
    val pattern = "%." + decimals + "f"
    var text = String.format(java.util.Locale.US, pattern, value)
    if (text.contains('.')) text = text.trimEnd('0').trimEnd('.')
    return if (text == "-0") "0" else text
}
