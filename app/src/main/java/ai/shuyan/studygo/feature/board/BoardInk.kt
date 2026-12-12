package ai.shuyan.studygo.feature.board

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.shuyan.studygo.core.motion.SgMotion
import ai.shuyan.studygo.data.lesson.BoardOp
import ai.shuyan.studygo.ui.render.SgBlockView
import ai.shuyan.studygo.ui.theme.LocalBoardColors
import ai.shuyan.studygo.ui.theme.LocalSgBoardFont
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * 板书视觉参数。字号层级 / 行距 / 段距 / 荧光笔覆盖区间照 aha-tutor 的
 * src/ui/styles.js:438-493（.aha-boardTitle / .aha-op / .aha-op-h / .aha-colBody / .aha-op mark）。
 *
 * 字族：手写体打包在 res/font/sg_board_handwriting.ttf（马善政毛笔楷书 Ma Shan Zheng，OFL），
 * 由 LocalSgBoardFont 提供；字体缺失自动退 Serif，见 ui/theme/SgFonts.kt。
 *
 * 行高统一按中文 1.6 倍（原来是 aha 的 1.35~1.4 倍，中文密集字形看着挤）。
 */
internal object BoardVisual {

    /** 板面标题：28px，行高 28×1.6=45px 加粗。 */
    val title = TextStyle(fontSize = 28.sp, lineHeight = 45.sp, fontWeight = FontWeight.Bold)

    /** 小标题：23px，行高 23×1.6≈37px 加粗。 */
    val heading = TextStyle(fontSize = 23.sp, lineHeight = 37.sp, fontWeight = FontWeight.Bold)

    /** 正文/列表/荧光笔：19px，行高 19×1.6≈30px。 */
    val body = TextStyle(fontSize = 19.sp, lineHeight = 30.sp)

    /** 图注：15px，行高 15×1.6=24px。 */
    val caption = TextStyle(fontSize = 15.sp, lineHeight = 24.sp)

    /** 段与段之间 12px（styles.js:442 .aha-colBody gap）。 */
    val OP_GAP = 12.dp

    /** 荧光笔只压文字下半截：行高的 60% 到 92%（styles.js:451 .aha-op-h span 的渐变）。 */
    const val MARKER_TOP = 0.60f
    const val MARKER_BOTTOM = 0.92f

    /** 荧光笔左右各溢出一丁点，像笔尖扫出去。 */
    val MARKER_BLEED = 3.dp

    /** 底色半透明：浅板 0.62、深板 0.45（styles.js:433/437 的 --marker）。 */
    const val MARKER_ALPHA_LIGHT = 0.62f
    const val MARKER_ALPHA_DARK = 0.45f

    /**
     * 粉笔不是印刷体：给字加一层很淡的晕，配 ChalkDust 的颗粒感。
     * 字族统一在这里补（[LocalSgBoardFont]），所以板书各处只要用 chalkStyle 就自带手写体，
     * 不用每个调用点自己写 FontFamily —— 主题里缺字体时自动退 Serif。
     */
    @Composable
    fun chalkStyle(base: TextStyle, color: Color): TextStyle = base.copy(
        fontFamily = LocalSgBoardFont.current,
        shadow = Shadow(color = color.copy(alpha = 0.26f), offset = Offset(0.6f, 0.6f), blurRadius = 2f)
    )
}

