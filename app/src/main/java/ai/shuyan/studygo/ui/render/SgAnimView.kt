package ai.shuyan.studygo.ui.render

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import ai.shuyan.studygo.core.motion.SgMotion
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 原生动画块（替代已被证伪的 HTML 动画）。payload 允许三种写法：
 *   围栏里直接写模板名      parabola / shm / decompose
 *   键值形式                k=shm、kind=decompose、template=parabola
 *   JSON                    {"template":"decompose"}
 */
@Composable
fun SgAnimView(payload: String, color: Color, modifier: Modifier = Modifier) {
    val template = remember(payload) { parseTemplate(payload) }
    Column(modifier = modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Text(
            text = CAPTIONS[template] ?: "原生动画",
            style = MaterialTheme.typography.labelSmall,
            color = color.copy(alpha = 0.55f),
            modifier = Modifier.padding(start = 4.dp, bottom = 2.dp)
        )
        when (template) {
            "parabola" -> AnimCanvas { progress -> drawParabola(color, progress) }
            "shm" -> AnimCanvas { progress -> drawShm(color, progress) }
            "decompose" -> AnimCanvas { progress -> drawDecompose(color, progress) }
            else -> Text(
                text = "未知动画模板：" + payload.trim() + "（可用 parabola / shm / decompose）",
                style = MaterialTheme.typography.bodySmall,
                color = color.copy(alpha = 0.7f),
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 10.dp)
            )
        }
    }
}

/** 循环播放的进度 0→1：物理时间轴用匀速推进，周期取 SgMotion 的呼吸节律放大。 */
@Composable
private fun AnimCanvas(draw: DrawScope.(Float) -> Unit) {
    val transition = rememberInfiniteTransition(label = "sg-anim")
    val progress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = CYCLE_MS, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "sg-anim-progress"
    )
    Canvas(Modifier.fillMaxWidth().height(220.dp)) { draw(progress) }
}

/* ---------------- 模板一：平抛 ---------------- */

/** 平抛：水平匀速 + 竖直自由落体，落地时间只由高度决定。 */
private fun DrawScope.drawParabola(color: Color, progress: Float) {
    val w = size.width
    val h = size.height
    val v0 = 6f
    val gravity = 10f
    val height = 6f
    val fall = sqrt(2f * height / gravity)
    val reach = v0 * fall

    val launchX = w * 0.12f
    val launchY = h * 0.16f
    val groundY = h * 0.86f
    val scaleX = (w * 0.78f) / reach
    val scaleY = (groundY - launchY) / height

    fun px(x: Float) = launchX + x * scaleX
    fun py(y: Float) = groundY - y * scaleY
    fun bodyX(t: Float) = v0 * t
    fun bodyY(t: Float) = height - 0.5f * gravity * t * t

    val paint = textPaint(color, size.minDimension * 0.055f)

    drawLine(color.copy(alpha = 0.3f), Offset(0f, groundY), Offset(w, groundY), 2f)
    drawLine(
        color.copy(alpha = 0.2f),
        Offset(launchX, groundY),
        Offset(launchX, launchY - h * 0.04f),
        1.5f,
        StrokeCap.Round,
        pathEffect = PathEffect.dashPathEffect(floatArrayOf(7f, 7f), 0f)
    )

    // 完整轨迹的淡影 + 画到当前进度的实线
    val steps = 40
    val guide = Path()
    for (k in 0..steps) {
        val t = fall * k / steps
        val point = Offset(px(bodyX(t)), py(bodyY(t)))
        if (k == 0) guide.moveTo(point.x, point.y) else guide.lineTo(point.x, point.y)
    }
    drawPath(guide, color.copy(alpha = 0.12f), style = Stroke(width = 1.6f))

    val trail = Path()
    for (k in 0..steps) {
        val t = fall * progress * k / steps
        val point = Offset(px(bodyX(t)), py(bodyY(t)))
        if (k == 0) trail.moveTo(point.x, point.y) else trail.lineTo(point.x, point.y)
    }
    drawPath(trail, color.copy(alpha = 0.5f), style = Stroke(width = 2.4f, cap = StrokeCap.Round))

    val t = fall * progress
    val ball = Offset(px(bodyX(t)), py(bodyY(t)))
    drawCircle(color.copy(alpha = 0.2f), radius = 13f, center = ball)
    drawCircle(color, radius = 7f, center = ball)

    drawLine(color.copy(alpha = 0.75f), Offset(launchX, launchY), Offset(launchX + 46f, launchY), 2.4f, StrokeCap.Round)
    drawContext.canvas.nativeCanvas.drawText("v0", launchX + 54f, launchY + 6f, paint)
    drawContext.canvas.nativeCanvas.drawText(
        "水平匀速 + 竖直自由落体",
        launchX,
        groundY + size.minDimension * 0.095f,
        paint
    )
}

/* ---------------- 模板二：简谐振动 ---------------- */

