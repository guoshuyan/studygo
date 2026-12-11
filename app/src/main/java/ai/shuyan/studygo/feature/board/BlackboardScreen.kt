package ai.shuyan.studygo.feature.board

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.shuyan.studygo.core.motion.SgMotion
import ai.shuyan.studygo.data.lesson.BoardOp
import ai.shuyan.studygo.data.lesson.BoardScript
import ai.shuyan.studygo.data.lesson.PracticeItem
import ai.shuyan.studygo.data.lesson.PracticeSet
import ai.shuyan.studygo.ui.render.SgBlockView
import ai.shuyan.studygo.ui.theme.LocalBoardColors
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * 黑板全屏：按 BoardScript 逐段推进。
 * 每段先用打字机写出 ops，再由用户点「继续」进入下一段（TTS 接入后由同一时间轴驱动）。
 */
@Composable
fun BlackboardScreen(
    script: BoardScript,
    practice: PracticeSet,
    onSpeak: (String) -> Unit,
    onStopSpeaking: () -> Unit,
    onWrongAnswer: (PracticeItem) -> Unit = {},
    onExit: () -> Unit,
    onFinished: (correctCount: Int, total: Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val board = LocalBoardColors.current
    var stepIndex by remember { mutableStateOf(0) }
    var showingPractice by remember { mutableStateOf(false) }
    var answered by remember { mutableStateOf<Map<String, Boolean>>(emptyMap()) }
    var voiceOn by remember { mutableStateOf(true) }
    var fastForward by remember { mutableStateOf(false) }
    var writingDone by remember { mutableStateOf(false) }
    var replayToken by remember { mutableIntStateOf(0) }
    var showSteps by remember { mutableStateOf(false) }
    var handsUp by remember { mutableStateOf(false) }
    val written = remember { androidx.compose.runtime.mutableStateListOf<WrittenOp>() }

    val step = script.steps.getOrNull(stepIndex)

    LaunchedEffect(stepIndex, voiceOn, replayToken) {
        written.clear()
        fastForward = false
        writingDone = false
        val current = step ?: return@LaunchedEffect
        if (voiceOn) onSpeak(current.say)
        if (!fastForward) delay(260)

        current.ops.forEach { op ->
            written.add(WrittenOp(op, 0))
            val index = written.lastIndex
            if (op.t in RICH_TYPES) {
                if (!fastForward) delay(360)
                written[index] = WrittenOp(op, op.text.length)
            } else {
                for (i in 1..op.text.length) {
                    written[index] = WrittenOp(op, i)
                    if (!fastForward) delay(chalkDelay(op.text[i - 1]))
                }
            }
            if (!fastForward) delay(180)
        }
        writingDone = true
    }

    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose { onStopSpeaking() }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(board.surface)
    ) {
        ChalkDust()

        if (handsUp) {
            androidx.compose.material3.ModalBottomSheet(
                onDismissRequest = { handsUp = false },
                containerColor = board.surface
            ) {
                Column(Modifier.padding(horizontal = 22.dp).padding(bottom = 28.dp)) {
                    Text(
                        text = "举手",
                        style = MaterialTheme.typography.titleLarge,
                        color = board.chalk
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "没听懂？可以让老师重讲这一段，或者跳回任意一段。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = board.chalkDim
                    )
                    Spacer(Modifier.height(14.dp))
                    Surface(
                        onClick = {
                            handsUp = false
                            replayToken++
                        },
                        shape = CircleShape,
                        color = board.accent,
                        contentColor = board.surface
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ai.shuyan.studygo.ui.icon.SgGlyphIcon(
                                glyph = ai.shuyan.studygo.ui.icon.SgGlyph.Refresh,
                                size = 14.dp,
                                tint = board.surface
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("重讲这一段", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    script.steps.forEachIndexed { index, item ->
                        Surface(
                            onClick = {
                                handsUp = false
                                showingPractice = false
                                stepIndex = index
                                replayToken++
                            },
                            shape = MaterialTheme.shapes.medium,
                            color = if (index == stepIndex) {
                                board.accent.copy(alpha = 0.22f)
                            } else {
                                board.chalk.copy(alpha = 0.07f)
                            },
                            modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)
                        ) {
                            Text(
                                text = (index + 1).toString() + ". " + item.say.take(24),
                                style = MaterialTheme.typography.bodyMedium,
                                color = board.chalk,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                            )
                        }
                    }
                }
            }
        }

        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    onClick = onExit,
                    shape = CircleShape,
                    color = board.chalk.copy(alpha = 0.10f)
                ) {
                    Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) {
                        ai.shuyan.studygo.ui.icon.SgGlyphIcon(
                            glyph = ai.shuyan.studygo.ui.icon.SgGlyph.ChevronLeft,
                            size = 17.dp,
                            tint = board.chalk
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                Text(
                    text = script.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = board.chalkDim
                )
                Spacer(Modifier.weight(1f))
                Surface(
                    onClick = {
                        voiceOn = !voiceOn
                        if (!voiceOn) onStopSpeaking()
                    },
                    shape = CircleShape,
                    color = if (voiceOn) board.accent.copy(alpha = 0.22f) else board.chalk.copy(alpha = 0.08f)
                ) {
                    Box(Modifier.size(32.dp), contentAlignment = Alignment.Center) {
                        ai.shuyan.studygo.ui.icon.SgGlyphIcon(
                            glyph = ai.shuyan.studygo.ui.icon.SgGlyph.Speaker,
                            size = 15.dp,
                            tint = if (voiceOn) board.accent else board.chalkDim
                        )
                    }
                }
                Spacer(Modifier.width(10.dp))
                Text(
                    text = (stepIndex + 1).toString() + " / " + script.steps.size,
                    style = MaterialTheme.typography.labelMedium,
                    color = board.chalkDim
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp)
            ) {
                if (!showingPractice && step != null) {
                    Text(
                        text = step.say,
                        style = MaterialTheme.typography.bodyLarge.copy(
                            fontFamily = FontFamily.Serif,
                            lineHeight = 28.sp
                        ),
                        color = board.chalkDim
                    )
                    Spacer(Modifier.height(18.dp))
                    val darkBoard = board.surface.luminance() < 0.5f
                    written.forEachIndexed { index, item ->
                        val writing = !writingDone && index == written.lastIndex &&
                            item.chars < item.op.text.length
                        BoardOpView(
                            op = item.op,
                            visibleChars = item.chars,
                            showChalk = writing,
                            darkTheme = darkBoard
                        )
                        Spacer(Modifier.height(12.dp))
                    }
                }

                AnimatedVisibility(
                    visible = showingPractice,
                    enter = fadeIn(tween(SgMotion.STANDARD)) +
                        slideInVertically(tween(SgMotion.STANDARD, easing = SgMotion.Enter)) { it / 8 },
                    exit = fadeOut(tween(SgMotion.FAST))
                ) {
                    PracticeView(
                        practice = practice,
                        answers = answered,
                        onAnswer = { item, correct ->
                            answered = answered + (item.id to correct)
                            if (!correct) onWrongAnswer(item)
                        }
                    )
                }

                Spacer(Modifier.height(24.dp))
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val isLast = stepIndex >= script.steps.lastIndex
                if (showingPractice || stepIndex > 0) {
                    Surface(
                        onClick = {
                            when {
                                showingPractice -> showingPractice = false
                                stepIndex > 0 -> stepIndex--
                            }
                        },
                        shape = CircleShape,
                        color = board.chalk.copy(alpha = 0.10f),
                        contentColor = board.chalk
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ai.shuyan.studygo.ui.icon.SgGlyphIcon(
                                glyph = ai.shuyan.studygo.ui.icon.SgGlyph.ChevronLeft,
                                size = 14.dp,
                                tint = board.chalk
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(text = "上一步", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                    Spacer(Modifier.width(10.dp))
                }
                if (!showingPractice) {
                    Surface(
                        onClick = {
                            if (isLast) showingPractice = true else stepIndex++
                        },
                        shape = CircleShape,
                        color = board.accent,
                        contentColor = board.surface
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (isLast) "做两道题" else "继续",
                                style = MaterialTheme.typography.labelLarge
                            )
                            Spacer(Modifier.width(6.dp))
                            ai.shuyan.studygo.ui.icon.SgGlyphIcon(
                                glyph = ai.shuyan.studygo.ui.icon.SgGlyph.ChevronRight,
                                size = 15.dp,
                                tint = board.surface
                            )
                        }
                    }
                } else {
                    val total = practice.items.size
                    val correct = practice.items.count { answered[it.id] == true }
                    Surface(
                        onClick = { onFinished(correct, total) },
                        shape = CircleShape,
                        color = board.accent,
                        contentColor = board.surface
                    ) {
                        Text(
                            text = "下课（答对 " + correct + "/" + total + "）",
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 11.dp)
                        )
                    }
                }
                Spacer(Modifier.weight(1f))
                if (!showingPractice) {
                    Surface(
                        onClick = { handsUp = true },
                        shape = CircleShape,
                        color = board.chalk.copy(alpha = 0.10f),
                        contentColor = board.chalk
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ai.shuyan.studygo.ui.icon.SgGlyphIcon(
                                glyph = ai.shuyan.studygo.ui.icon.SgGlyph.Person,
                                size = 13.dp,
                                tint = board.chalk
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(text = "举手", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                }
                if (!showingPractice && !writingDone) {
                    Surface(
                        onClick = { fastForward = true },
                        shape = CircleShape,
                        color = board.chalk.copy(alpha = 0.10f),
                        contentColor = board.chalkDim
                    ) {
                        Text(
                            text = "跳过书写",
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ChalkDust() {
    val board = LocalBoardColors.current
    Canvas(Modifier.fillMaxSize()) {
        val random = Random(11)
        repeat(140) {
            drawCircle(
                color = board.chalk.copy(alpha = 0.04f),
                radius = 0.6f + random.nextFloat() * 1.6f,
                center = Offset(random.nextFloat() * size.width, random.nextFloat() * size.height)
            )
        }
    }
}

private data class WrittenOp(val op: BoardOp, val chars: Int)

private val RICH_TYPES = setOf(
    BoardOp.TYPE_FORMULA,
    BoardOp.TYPE_MOL,
    BoardOp.TYPE_PLOT,
    BoardOp.TYPE_FBD,
    BoardOp.TYPE_ANIM,
    BoardOp.TYPE_MERMAID,
    BoardOp.TYPE_FLOW
)

/** 粉笔书写节奏：中文 52ms/字，标点停一下，换行更久。 */
private fun chalkDelay(ch: Char): Long = when {
    ch == '\n' -> 260L
    ch in "，。、；：！？,.;:!?" -> 190L
    ch == ' ' -> 90L
    else -> 52L
}

/**
 * 板书单个动作的渲染。手绘类动作（wave / circle）不一次性画完，
 * 而是跟着 [visibleChars] 的逐字进度生长，和粉笔打字共用同一条时间轴。
 */
@Composable
internal fun BoardOpView(op: BoardOp, visibleChars: Int, showChalk: Boolean, darkTheme: Boolean) {
    val board = LocalBoardColors.current
    val typed = op.text.take(visibleChars)
    val chalk = if (showChalk) "▍" else ""
    when (op.t) {
        BoardOp.TYPE_FORMULA -> SgBlockView(
            kind = "formula", payload = op.text, darkTheme = darkTheme,
            textColor = board.chalk, backgroundColor = board.surface
        )

        BoardOp.TYPE_MOL -> SgBlockView(
            kind = "mol", payload = op.text, darkTheme = darkTheme,
            textColor = board.chalk, backgroundColor = board.surface
        )

        BoardOp.TYPE_PLOT -> SgBlockView(
            kind = "plot", payload = op.text, darkTheme = darkTheme,
            textColor = board.chalk, backgroundColor = board.surface
        )

        BoardOp.TYPE_FBD -> SgBlockView(
            kind = "fbd", payload = op.text, darkTheme = darkTheme,
            textColor = board.chalk, backgroundColor = board.surface
        )

        BoardOp.TYPE_ANIM -> SgBlockView(
            kind = "anim", payload = op.text, darkTheme = darkTheme,
            textColor = board.chalk, backgroundColor = board.surface
        )

        BoardOp.TYPE_MERMAID -> SgBlockView(
            kind = "mermaid", payload = op.text, darkTheme = darkTheme,
            textColor = board.chalk, backgroundColor = board.surface
        )

        BoardOp.TYPE_FLOW -> SgBlockView(
            kind = "flow", payload = op.text, darkTheme = darkTheme,
            textColor = board.chalk, backgroundColor = board.surface
        )
        BoardOp.TYPE_TITLE -> Text(
            text = typed + chalk,
            style = MaterialTheme.typography.displaySmall.copy(
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.Bold
            ),
            color = board.chalk
        )

        BoardOp.TYPE_HEADING -> Text(
            text = typed + chalk,
            style = MaterialTheme.typography.headlineSmall.copy(fontFamily = FontFamily.Serif),
            color = board.chalk
        )

        BoardOp.TYPE_HIGHLIGHT -> Box {
            Box(
                Modifier
                    .matchParentSize()
                    .background(board.highlight.copy(alpha = 0.35f), RoundedCornerShape(4.dp))
            )
            // 高亮底随文字宽度伸展；matchParentSize 在 BoxScope 内有效
            Text(
                text = typed + chalk,
                style = MaterialTheme.typography.titleLarge.copy(fontFamily = FontFamily.Serif),
                color = board.chalk,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }

        BoardOp.TYPE_UNDERLINE -> Text(
            text = typed + chalk,
            style = MaterialTheme.typography.titleMedium.copy(
                fontFamily = FontFamily.Serif,
                textDecoration = TextDecoration.Underline
            ),
            color = board.underline
        )

        // 波浪下划线：文字照常逐字出现，波浪线按住逐字进度从左往右画；
        // 宽度取文字本身的固有宽度，波浪只在这句话底下画
        BoardOp.TYPE_WAVE -> Column(Modifier.width(IntrinsicSize.Max)) {
            Text(
                text = typed + chalk,
                style = MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Serif),
                color = board.chalk
            )
            BoardWaveLine(
                progress = typeProgress(op, visibleChars),
                color = board.underline,
                darkTheme = darkTheme
            )
        }

        // 手绘圈选：文字逐字出现的同时，圈一笔一笔画上去
        BoardOp.TYPE_CIRCLE -> BoardHandCircle(
            progress = typeProgress(op, visibleChars),
            color = board.underline,
            darkTheme = darkTheme
        ) {
            Text(
                text = typed + chalk,
                style = MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Serif),
                color = board.chalk
            )
        }

        BoardOp.TYPE_BULLET -> Row(verticalAlignment = Alignment.Top) {
            Box(
                Modifier
                    .padding(top = 9.dp)
                    .size(6.dp)
                    .background(board.accent, CircleShape)
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = typed + chalk,
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontFamily = FontFamily.Serif,
                    lineHeight = 26.sp
                ),
                color = board.chalk
            )
        }

        else -> Text(
            text = typed + chalk,
            style = MaterialTheme.typography.bodyLarge.copy(
                fontFamily = FontFamily.Serif,
                lineHeight = 26.sp
            ),
            color = board.chalk
        )
    }
}

/** 逐字进度：wave / circle 的生长比例就是「已写字符 / 总字符」。 */
private fun typeProgress(op: BoardOp, visibleChars: Int): Float =
    if (op.text.isEmpty()) 1f else (visibleChars.toFloat() / op.text.length).coerceIn(0f, 1f)

private fun lerpOffset(from: Offset, to: Offset, t: Float): Offset =
    Offset(from.x + (to.x - from.x) * t, from.y + (to.y - from.y) * t)

/**
 * 手绘波浪下划线：整条正弦状贝塞尔的路径先算好，再按进度裁出左边已经写出来的那段，
 * 看上去就是粉笔从左往右一笔画过去。
 */
@Composable
private fun BoardWaveLine(progress: Float, color: Color, darkTheme: Boolean) {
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
private fun BoardHandCircle(
    progress: Float,
    color: Color,
    darkTheme: Boolean,
    content: @Composable () -> Unit
) {
    Box {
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

@Composable
private fun PracticeView(
    practice: PracticeSet,
    answers: Map<String, Boolean>,
    onAnswer: (PracticeItem, Boolean) -> Unit
) {
    val board = LocalBoardColors.current
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        practice.items.forEach { item ->
            val answered = answers.containsKey(item.id)
            val correct = answers[item.id] == true
            Column {
                Text(
                    text = item.prompt,
                    style = MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Serif),
                    color = board.chalk
                )
                Spacer(Modifier.height(10.dp))
                if (item.kind == PracticeItem.KIND_CHOICE) {
                    item.options.forEach { option ->
                        val selected = answered && option.id == item.answer
                        Surface(
                            onClick = { if (!answered) onAnswer(item, option.id == item.answer) },
                            shape = MaterialTheme.shapes.medium,
                            color = if (selected) {
                                board.accent.copy(alpha = 0.25f)
                            } else {
                                board.chalk.copy(alpha = 0.08f)
                            },
                            modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)
                        ) {
                            Text(
                                text = option.id.uppercase() + "  " + option.text,
                                style = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Serif),
                                color = board.chalk,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp)
                            )
                        }
                    }
                } else {
                    NumberAnswer(
                        enabled = !answered,
                        onSubmit = { input ->
                            val value = input.toDoubleOrNull()
                            val expect = item.answer.toDoubleOrNull()
                            val ok = value != null && expect != null &&
                                kotlin.math.abs(value - expect) <= (if (item.tolerance > 0) item.tolerance else 0.05)
                            onAnswer(item, ok)
                        }
                    )
                }
                if (answered) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = (if (correct) "对了。" else "不对。") + item.explanation,
                        style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Serif),
                        color = if (correct) board.accent else board.underline
                    )
                }
            }
        }
    }
}

@Composable
private fun NumberAnswer(enabled: Boolean, onSubmit: (String) -> Unit) {
    val board = LocalBoardColors.current
    var input by remember { mutableStateOf("") }

    Surface(
        shape = MaterialTheme.shapes.medium,
        color = board.chalk.copy(alpha = 0.08f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.weight(1f)) {
                if (input.isEmpty()) {
                    Text(
                        text = "填数字，例如 3",
                        style = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Serif),
                        color = board.chalkDim
                    )
                }
                BasicTextField(
                    value = input,
                    onValueChange = { if (enabled) input = it },
                    textStyle = MaterialTheme.typography.bodyLarge.copy(
                        fontFamily = FontFamily.Serif,
                        color = board.chalk
                    ),
                    cursorBrush = SolidColor(board.accent),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (enabled) {
                Surface(
                    onClick = { onSubmit(input) },
                    shape = CircleShape,
                    color = board.accent,
                    contentColor = board.surface
                ) {
                    Text(
                        text = "提交",
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                    )
                }
            }
        }
    }
}