/** 板书单个动作的渲染：两种进度——[OpReveal.chars] 是逐字写到哪，[OpReveal.stroke] 是强调笔画画到几成。 */
@Composable
internal fun BoardOpView(op: BoardOp, reveal: OpReveal, darkTheme: Boolean, modifier: Modifier = Modifier) {
    val board = LocalBoardColors.current
    val markerAlpha = if (darkTheme) BoardVisual.MARKER_ALPHA_DARK else BoardVisual.MARKER_ALPHA_LIGHT
    val typed = op.text.take(reveal.chars.coerceIn(0, op.text.length))
    val cursor = reveal.cursor

    when (op.t) {
        BoardOp.TYPE_FORMULA -> FormulaBlock(
            payload = op.text,
            progress = if (op.text.isEmpty()) 1f else reveal.chars.toFloat() / op.text.length,
            darkTheme = darkTheme,
            modifier = modifier
        )

        BoardOp.TYPE_MOL, BoardOp.TYPE_PLOT, BoardOp.TYPE_FBD, BoardOp.TYPE_ANIM,
        BoardOp.TYPE_MERMAID, BoardOp.TYPE_FLOW -> FigureBlock(
            kind = op.t,
            payload = op.text,
            darkTheme = darkTheme,
            modifier = modifier
        )

        // 标题/小标题自带一条荧光笔底色（styles.js:440/451），随字一起长
        BoardOp.TYPE_TITLE -> ChalkText(
            text = typed,
            style = BoardVisual.chalkStyle(BoardVisual.title, board.chalk),
            color = board.chalk,
            markerAlpha = markerAlpha,
            markerProgress = 1f,
            cursor = cursor,
            modifier = modifier
        )

        BoardOp.TYPE_HEADING -> ChalkText(
            text = typed,
            style = BoardVisual.chalkStyle(BoardVisual.heading, board.chalk),
            color = board.chalk,
            markerAlpha = markerAlpha,
            markerProgress = 1f,
            cursor = cursor,
            modifier = modifier
        )

        // 荧光笔强调：先把这句话写完，再用半高色带从左划到右
        BoardOp.TYPE_HIGHLIGHT -> ChalkText(
            text = typed,
            style = BoardVisual.chalkStyle(BoardVisual.body, board.chalk),
            color = board.chalk,
            markerAlpha = markerAlpha,
            markerProgress = reveal.stroke,
            cursor = cursor,
            modifier = modifier
        )

        BoardOp.TYPE_UNDERLINE -> Column(modifier.width(IntrinsicSize.Max)) {
            ChalkText(
                text = typed,
                style = BoardVisual.chalkStyle(BoardVisual.body, board.chalk),
                color = board.chalk,
                cursor = cursor
            )
            Canvas(Modifier.fillMaxWidth().height(3.dp)) {
                val p = reveal.stroke.coerceIn(0f, 1f)
                if (p <= 0f) return@Canvas
                clipRect(right = size.width * p) {
                    drawLine(
                        color = board.underline,
                        start = Offset(0f, size.height / 2f),
                        end = Offset(size.width, size.height / 2f),
                        strokeWidth = size.height,
                        cap = StrokeCap.Round
                    )
                }
            }
        }

        BoardOp.TYPE_WAVE -> Column(modifier.width(IntrinsicSize.Max)) {
            ChalkText(
                text = typed,
                style = BoardVisual.chalkStyle(BoardVisual.body, board.chalk),
                color = board.chalk,
                cursor = cursor
            )
            PenWaveLine(progress = reveal.stroke, color = board.underline, darkTheme = darkTheme)
        }

        BoardOp.TYPE_CIRCLE -> PenCircle(
            progress = reveal.stroke,
            color = board.underline,
            darkTheme = darkTheme,
            modifier = modifier
        ) {
            ChalkText(
                text = typed,
                style = BoardVisual.chalkStyle(BoardVisual.body, board.chalk),
                color = board.chalk,
                cursor = cursor
            )
        }

        BoardOp.TYPE_BULLET -> Row(modifier, verticalAlignment = Alignment.Top) {
            Box(
                Modifier
                    .padding(top = 12.dp)
                    .size(6.dp)
                    .background(board.accent, CircleShape)
            )
            Spacer(Modifier.width(10.dp))
            ChalkText(
                text = typed,
                style = BoardVisual.chalkStyle(BoardVisual.body, board.chalk),
                color = board.chalk,
                cursor = cursor
            )
        }

        else -> ChalkText(
            text = typed,
            style = BoardVisual.chalkStyle(BoardVisual.body, board.chalk),
            color = board.chalk,
            cursor = cursor,
            modifier = modifier
        )
    }
}

/**
 * 粉笔字：可选一条「荧光笔」底色带 + 书写光标。
 * 底色带按行画（一行一段，跨行不会连成一大块），纵向只压行高的 60%~92%，
 * 横向由 [markerProgress] 从左往右推——这就是「像真的用荧光笔划过去」。
 */
