package ai.shuyan.studygo.feature.board

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import ai.shuyan.studygo.data.lesson.BoardOp
import ai.shuyan.studygo.data.lesson.BoardScript
import ai.shuyan.studygo.data.lesson.PracticeItem
import ai.shuyan.studygo.data.lesson.PracticeSet
import ai.shuyan.studygo.ui.theme.LocalBoardColors
import kotlinx.coroutines.delay
import kotlin.random.Random

/**
 * 黑板全屏：一整块连续的黑板，从第一段写到最后一段，中间不分页、不清屏。
 *
 * 结构照 aha-tutor：
 *  - 板上只有 ops，旁白做成板下的字幕（src/ui/Classroom.jsx:561 的 aha-caption），不压到板上；
 *  - 播放位置是 (第几段, 第几个 op, 这个 op 的进度)，每个 op 露出多少由 [revealOf] 算，
 *    「上一步 / 举手重讲」只是把位置挪回去——已经写过的内容留在板上，位置之后的自动隐形，
 *    所以回退是「回到那一步的状态」，不是重开一页（ui/board/Board.jsx:17-24 visibilityOf）；
 *  - 写不下就往下方长（LazyColumn + 跟随滚动），没有翻页按钮（用户点名项 3）。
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
    val darkBoard = board.surface.luminance() < 0.5f
    val density = LocalDensity.current
    val listState = rememberLazyListState()

    var stepIndex by remember(script) { mutableIntStateOf(0) }
    var replayToken by remember(script) { mutableIntStateOf(0) }
    var skipToken by remember(script) { mutableIntStateOf(0) }
    var position by remember(script) { mutableStateOf(BoardPosition(0, 0, 0f)) }
    var showingPractice by remember(script) { mutableStateOf(false) }
    var answered by remember(script) { mutableStateOf<Map<String, Boolean>>(emptyMap()) }
    var voiceOn by remember { mutableStateOf(true) }
    var handsUp by remember { mutableStateOf(false) }

    // 每段的时长只跟脚本和「开不开语音」有关
    val timings = remember(script, voiceOn) { script.steps.map { stepTiming(it, voiceOn) } }
    val timing = timings.getOrNull(stepIndex)

    // 时间轴：一段跑完就停在原地等「继续」。切段/重讲 = 换 key 重跑这一段。
    LaunchedEffect(script, stepIndex, replayToken) {
        val current = script.steps.getOrNull(stepIndex) ?: return@LaunchedEffect
        val currentTiming = timings.getOrNull(stepIndex) ?: return@LaunchedEffect
        val clock = StepClock(stepIndex, currentTiming)
        position = BoardPosition(stepIndex, 0, 0f)
        if (voiceOn) onSpeak(current.say)
        val skipped = skipToken
        delay(BoardTiming.LEAD_IN_MS)
        var startedAt = 0L
        withFrameNanos { startedAt = it }
        var elapsed = 0
        while (true) {
            val frame = withFrameNanos { it }
            elapsed = ((frame - startedAt) / 1_000_000L).toInt()
            if (skipToken != skipped) elapsed = clock.totalMs
            position = clock.positionAt(elapsed)
            if (elapsed >= clock.totalMs) break
        }
    }

    DisposableEffect(Unit) {
        onDispose { onStopSpeaking() }
    }

    // 板上已经写出来的内容：所有段、所有 op 按顺序排，位置之后的隐形（不是删掉重排）
    val items = remember(script, timings, position) {
        val written = ArrayList<BoardItem>()
        script.steps.forEachIndexed { index, step ->
            val stepTiming = timings.getOrNull(index) ?: return@forEachIndexed
            step.ops.forEachIndexed { opIndex, op ->
                val reveal = revealOf(position, index, stepTiming, opIndex)
                if (reveal.visible) written.add(BoardItem(key = index.toString() + ":" + opIndex, op = op, reveal = reveal))
            }
        }
        written
    }
    val activeIndex = items.lastIndex
    val bucket = (position.progress * 3f).toInt()

    // 让正在写的那一行留在视野里：整体上滚，不翻页
    LaunchedEffect(activeIndex, bucket) {
        if (activeIndex < 0) return@LaunchedEffect
        withFrameNanos { }
        withFrameNanos { }
        followWriting(
            listState = listState,
            index = activeIndex,
            topPad = with(density) { 8.dp.roundToPx() },
            bottomPad = with(density) { 56.dp.roundToPx() },
            alignTop = position.op == 0
        )
    }
    LaunchedEffect(showingPractice) {
        if (!showingPractice) return@LaunchedEffect
        withFrameNanos { }
        withFrameNanos { }
        val total = listState.layoutInfo.totalItemsCount
        if (total > 0) listState.animateScrollToItem(total - 1)
    }

    val writing = timing != null && position.step == stepIndex && position.op < timing.ops.size
    val caption = captionOf(position, script, timings)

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
                        text = "没听懂？可以让老师重讲这一段，或者跳回任意一段。板书是同一块黑板，往回跳只是回到那一步的状态。",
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

            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(BoardVisual.OP_GAP)
            ) {
                items(count = items.size, key = { items[it].key }) { index ->
                    val item = items[index]
                    BoardOpView(
                        op = item.op,
                        reveal = item.reveal,
                        darkTheme = darkBoard
                    )
                }
                if (showingPractice) {
                    item(key = "practice") {
                        Box(Modifier.padding(top = 18.dp)) {
                            PracticeView(
                                practice = practice,
                                answers = answered,
                                onAnswer = { item, correct ->
                                    answered = answered + (item.id to correct)
                                    if (!correct) onWrongAnswer(item)
                                }
                            )
                        }
                    }
                }
            }

            // 旁白字幕：念到哪一句就显示哪一句（aha 的 aha-caption，Classroom.jsx:561）
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 44.dp)
                    .padding(horizontal = 20.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = caption,
                    style = BoardVisual.chalkStyle(BoardVisual.caption, board.chalkDim),
                    color = board.chalkDim,
                    textAlign = TextAlign.Center
                )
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
                                stepIndex > 0 -> {
                                    // 回到上一段的状态：位置挪回去，板上前面的内容不动
                                    stepIndex--
                                    replayToken++
                                }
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
                if (!showingPractice && writing) {
                    Surface(
                        onClick = { skipToken++ },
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

/** 板上一个 op 及其此刻的露出量。key 用「段:序」，避免模型给重复 id 时列表崩。 */
private data class BoardItem(val key: String, val op: BoardOp, val reveal: OpReveal)

