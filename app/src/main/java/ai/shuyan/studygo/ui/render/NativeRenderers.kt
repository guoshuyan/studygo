package ai.shuyan.studygo.ui.render

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/* ---------------- 公式：行内元素排版（文本 / 分式） ---------------- */

sealed interface Fx {
    data class Txt(
        val text: String,
        val italic: Boolean = true,
        val sub: Boolean = false,
        val sup: Boolean = false
    ) : Fx

    data class Frac(val num: List<Fx>, val den: List<Fx>) : Fx
}

@Composable
fun NativeFormula(latex: String, color: Color, modifier: Modifier = Modifier) {
    val cleaned = latex.trim().removePrefix("$$").removeSuffix("$$").replace("$", "").trim()
    val items = parseFx(cleaned)

    Box(
        modifier = modifier.fillMaxWidth().padding(vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.fillMaxWidth()
        ) {
            items.forEach { item -> FxNode(item, color) }
        }
    }
}

@Composable
private fun FxNode(item: Fx, color: Color) {
    when (item) {
        is Fx.Txt -> {
            val size = when {
                item.sub || item.sup -> 13.sp
                else -> 22.sp
            }
            Text(
                text = item.text,
                color = color,
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontFamily = FontFamily.Serif,
                    fontStyle = if (item.italic) FontStyle.Italic else FontStyle.Normal,
                    fontSize = size,
                    fontWeight = FontWeight.Medium
                ),
                modifier = if (item.sub || item.sup) {
                    Modifier.padding(top = if (item.sub) 12.dp else 0.dp, bottom = if (item.sup) 12.dp else 0.dp)
                } else {
                    Modifier
                }
            )
        }

        is Fx.Frac -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                item.num.forEach { FxNode(it, color) }
            }
            HorizontalDivider(
                modifier = Modifier.width(44.dp).padding(vertical = 1.dp),
                thickness = 1.5.dp,
                color = color
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                item.den.forEach { FxNode(it, color) }
            }
        }
    }
}

private fun parseFx(source: String): List<Fx> {
    val out = ArrayList<Fx>()
    var i = 0

    fun readGroup(start: Int): Pair<String, Int> {
        if (start >= source.length) return "" to start
        if (source[start] == '{') {
            var depth = 1
            var j = start + 1
            while (j < source.length && depth > 0) {
                when (source[j]) {
                    '{' -> depth++
                    '}' -> depth--
                }
                if (depth > 0) j++
            }
            return source.substring(start + 1, j) to (j + 1).coerceAtMost(source.length)
        }
        return source[start].toString() to start + 1
    }

    val buffer = StringBuilder()
    fun flush() {
        if (buffer.isEmpty()) return
        out.add(Fx.Txt(buffer.toString(), italic = true))
        buffer.clear()
    }

    while (i < source.length) {
        val c = source[i]
        when {
            source.startsWith("\\frac", i) -> {
                flush()
                val (num, next1) = readGroup(i + 5)
                val (den, next2) = readGroup(next1)
                out.add(Fx.Frac(parseFx(num), parseFx(den)))
                i = next2
            }

            source.startsWith("\\text", i) -> {
                val (group, next) = readGroup(i + 5)
                out.add(Fx.Txt(group, italic = false))
                i = next
            }

            source.startsWith("\\quad", i) -> {
                buffer.append("  ")
                i += 5
            }

            c == '_' || c == '^' -> {
                val (group, next) = readGroup(i + 1)
                out.add(Fx.Txt(group, italic = true, sub = c == '_', sup = c == '^'))
                i = next
            }

            c == '\\' -> {
                val cmd = source.substring(i + 1).takeWhile { it.isLetter() }
                buffer.append(
                    when (cmd) {
                        "alpha" -> "α"
                        "beta" -> "β"
                        "gamma" -> "γ"
                        "delta" -> "δ"
                        "theta" -> "θ"
                        "lambda" -> "λ"
                        "mu" -> "μ"
                        "pi" -> "π"
                        "sigma" -> "σ"
                        "omega" -> "ω"
                        "Delta" -> "Δ"
                        "Omega" -> "Ω"
                        "times" -> "×"
                        "cdot" -> "·"
                        "pm" -> "±"
                        "to", "rightarrow" -> "→"
                        "sin" -> "sin "
                        "cos" -> "cos "
                        "tan" -> "tan "
                        "sqrt" -> "√"
                        else -> cmd
                    }
                )
                i += 1 + cmd.length
            }

            c == '{' -> {
                val (group, next) = readGroup(i)
                buffer.append(group)
                i = next
            }

            else -> {
                buffer.append(c)
                i++
            }
        }
    }
    flush()
    return out
}