/** 弹簧振子：位移 x = A·cos(ωt)，速度与位移反相（高一力学范围内）。 */
private fun DrawScope.drawShm(color: Color, progress: Float) {
    val w = size.width
    val h = size.height
    val wallX = w * 0.1f
    val centerY = h * 0.5f
    val restX = w * 0.56f
    val amplitude = w * 0.18f
    val blockW = 46f
    val blockH = 36f
    val phase = progress * 2f * Math.PI.toFloat()
    val blockCenterX = restX + amplitude * cos(phase)

    drawLine(
        color.copy(alpha = 0.55f),
        Offset(wallX, centerY - h * 0.2f),
        Offset(wallX, centerY + h * 0.2f),
        5f,
        StrokeCap.Round
    )

    // 弹簧：圈数固定，长度随物块位置变化
    val springEnd = blockCenterX - blockW / 2f
    val steps = 18
    val wave = h * 0.055f
    val spring = Path()
    spring.moveTo(wallX, centerY)
    for (i in 1..steps) {
        val ratio = i.toFloat() / (steps + 1)
        val x = wallX + (springEnd - wallX) * ratio
        val y = centerY + if (i % 2 == 1) -wave else wave
        spring.lineTo(x, y)
    }
    spring.lineTo(springEnd, centerY)
    drawPath(spring, color.copy(alpha = 0.65f), style = Stroke(width = 2.4f, cap = StrokeCap.Round))

    drawLine(
        color.copy(alpha = 0.3f),
        Offset(restX, centerY - h * 0.24f),
        Offset(restX, centerY + h * 0.24f),
        1.5f,
        StrokeCap.Round,
        pathEffect = PathEffect.dashPathEffect(floatArrayOf(7f, 7f), 0f)
    )

    val topLeft = Offset(blockCenterX - blockW / 2f, centerY - blockH / 2f)
    val boxSize = Size(blockW, blockH)
    drawRoundRect(color.copy(alpha = 0.16f), topLeft, boxSize, CornerRadius(7f))
    drawRoundRect(color.copy(alpha = 0.85f), topLeft, boxSize, CornerRadius(7f), style = Stroke(width = 2f))

    // 速度方向：v ∝ -sin(ωt)
    val velocity = -sin(phase)
    if (abs(velocity) > 0.05f) {
        val length = 34f * abs(velocity) + 8f
        val from = Offset(blockCenterX, centerY - blockH / 2f - 14f)
        val to = Offset(blockCenterX + if (velocity > 0) length else -length, from.y)
        drawLine(color.copy(alpha = 0.7f), from, to, 2.4f, StrokeCap.Round)
        val wing = if (velocity > 0) 9f else -9f
        drawLine(color.copy(alpha = 0.7f), to, Offset(to.x - wing, to.y - 5f), 2.4f, StrokeCap.Round)
        drawLine(color.copy(alpha = 0.7f), to, Offset(to.x - wing, to.y + 5f), 2.4f, StrokeCap.Round)
    }

    val paint = textPaint(color, size.minDimension * 0.055f)
    drawContext.canvas.nativeCanvas.drawText("平衡位置", restX - 26f, centerY + h * 0.30f, paint)
    drawContext.canvas.nativeCanvas.drawText("v", blockCenterX + 6f, centerY - blockH / 2f - 24f, paint)
    drawContext.canvas.nativeCanvas.drawText("x = A cos(wt)", wallX, centerY - h * 0.32f, paint)
}

/* ---------------- 模板三：斜面上的力正交分解 ---------------- */