/** 此刻该显示哪一句旁白：跟着正在写的 op 走（op 的 at 决定它属于哪一句）。 */
private fun captionOf(
    position: BoardPosition,
    script: BoardScript,
    timings: List<StepTiming>
): String {
    val step = script.steps.getOrNull(position.step) ?: return ""
    val timing = timings.getOrNull(position.step) ?: return step.say
    val index = position.op.coerceIn(0, timing.ops.lastIndex.coerceAtLeast(0))
    val sentence = timing.ops.getOrNull(index)?.sentence ?: -1
    if (sentence < 0) return step.say
    return timing.sentences.getOrNull(sentence) ?: step.say
}

/**
 * 把正在写的那一行留在视野里：只有超出下沿才往下跟，回到某一段时对齐到它的开头。
 * 这是 aha-tutor ui/board/camera.js:33-39 followShift 的最小滚动，换成 LazyColumn 的说法。
 */
private suspend fun followWriting(
    listState: LazyListState,
    index: Int,
    topPad: Int,
    bottomPad: Int,
    alignTop: Boolean
) {
    val info = listState.layoutInfo
    val anchor = info.visibleItemsInfo.firstOrNull() ?: return
    val item = info.visibleItemsInfo.firstOrNull { it.index == index }
    if (item == null) {
        listState.animateScrollToItem(index)
        return
    }
    val topEdge = info.viewportStartOffset + topPad
    val bottomEdge = info.viewportEndOffset - bottomPad
    val delta = when {
        alignTop -> item.offset - topEdge
        item.offset + item.size > bottomEdge -> item.offset + item.size - bottomEdge
        item.offset < topEdge -> item.offset - topEdge
        else -> 0
    }
    if (delta == 0) return
    val scrolled = anchor.offset - info.viewportStartOffset
    listState.animateScrollToItem(anchor.index, (scrolled + delta).coerceAtLeast(0))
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
                    style = BoardVisual.chalkStyle(BoardVisual.body, board.chalk),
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
                                style = BoardVisual.chalkStyle(BoardVisual.body, board.chalk),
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
                        style = BoardVisual.chalkStyle(BoardVisual.caption, board.chalkDim),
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
                        style = BoardVisual.chalkStyle(BoardVisual.body, board.chalkDim),
                        color = board.chalkDim
                    )
                }
                BasicTextField(
                    value = input,
                    onValueChange = { if (enabled) input = it },
                    textStyle = BoardVisual.chalkStyle(BoardVisual.body, board.chalk).copy(color = board.chalk),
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