/* ---------------- 函数图像 ---------------- */

/**
 * 绘图块：y=f(x) / 参数方程 / 极坐标 / 隐函数，四种输入都从 payload 里解析（见 PlotModel）。
 * 网格、刻度、轴箭头与拖动缩放的手势保持不变。
 */
@Composable
fun NativePlot(
    payload: String,
    color: Color,
    modifier: Modifier = Modifier,
    curveColor: Color = MaterialTheme.colorScheme.primary
) {
    // 解析 + 采样只做一次：隐函数要跑 200×200 网格，绝不能每帧重算
    val curves = remember(payload) { PlotModel.parse(payload) }

    // 视图状态：中心点 + 跨度（拖动平移、双指缩放）
    var centerX by remember { mutableFloatStateOf(0f) }
    var spanX by remember { mutableFloatStateOf(12f) }
    var centerY by remember { mutableFloatStateOf(0f) }
    var spanY by remember { mutableFloatStateOf(8f) }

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
                    modifier = Modifier.clickable {
                        centerX = 0f
                        spanX = 12f
                        centerY = 0f
                        spanY = 8f
                    }
                )
            }
        }

        Canvas(
            Modifier
                .fillMaxWidth()
                .height(240.dp)
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        spanX = (spanX / zoom).coerceIn(0.5f, 200f)
                        spanY = (spanY / zoom).coerceIn(0.5f, 200f)
                        centerX -= pan.x / size.width * spanX
                        centerY += pan.y / size.height * spanY
                    }
                }
        ) {
            if (curves.isEmpty()) return@Canvas
            val w = size.width
            val h = size.height
            val pad = 34f
            val plotW = w - pad * 2
            val plotH = h - pad * 2

            val xMin = centerX - spanX / 2f
            val xMax = centerX + spanX / 2f
            val yMin = centerY - spanY / 2f
            val yMax = centerY + spanY / 2f

            fun px(x: Float) = pad + (x - xMin) / (xMax - xMin) * plotW
            fun py(y: Float) = pad + (1f - (y - yMin) / (yMax - yMin)) * plotH

            // 网格 + 刻度数字
            val tickPaint = android.graphics.Paint().apply {
                this.color = color.copy(alpha = 0.55f).toArgb()
                textSize = 24f
                isAntiAlias = true
            }
            val stepX = spanX / 6f
            val stepY = spanY / 6f
            for (k in 0..6) {
                val gx = xMin + stepX * k
                val gxPix = px(gx)
                drawLine(color.copy(alpha = 0.07f), Offset(gxPix, pad), Offset(gxPix, pad + plotH), 1f)
                drawContext.canvas.nativeCanvas.drawText(
                    formatTick(gx),
                    gxPix - 12f,
                    (pad + plotH + 24f),
                    tickPaint
                )

                val gy = yMin + stepY * k
                val gyPix = py(gy)
                drawLine(color.copy(alpha = 0.07f), Offset(pad, gyPix), Offset(pad + plotW, gyPix), 1f)
                drawContext.canvas.nativeCanvas.drawText(
                    formatTick(gy),
                    pad - 32f,
                    gyPix + 8f,
                    tickPaint
                )
            }

            // 坐标轴（明显更粗 + 箭头）
            val axisY = if (yMin <= 0f && yMax >= 0f) py(0f) else pad + plotH
            val axisX = if (xMin <= 0f && xMax >= 0f) px(0f) else pad

            drawLine(color.copy(alpha = 0.75f), Offset(pad, axisY), Offset(pad + plotW + 6f, axisY), 2.4f, StrokeCap.Round)
            drawLine(color.copy(alpha = 0.75f), Offset(axisX, pad + plotH), Offset(axisX, pad - 6f), 2.4f, StrokeCap.Round)
            // 箭头
            drawLine(color.copy(alpha = 0.75f), Offset(pad + plotW + 6f, axisY), Offset(pad + plotW - 2f, axisY - 5f), 2.4f)
            drawLine(color.copy(alpha = 0.75f), Offset(pad + plotW + 6f, axisY), Offset(pad + plotW - 2f, axisY + 5f), 2.4f)
            drawLine(color.copy(alpha = 0.75f), Offset(axisX, pad - 6f), Offset(axisX - 5f, pad + 2f), 2.4f)
            drawLine(color.copy(alpha = 0.75f), Offset(axisX, pad - 6f), Offset(axisX + 5f, pad + 2f), 2.4f)

            // 曲线：函数逐帧按可视区间采样，参数/极坐标/隐函数直接用预算好的点
            curves.forEachIndexed { index, curve ->
                val tint = if (index == 0) {
                    curveColor
                } else {
                    listOf(Color(0xFFE53935), Color(0xFF1E88E5), Color(0xFF43A047))[index % 3]
                }
                when (curve) {
                    is PlotCurve.Fn -> {
                        var prev: Offset? = null
                        for (k in 0..400) {
                            val x = xMin + (xMax - xMin) * k / 400
                            val y = curve.fn(x)
                            if (y.isNaN() || y.isInfinite() || abs(y) > 1e5f) {
                                prev = null
                                continue
                            }
                            val cur = Offset(px(x), py(y))
                            prev?.let { drawLine(tint, it, cur, 3.2f, StrokeCap.Round) }
                            prev = cur
                        }
                    }

                    is PlotCurve.Polyline -> {
                        var prev: Offset? = null
                        for (k in curve.xs.indices) {
                            val x = curve.xs[k]
                            val y = curve.ys[k]
                            if (x.isNaN() || y.isNaN() || x.isInfinite() || y.isInfinite()) {
                                prev = null
                                continue
                            }
                            val cur = Offset(px(x), py(y))
                            prev?.let { drawLine(tint, it, cur, 3.2f, StrokeCap.Round) }
                            prev = cur
                        }
                    }

                    is PlotCurve.Iso -> {
                        var k = 0
                        while (k + 3 < curve.segments.size) {
                            drawLine(
                                tint,
                                Offset(px(curve.segments[k]), py(curve.segments[k + 1])),
                                Offset(px(curve.segments[k + 2]), py(curve.segments[k + 3])),
                                2.6f,
                                StrokeCap.Round
                            )
                            k += 4
                        }
                    }
                }
            }

            // 轴标
            val paint = android.graphics.Paint().apply {
                this.color = color.copy(alpha = 0.65f).toArgb()
                textSize = 26f
                isAntiAlias = true
            }
            drawContext.canvas.nativeCanvas.drawText("x", pad + plotW + 10f, axisY + 22f, paint)
            drawContext.canvas.nativeCanvas.drawText("y", axisX - 26f, pad - 8f, paint)
        }
    }
}