@Composable
private fun ChalkText(
    text: String,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    markerAlpha: Float = 0f,
    markerProgress: Float = 1f,
    cursor: Boolean = false
) {
    val board = LocalBoardColors.current
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val caretAlpha = if (!cursor) {
        0f
    } else {
        val transition = rememberInfiniteTransition(label = "caret")
        val alpha by transition.animateFloat(
            initialValue = 0.32f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(SgMotion.BREATH / 2, easing = SgMotion.Enter),
                repeatMode = RepeatMode.Reverse
            ),
            label = "caretAlpha"
        )
        alpha
    }

    Text(
        text = text,
        style = style,
        color = color,
        onTextLayout = { layout = it },
        modifier = modifier.drawWithContent {
            val measured = layout
            if (measured != null) {
                if (markerAlpha > 0f && markerProgress > 0f) {
                    val bleed = BoardVisual.MARKER_BLEED.toPx()
                    for (line in 0 until measured.lineCount) {
                        val top = measured.getLineTop(line)
                        val height = measured.getLineBottom(line) - top
                        if (height <= 0f) continue
                        val bandTop = top + height * BoardVisual.MARKER_TOP
                        val bandHeight = height * (BoardVisual.MARKER_BOTTOM - BoardVisual.MARKER_TOP)
                        val left = -bleed
                        val width = (measured.getLineRight(line) + bleed - left) * markerProgress.coerceIn(0f, 1f)
                        if (width <= 0f) continue
                        drawRoundRect(
                            color = board.highlight.copy(alpha = markerAlpha),
                            topLeft = Offset(left, bandTop),
                            size = Size(width, bandHeight),
                            cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
                        )
                    }
                }
                if (caretAlpha > 0f) {
                    val point = measured.getCursorRect(text.length.coerceAtLeast(0))
                    drawRoundRect(
                        color = color.copy(alpha = caretAlpha),
                        topLeft = Offset(point.left, point.top),
                        size = Size(2.dp.toPx(), point.height),
                        cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx())
                    )
                }
            }
            drawContent()
        }
    )
}

/** 公式块：按书写进度从左往右揭开（aha 用 clip-path 逐行揭，这里一行公式够用）。 */
@Composable
private fun FormulaBlock(payload: String, progress: Float, darkTheme: Boolean, modifier: Modifier = Modifier) {
    val board = LocalBoardColors.current
    val p = progress.coerceIn(0f, 1f)
    Box(
        modifier
            .fillMaxWidth()
            .drawWithContent {
                if (p >= 1f) {
                    drawContent()
                } else {
                    clipRect(right = size.width * p) { this@drawWithContent.drawContent() }
                }
            }
    ) {
        SgBlockView(
            kind = "formula",
            payload = payload,
            darkTheme = darkTheme,
            textColor = board.chalk,
            backgroundColor = board.surface
        )
    }
}

/** 图类 op：一次性出图（原生渲染器不逐笔画），用一次淡入代替 aha 的逐笔生长。 */
@Composable
private fun FigureBlock(kind: String, payload: String, darkTheme: Boolean, modifier: Modifier = Modifier) {
    val board = LocalBoardColors.current
    var shown by remember(kind, payload) { mutableStateOf(false) }
    LaunchedEffect(kind, payload) { shown = true }
    val fade by animateFloatAsState(
        targetValue = if (shown) 1f else 0f,
        animationSpec = tween(SgMotion.STANDARD, easing = SgMotion.Enter),
        label = "figureIn"
    )
    Box(modifier.fillMaxWidth().alpha(fade)) {
        SgBlockView(
            kind = kind,
            payload = payload,
            darkTheme = darkTheme,
            textColor = board.chalk,
            backgroundColor = board.surface
        )
    }
}

/**
 * 手绘波浪下划线：整条正弦状贝塞尔的路径先算好，再按进度裁出左边已经写出来的那段，
 * 看上去就是粉笔从左往右一笔画过去。
 */
