package ai.shuyan.studygo.ui.render

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.unit.dp
import kotlin.math.sqrt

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