private fun formatTick(value: Float): String {
    val rounded = Math.round(value * 10f) / 10f
    return if (abs(rounded - rounded.toInt()) < 0.05f) rounded.toInt().toString() else rounded.toString()
}

/* ---------------- 受力示意图 ---------------- */

@Composable
fun NativeForceDiagram(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.fillMaxWidth().height(220.dp)) {
        val w = size.width
        val h = size.height
        val p0 = Offset(w * 0.08f, h * 0.86f)
        val p1 = Offset(w * 0.88f, h * 0.86f)
        val p2 = Offset(w * 0.88f, h * 0.30f)

        val incline = Path().apply {
            moveTo(p0.x, p0.y)
            lineTo(p1.x, p1.y)
            lineTo(p2.x, p2.y)
            close()
        }
        drawPath(incline, color.copy(alpha = 0.08f))
        drawPath(incline, color.copy(alpha = 0.35f), style = Stroke(width = 1.5f))

        // 物块放在斜面中段，方向完全由斜面几何决定
        val t = 0.45f
        val cx = p0.x + (p2.x - p0.x) * t
        val cy = p0.y + (p2.y - p0.y) * t
        val angle = Math.atan2((p2.y - p0.y).toDouble(), (p2.x - p0.x).toDouble())
        val deg = Math.toDegrees(angle).toFloat()

        val upSlope = run {
            val dx = p2.x - p0.x
            val dy = p2.y - p0.y
            val len = sqrt(dx * dx + dy * dy).coerceAtLeast(1f)
            Offset(dx / len, dy / len)
        }
        // 斜面外法线（指向左上方）
        val normal = Offset(-upSlope.y, -(-upSlope.x)).let { Offset(upSlope.y, -upSlope.x) }

        rotate(degrees = deg, pivot = Offset(cx, cy)) {
            drawRect(
                color = color.copy(alpha = 0.14f),
                topLeft = Offset(cx - 20f, cy - 20f),
                size = Size(40f, 40f)
            )
            drawRect(
                color = color.copy(alpha = 0.85f),
                topLeft = Offset(cx - 20f, cy - 20f),
                size = Size(40f, 40f),
                style = Stroke(width = 2f)
            )
        }

        fun arrow(from: Offset, to: Offset, tint: Color, label: String) {
            drawLine(tint, from, to, 3.4f, StrokeCap.Round)
            val dir = Offset(to.x - from.x, to.y - from.y)
            val len = sqrt(dir.x * dir.x + dir.y * dir.y).coerceAtLeast(1f)
            val ux = dir.x / len
            val uy = dir.y / len
            val head = 14f
            drawLine(tint, to, Offset(to.x - ux * head - uy * head * 0.6f, to.y - uy * head + ux * head * 0.6f), 3.4f)
            drawLine(tint, to, Offset(to.x - ux * head + uy * head * 0.6f, to.y - uy * head - ux * head * 0.6f), 3.4f)
            val paint = android.graphics.Paint().apply {
                this.color = tint.toArgb()
                textSize = 36f
                isAntiAlias = true
                isFakeBoldText = true
            }
            drawContext.canvas.nativeCanvas.drawText(label, to.x + 10f, to.y + 12f, paint)
        }

        val center = Offset(cx, cy)
        val gravityLen = h * 0.34f
        val normalLen = h * 0.30f
        val frictionLen = h * 0.24f

        arrow(center, Offset(cx, cy + gravityLen), Color(0xFFE53935), "G")
        arrow(
            center,
            Offset(cx + normal.x * normalLen, cy + normal.y * normalLen),
            Color(0xFF1E88E5),
            "N"
        )
        // 摩擦力沿斜面（上坡方向，阻止下滑）
        arrow(
            center,
            Offset(cx + upSlope.x * frictionLen, cy + upSlope.y * frictionLen),
            Color(0xFF43A047),
            "f"
        )
    }
}