/** 斜面受力：G 先分解成沿斜面的 G1 与垂直斜面的 G2，N 由斜面法线给出。 */
private fun DrawScope.drawDecompose(color: Color, progress: Float) {
    val w = size.width
    val h = size.height
    val p0 = Offset(w * 0.10f, h * 0.80f)
    val p1 = Offset(w * 0.88f, h * 0.80f)
    val p2 = Offset(w * 0.88f, h * 0.28f)

    val incline = Path().apply {
        moveTo(p0.x, p0.y)
        lineTo(p1.x, p1.y)
        lineTo(p2.x, p2.y)
        close()
    }
    drawPath(incline, color.copy(alpha = 0.08f))
    drawPath(incline, color.copy(alpha = 0.32f), style = Stroke(width = 1.6f))

    val along = 0.42f
    val cx = p0.x + (p2.x - p0.x) * along
    val cy = p0.y + (p2.y - p0.y) * along
    val slopeDx = p2.x - p0.x
    val slopeDy = p2.y - p0.y
    val slopeLen = sqrt(slopeDx * slopeDx + slopeDy * slopeDy).coerceAtLeast(1f)
    val upSlope = Offset(slopeDx / slopeLen, slopeDy / slopeLen)
    val normal = Offset(upSlope.y, -upSlope.x)
    val degrees = Math.toDegrees(Math.atan2(slopeDy.toDouble(), slopeDx.toDouble())).toFloat()

    rotate(degrees = degrees, pivot = Offset(cx, cy)) {
        drawRect(color.copy(alpha = 0.16f), Offset(cx - 21f, cy - 21f), Size(42f, 42f))
        drawRect(
            color.copy(alpha = 0.85f),
            Offset(cx - 21f, cy - 21f),
            Size(42f, 42f),
            style = Stroke(width = 2f)
        )
    }

    fun stage(start: Float): Float = ((progress - start) / 0.16f).coerceIn(0f, 1f)

    val paint = textPaint(color, size.minDimension * 0.055f)
    val center = Offset(cx, cy)
    val gravity = h * 0.30f
    val support = h * 0.26f
    val parallel = h * 0.24f
    val perpendicular = h * 0.20f

    val gravityStage = stage(0.02f)
    val normalStage = stage(0.22f)
    val parallelStage = stage(0.42f)
    val perpendicularStage = stage(0.62f)

    arrow(center, Offset(cx, cy + gravity * gravityStage), Color(0xFFE53935), "G", gravityStage, paint)
    arrow(
        center,
        Offset(cx + normal.x * support * normalStage, cy + normal.y * support * normalStage),
        Color(0xFF1E88E5),
        "N",
        normalStage,
        paint
    )
    arrow(
        center,
        Offset(cx - upSlope.x * parallel * parallelStage, cy - upSlope.y * parallel * parallelStage),
        Color(0xFF43A047),
        "G1",
        parallelStage,
        paint
    )
    arrow(
        center,
        Offset(
            cx - normal.x * perpendicular * perpendicularStage,
            cy - normal.y * perpendicular * perpendicularStage
        ),
        Color(0xFFFB8C00),
        "G2",
        perpendicularStage,
        paint
    )

    drawContext.canvas.nativeCanvas.drawText("G1 = G sin(theta)   G2 = G cos(theta)", w * 0.10f, h * 0.95f, paint)
}

/* ---------------- 小工具 ---------------- */

/** 一个循环的时长（毫秒）：沿用 SgMotion 的呼吸节律放大三倍，避免各块节奏打架。 */
private val CYCLE_MS = SgMotion.BREATH * 3

private val CAPTIONS = mapOf(
    "parabola" to "平抛运动",
    "shm" to "简谐振动（弹簧振子）",
    "decompose" to "斜面上的力正交分解"
)

private fun textPaint(color: Color, textSize: Float): android.graphics.Paint =
    android.graphics.Paint().apply {
        isAntiAlias = true
        this.textSize = textSize
        this.color = color.copy(alpha = 0.75f).toArgb()
    }

private fun DrawScope.arrow(
    from: Offset,
    to: Offset,
    tint: Color,
    label: String?,
    alpha: Float,
    paint: android.graphics.Paint
) {
    if (alpha <= 0.02f) return
    val tinted = tint.copy(alpha = alpha)
    drawLine(tinted, from, to, 3.2f, StrokeCap.Round)
    val dx = to.x - from.x
    val dy = to.y - from.y
    val length = sqrt(dx * dx + dy * dy).coerceAtLeast(1f)
    val ux = dx / length
    val uy = dy / length
    val head = 13f
    drawLine(
        tinted,
        to,
        Offset(to.x - ux * head - uy * head * 0.55f, to.y - uy * head + ux * head * 0.55f),
        3.2f,
        StrokeCap.Round
    )
    drawLine(
        tinted,
        to,
        Offset(to.x - ux * head + uy * head * 0.55f, to.y - uy * head - ux * head * 0.55f),
        3.2f,
        StrokeCap.Round
    )
    if (label != null) {
        paint.color = tint.copy(alpha = alpha).toArgb()
        drawContext.canvas.nativeCanvas.drawText(label, to.x + 8f, to.y + 10f, paint)
    }
}

private fun parseTemplate(payload: String): String {
    val raw = payload.trim()
    if (raw.isEmpty()) return "parabola"

    val fromJson = runCatching {
        val obj = org.json.JSONObject(raw)
        listOf("template", "kind", "type", "anim", "k", "name")
            .firstNotNullOfOrNull { key -> obj.optString(key).takeIf { it.isNotBlank() } }
    }.getOrNull()
    if (fromJson != null) return normalizeTemplate(fromJson)

    val match = Regex(
        """(?:^|[\s,;{])(?:k|kind|template|type|anim)\s*[=:]\s*([A-Za-z0-9_-]+)""",
        RegexOption.IGNORE_CASE
    ).find(raw)
    if (match != null) return normalizeTemplate(match.groupValues[1])

    return normalizeTemplate(raw.substringBefore(',').substringBefore(';'))
}

private fun normalizeTemplate(value: String): String {
    return when (val key = value.trim().lowercase()) {
        "parabola", "projectile", "throw", "平抛", "抛体" -> "parabola"
        "shm", "spring", "oscillate", "简谐", "弹簧" -> "shm"
        "decompose", "resolve", "force", "分解", "受力分解" -> "decompose"
        else -> key
    }
}
