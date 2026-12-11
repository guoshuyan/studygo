package ai.shuyan.studygo.feature.board

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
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
import ai.shuyan.studygo.core.motion.SgMotion
import ai.shuyan.studygo.data.AppPrefs
import ai.shuyan.studygo.data.lesson.BoardOp
import ai.shuyan.studygo.data.lesson.BoardScript
import ai.shuyan.studygo.data.lesson.PracticeItem
import ai.shuyan.studygo.data.lesson.PracticeSet
import ai.shuyan.studygo.data.provider.ProviderStore
import ai.shuyan.studygo.data.qa.BoardQa
import ai.shuyan.studygo.data.qa.QaStore
import ai.shuyan.studygo.ui.icon.SgGlyph
import ai.shuyan.studygo.ui.icon.SgGlyphIcon
import ai.shuyan.studygo.ui.theme.LocalBoardColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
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
    qaStore: QaStore,
    store: ProviderStore,
    prefs: AppPrefs,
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
    // 只有「主动跳回某段」才把那一行对齐到顶端；正常「继续」绝不许把板子往上拽
    var seekAlign by remember(script) { mutableStateOf(false) }

    // 举手提问：草稿 + 已发出的那一问 + 流式回答（面板关掉再开，答案还在）
    var draft by remember(script) { mutableStateOf("") }
    var askedQuestion by remember(script) { mutableStateOf("") }
    var askAnswer by remember(script) { mutableStateOf("") }
    var askFailed by remember(script) { mutableStateOf(false) }
    var asking by remember(script) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    // 时间轴要不要走：举手面板开着，或者答案还没回来，都冻在这儿（已写出来的内容留着）
    val paused = rememberUpdatedState(handsUp || asking)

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
        // 用累加而不是「当前帧 - 起跑帧」：举手提问把时间轴冻住时，暂停的那段时间一帧也不该算进进度，
        // 恢复之后从冻住的地方接着写，不回到段首（elapsed 才是「已经走过多久」）。
        var elapsed = 0
        var lastFrame = withFrameNanos { it }
        while (true) {
            val frame = withFrameNanos { it }
            if (!paused.value) {
                elapsed += ((frame - lastFrame) / 1_000_000L).toInt().coerceAtLeast(0)
            }
            lastFrame = frame
            if (skipToken != skipped) elapsed = clock.totalMs
            position = clock.positionAt(elapsed)
            if (elapsed >= clock.totalMs) break
        }
    }

    // 发问：把当前段的语境一起交给 BoardTutor，回答流式写回面板，成败都落一条记录
    val sendQuestion: () -> Unit = {
        val text = draft.trim()
        // 空输入不发；上一次还在等答案时也不并发第二条
        if (text.isNotEmpty() && !asking) {
            val atStep = stepIndex
            val sayAtStep = script.steps.getOrNull(atStep)?.say.orEmpty()
            val lessonTitle = script.title
            draft = ""
            askedQuestion = text
            askAnswer = ""
            askFailed = false
            asking = true
            scope.launch {
                val reply = BoardTutor.ask(
                    store = store,
                    persona = prefs.activePersona(),
                    lessonTitle = lessonTitle,
                    stepIndex = atStep,
                    stepSay = sayAtStep,
                    question = text,
                    onDelta = { delta -> askAnswer = askAnswer + delta }
                )
                askAnswer = reply.text
                askFailed = !reply.ok
                asking = false
                qaStore.add(
                    BoardQa(
                        id = "qa-" + System.currentTimeMillis(),
                        lessonTitle = lessonTitle,
                        stepIndex = atStep,
                        stepSay = sayAtStep,
                        question = text,
                        answer = reply.text
                    )
                )
            }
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

    // 让正在写的那一行留在视野里：只有掉出下沿才最小距离下滚；主动跳段才对齐到顶
    LaunchedEffect(activeIndex, bucket, seekAlign) {
        if (activeIndex < 0) return@LaunchedEffect
        withFrameNanos { }
        withFrameNanos { }
        val align = seekAlign
        followWriting(
            listState = listState,
            index = activeIndex,
            topPad = with(density) { 8.dp.roundToPx() },
            bottomPad = with(density) { 56.dp.roundToPx() },
            alignTop = align
        )
        if (align) seekAlign = false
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
                Column(
                    Modifier
                        .verticalScroll(rememberScrollState())
                        .imePadding()
                        .padding(horizontal = 22.dp)
                        .padding(bottom = 28.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SgGlyphIcon(glyph = SgGlyph.Chat, size = 18.dp, tint = board.accent)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "举手",
                            style = MaterialTheme.typography.titleLarge,
                            color = board.chalk
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "开口问一句，也可以让老师重讲这一段、跳回任意一段。举手期间板书停在这一步，问完再往下走。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = board.chalkDim
                    )
                    Spacer(Modifier.height(14.dp))

                    // 提问条：风格照 ChatScreen 的输入条，配色换成黑板
                    Surface(
                        shape = MaterialTheme.shapes.extraLarge,
                        color = board.chalk.copy(alpha = 0.08f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 18.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(Modifier.weight(1f).padding(vertical = 8.dp)) {
                                if (draft.isEmpty()) {
                                    Text(
                                        text = "问老师一句，比如「这里为什么合力是零？」",
                                        style = BoardVisual.chalkStyle(BoardVisual.caption, board.chalkDim),
                                        color = board.chalkDim
                                    )
                                }
                                BasicTextField(
                                    value = draft,
                                    onValueChange = { draft = it },
                                    textStyle = BoardVisual.chalkStyle(BoardVisual.body, board.chalk)
                                        .copy(color = board.chalk),
                                    cursorBrush = SolidColor(board.accent),
                                    maxLines = 4,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            val canSend = draft.isNotBlank() && !asking
                            val sendAlpha by animateFloatAsState(
                                targetValue = if (canSend) 1f else 0.35f,
                                animationSpec = tween(SgMotion.FAST, easing = SgMotion.Enter),
                                label = "boardAskSend"
                            )
                            Surface(
                                onClick = { if (canSend) sendQuestion() },
                                shape = CircleShape,
                                color = board.accent.copy(alpha = sendAlpha),
                                modifier = Modifier.size(40.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    SgGlyphIcon(
                                        glyph = if (asking) SgGlyph.Chat else SgGlyph.Send,
                                        size = 17.dp,
                                        tint = board.surface
                                    )
                                }
                            }
                        }
                    }

                    // 老师的回答：边收边显示，失败时换成错误文案（同一块位置，不闪屏）
                    AnimatedVisibility(
                        visible = asking || askAnswer.isNotEmpty(),
                        enter = fadeIn(tween(SgMotion.STANDARD, easing = SgMotion.Enter)) +
                            expandVertically(tween(SgMotion.STANDARD, easing = SgMotion.Enter)),
                        exit = fadeOut(tween(SgMotion.FAST)) + shrinkVertically(tween(SgMotion.FAST))
                    ) {
                        Column {
                            Spacer(Modifier.height(12.dp))
                            if (askedQuestion.isNotEmpty()) {
                                Text(
                                    text = "你问：" + askedQuestion,
                                    style = BoardVisual.chalkStyle(BoardVisual.caption, board.accent),
                                    color = board.accent
                                )
                                Spacer(Modifier.height(8.dp))
                            }
                            Surface(
                                shape = MaterialTheme.shapes.large,
                                color = board.chalk.copy(alpha = 0.06f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = when {
                                        asking && askAnswer.isEmpty() -> "老师在想…"
                                        asking -> askAnswer + " ▍"
                                        else -> askAnswer
                                    },
                                    style = BoardVisual.chalkStyle(
                                        BoardVisual.body,
                                        if (askFailed) board.underline else board.chalk
                                    ),
                                    color = if (askFailed) board.underline else board.chalk,
                                    modifier = Modifier.padding(14.dp)
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(16.dp))
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        SheetAction(
                            text = "继续讲",
                            glyph = SgGlyph.Play,
                            filled = true,
                            onClick = { handsUp = false },
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(8.dp))
                        SheetAction(
                            text = "重讲这一段",
                            glyph = SgGlyph.Refresh,
                            onClick = {
                                handsUp = false
                                seekAlign = true
                                replayToken++
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (stepIndex < script.steps.lastIndex) {
                        Spacer(Modifier.height(8.dp))
                        SheetAction(
                            text = "跳过这段",
                            glyph = SgGlyph.ChevronRight,
                            onClick = {
                                handsUp = false
                                showingPractice = false
                                stepIndex++
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                    Text(
                        text = "跳回哪一段（从那里重新讲）",
                        style = MaterialTheme.typography.labelMedium,
                        color = board.chalkDim
                    )
                    Spacer(Modifier.height(8.dp))
                    script.steps.forEachIndexed { index, item ->
                        Surface(
                            onClick = {
                                handsUp = false
                                showingPractice = false
                                stepIndex = index
                                seekAlign = true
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
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                SgGlyphIcon(
                                    glyph = if (index == stepIndex) SgGlyph.Play else SgGlyph.ChevronRight,
                                    size = 13.dp,
                                    tint = if (index == stepIndex) board.accent else board.chalkDim
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = (index + 1).toString() + ". " + item.say.take(24),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = board.chalk,
                                    modifier = Modifier.weight(1f)
                                )
                            }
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
                                    seekAlign = true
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
        // 目标在视野上方（刚切段、板子还停在下面）时绝不能滚过去，
        // 否则每讲一句就把整块板子拽回顶部 —— 1.0.2 修的就是这个。
        val aboveViewport = index < anchor.index
        if (aboveViewport && !alignTop) return
        listState.animateScrollToItem(index)
        return
    }
    val topEdge = info.viewportStartOffset + topPad
    val bottomEdge = info.viewportEndOffset - bottomPad
    val delta = when {
        alignTop -> item.offset - topEdge
        item.offset + item.size > bottomEdge -> item.offset + item.size - bottomEdge
        // 正常书写只允许往下跟，不主动上滚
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

/** 举手里的一颗药丸按钮：图标 + 文字，配色只走黑板色。 */
@Composable
private fun SheetAction(
    text: String,
    glyph: SgGlyph,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    filled: Boolean = false
) {
    val board = LocalBoardColors.current
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = if (filled) board.accent else board.chalk.copy(alpha = 0.10f),
        contentColor = if (filled) board.surface else board.chalk,
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            SgGlyphIcon(
                glyph = glyph,
                size = 14.dp,
                tint = if (filled) board.surface else board.chalk
            )
            Spacer(Modifier.width(6.dp))
            Text(text, style = MaterialTheme.typography.labelLarge)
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