/* ---------------- 分子式 ---------------- */
@Composable
fun NativeMolecule(smiles: String, color: Color, modifier: Modifier = Modifier) {
    val atoms = parseSmilesAtoms(smiles)
    val atomFill = MaterialTheme.colorScheme.surfaceContainerLowest
    val isRing = smiles.count { it.isDigit() } >= 2 || Regex("c[0-9]").containsMatchIn(smiles.lowercase())

    var is3d by remember { mutableStateOf(false) }
    var yaw by remember { mutableFloatStateOf(0.6f) }

    Column(modifier = modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (is3d) {
                Text(
                    text = "左右拖动可旋转",
                    style = MaterialTheme.typography.labelSmall,
                    color = color.copy(alpha = 0.45f)
                )
                Spacer(Modifier.width(8.dp))
            }
            Box(
                modifier = Modifier
                    .background(color.copy(alpha = 0.08f), RoundedCornerShape(8.dp))
                    .clickable { is3d = !is3d }
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            ) {
                Text(
                    text = if (is3d) "切换 2D" else "切换 3D",
                    style = MaterialTheme.typography.labelSmall,
                    color = color.copy(alpha = 0.75f)
                )
            }
        }

        Canvas(
            Modifier
                .fillMaxWidth()
                .height(200.dp)
                .then(
                    if (is3d) {
                        Modifier.pointerInput(Unit) {
                            detectDragGestures { change, drag ->
                                change.consume()
                                yaw += drag.x / 160f
                            }
                        }
                    } else {
                        Modifier
                    }
                )
        ) {
            if (atoms.isEmpty()) return@Canvas
            val w = size.width
            val h = size.height
            val cx = w / 2f
            val cy = h / 2f
            val bond = color.copy(alpha = 0.9f)

            // 原子坐标（3D 时带 z 分量）
            data class P3(val x: Float, val y: Float, val z: Float)
            val points = ArrayList<P3>()

            if (isRing) {
                val r = minOf(w, h) * 0.30f
                for (i in 0 until minOf(6, atoms.size)) {
                    // 苯环标准角度：30°、90°、…
                    val a = Math.toRadians(30.0 + 60.0 * i)
                    points.add(P3((r * cos(a)).toFloat(), (r * sin(a)).toFloat(), 0f))
                }
                if (atoms.size > 6) {
                    val a = Math.toRadians(30.0)
                    val base = points[0]
                    points.add(P3(base.x - (r * 0.9f * cos(a)).toFloat(), base.y - (r * 0.9f * sin(a)).toFloat(), 0f))
                }
            } else {
                val bondLen = minOf(w / (atoms.size + 1f), 78f).coerceAtLeast(46f)
                val angle = Math.toRadians(30.0)
                var x = -(atoms.size - 1) * bondLen * cos(angle) / 2.0
                for (i in atoms.indices) {
                    val y = if (i % 2 == 0) -bondLen * sin(angle) / 2.0 else bondLen * sin(angle) / 2.0
                    val z = if (i % 2 == 0) -18f else 18f
                    points.add(P3(x.toFloat(), y.toFloat(), if (is3d) z else 0f))
                    x += bondLen * cos(angle)
                }
            }

            val cosY = cos(yaw)
            val sinY = sin(yaw)
            fun project(p: P3): Offset {
                return if (is3d) {
                    val rx = p.x * cosY - p.z * sinY
                    val rz = p.x * sinY + p.z * cosY
                    val depth = 1f + rz / (w.coerceAtLeast(1f) * 2.5f)
                    Offset(cx + rx * depth, cy + p.y * depth)
                } else {
                    Offset(cx + p.x, cy + p.y)
                }
            }

            val projected = points.map { project(it) }

            for (i in 0 until projected.size - 1) {
                drawLine(bond, projected[i], projected[i + 1], 2.8f, StrokeCap.Round)
            }
            if (isRing && projected.size >= 6) {
                drawLine(bond, projected[5], projected[0], 2.8f, StrokeCap.Round)
            }

            val paint = android.graphics.Paint().apply {
                this.color = color.toArgb()
                textSize = 32f
                isAntiAlias = true
                textAlign = android.graphics.Paint.Align.CENTER
                isFakeBoldText = true
            }
            atoms.forEachIndexed { i, atom ->
                val p = projected.getOrNull(i) ?: return@forEachIndexed
                drawCircle(atomFill, radius = 19f, center = p)
                drawCircle(color.copy(alpha = 0.5f), radius = 19f, center = p, style = Stroke(width = 1.6f))
                drawContext.canvas.nativeCanvas.drawText(atom, p.x, p.y + 11f, paint)
            }
        }

        Text(
            text = smiles,
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
            color = color.copy(alpha = 0.55f)
        )
    }
}

private fun parseSmilesAtoms(smiles: String): List<String> {
    val clean = smiles.trim()
    if (clean.isEmpty()) return emptyList()
    val out = ArrayList<String>()
    var i = 0
    while (i < clean.length) {
        val c = clean[i]
        when {
            c == '[' -> {
                val end = clean.indexOf(']', i)
                if (end < 0) break
                out.add(clean.substring(i + 1, end).trimStart('@'))
                i = end + 1
            }

            c.isUpperCase() -> {
                var atom = c.toString()
                if (i + 1 < clean.length && clean[i + 1].isLowerCase()) {
                    atom += clean[i + 1]
                    i++
                }
                out.add(atom)
                i++
            }

            else -> i++
        }
    }
    return out
}