@Composable
private fun PenWaveLine(progress: Float, color: Color, darkTheme: Boolean) {
    Canvas(Modifier.fillMaxWidth().height(12.dp)) {
        val p = progress.coerceIn(0f, 1f)
        val width = size.width
        if (p <= 0f || !width.isFinite() || width <= 0f) return@Canvas
        val midY = size.height / 2f
        val amp = size.height * 0.26f
        val halfWave = 7.dp.toPx()
        val path = Path().apply { moveTo(0f, midY) }
        var x = 0f
        var dir = -1f
        while (x < width) {
            val next = minOf(x + halfWave, width)
            val hump = next - x
            // 三次贝塞尔在 t=0.5 只到控制点高度的 3/4，所以控制点按 4/3 抬
            val lift = amp * 1.33f * dir
            path.cubicTo(x + hump / 3f, midY + lift, x + hump * 2f / 3f, midY + lift, next, midY)
            x = next
            dir = -dir
        }
        // 浅色纸面上同样的线宽看着更粗，收一点
        val stroke = (if (darkTheme) 2.4f else 1.9f).dp.toPx()
        clipRect(right = width * p) {
            drawPath(path, color = color, style = Stroke(width = stroke, cap = StrokeCap.Round))
        }
    }
}

/**
 * 手绘圈选：椭圆上取 14 个锚点，用固定 seed 的半径扰动让圈不那么规整，
 * 再用闭合 Catmull-Rom（转三次贝塞尔）连成闭环；按进度一段一段落笔，收笔略微过头。
 */
@Composable
private fun PenCircle(
    progress: Float,
    color: Color,
    darkTheme: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Box(modifier) {
        Canvas(Modifier.matchParentSize()) {
            val p = progress.coerceIn(0f, 1f)
            val width = size.width
            val height = size.height
            if (p <= 0f || !width.isFinite() || width <= 0f || height <= 0f) return@Canvas
            val inset = 5.dp.toPx()
            val radiusX = width / 2f - inset
            val radiusY = height / 2f - inset
            if (radiusX <= 0f || radiusY <= 0f) return@Canvas
            val centerX = width / 2f
            val centerY = height / 2f
            val n = 14
            val random = Random(7) // 固定 seed：同一句话每次重画形状一致
            val anchors = List(n) { i ->
                val angle = 2f * PI.toFloat() * i / n - PI.toFloat() / 2f
                val wobble = 0.94f + random.nextFloat() * 0.12f
                Offset(centerX + cos(angle) * radiusX * wobble, centerY + sin(angle) * radiusY * wobble)
            }
            val path = Path().apply { moveTo(anchors[0].x, anchors[0].y) }

            // 第 i 段 = anchors[i] → anchors[i+1] 的三次贝塞尔；t 小于 1 时只画前一段（收笔用）
            fun addSegment(i: Int, t: Float) {
                val prev = anchors[(i - 1 + n) % n]
                val start = anchors[i % n]
                val end = anchors[(i + 1) % n]
                val next = anchors[(i + 2) % n]
                val c1 = Offset(start.x + (end.x - prev.x) / 6f, start.y + (end.y - prev.y) / 6f)
                val c2 = Offset(end.x - (next.x - start.x) / 6f, end.y - (next.y - start.y) / 6f)
                if (t >= 1f) {
                    path.cubicTo(c1.x, c1.y, c2.x, c2.y, end.x, end.y)
                } else {
                    // De Casteljau 截取前 t 段，收笔不会变成一条直线
                    val a = lerpOffset(start, c1, t)
                    val b = lerpOffset(c1, c2, t)
                    val c = lerpOffset(c2, end, t)
                    val d = lerpOffset(a, b, t)
                    val e = lerpOffset(b, c, t)
                    val tip = lerpOffset(d, e, t)
                    path.cubicTo(a.x, a.y, d.x, d.y, tip.x, tip.y)
                }
            }

            // 画满一圈再多 6%：收笔略微过头，像真的手画
            val done = p * 1.06f * n
            val fullSegments = done.toInt().coerceAtMost(n)
            for (i in 0 until fullSegments) addSegment(i, 1f)
            val rest = done - fullSegments
            if (rest > 0.02f) addSegment(fullSegments, rest)

            // 浅色纸面上同样的线宽看着更粗，收一点
            val stroke = (if (darkTheme) 2.4f else 1.9f).dp.toPx()
            drawPath(path, color = color, style = Stroke(width = stroke, cap = StrokeCap.Round))
        }
        Box(Modifier.padding(horizontal = 20.dp, vertical = 10.dp)) { content() }
    }
}

private fun lerpOffset(from: Offset, to: Offset, t: Float): Offset =
    Offset(from.x + (to.x - from.x) * t, from.y + (to.y - from.y) * t)
