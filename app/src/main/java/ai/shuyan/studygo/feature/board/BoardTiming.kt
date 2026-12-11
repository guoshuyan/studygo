package ai.shuyan.studygo.feature.board

import ai.shuyan.studygo.data.lesson.BoardOp
import ai.shuyan.studygo.data.lesson.BoardStep
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * 板书时间轴：把「一段旁白 + 这段的 ops」换算成一条毫秒时间轴，并回答
 * 「此刻每个 op 该露出多少字、笔画画到几成」。纯逻辑，没有 Compose，方便事后直接核对数字。
 *
 * 数值与规则逐条照 aha-tutor（MIT）的写法，路径相对它的 src/：
 *  - core/board-script.js:270-307  一个汉字/数字/符号/标点各算多少毫秒
 *  - core/board-script.js:315-345  estimateSpeechMs：这句念完要多久
 *  - core/board-script.js:347-373  opVisibleLength / estimateWriteMs：这个 op 写多久
 *  - core/board-script.js:376-439  stepTiming：书写收在旁白的 85% 处，缩放限 0.35~1.6
 *  - ui/board/player.js:9-16       段末 450ms、书写落后旁白时 2.5 倍追赶
 *  - ui/board/Board.jsx:17-24      visibilityOf：位置决定每个 op 露多少
 */
internal object BoardTiming {

    /** 一个汉字念一音节 ≈ 227ms（1000/4.4）。 */
    const val SYLLABLE_MS = 227

    /** 数字念得比汉字快一点（×0.85）。 */
    const val DIGIT_MS = 193

    /** 一个拉丁词 ≈ 385ms（1000/2.6）。 */
    const val WORD_MS = 385

    /** 缩写逐字母念，一字母 350ms。 */
    const val LETTER_MS = 350

    /** 句中标点停顿。 */
    const val MID_PAUSE_MS = 300

    /** 句末标点停顿。 */
    const val END_PAUSE_MS = 400

    /** 手写一个字 ≈ 55ms。 */
    const val CHAR_WRITE_MS = 55

    const val MIN_WRITE_MS = 450
    const val MAX_WRITE_MS = 7000

    /** 图类 op（分子式/函数图/受力图/动画/流程图）的预算：一次性出图后留出阅读时间。 */
    const val FIGURE_MS = 2200

    /** 书写要在旁白的这个比例处收尾，最后几个字落在已经写完的板上。 */
    const val WRITE_LEAD = 0.85

    const val MIN_SCALE = 0.35
    const val MAX_SCALE = 1.6

    /** 一段写完后停一下（player.js:9）。 */
    const val STEP_GAP_MS = 450

    /** 书写落后旁白时的追赶倍数。 */
    const val CATCH_UP = 2.5

    /** 开口 260ms 再落笔，让 TTS 先出声（沿用改版前的开场停顿）。 */
    const val LEAD_IN_MS = 260L

    const val MID_PAUSE = "，、：；,;:—–…"
    const val END_PAUSE = "。！？!?."
    const val SENTENCE_END = "。！？!?；;"
    const val CLOSERS = "”’」』）)】]\"'…"
}

/** 这段旁白要念多久（毫秒）。 */
internal fun estimateSpeechMs(say: String): Int {
    if (say.isBlank()) return 0
    var syllables = 0
    var digits = 0
    var words = 0
    var letters = 0
    var pauses = 0
    var i = 0
    while (i < say.length) {
        val c = say[i]
        when {
            isCjk(c) -> {
                syllables++
                i++
            }

            c.isDigit() -> {
                var j = i + 1
                while (j < say.length && (say[j].isDigit() || (say[j] == '.' && j + 1 < say.length && say[j + 1].isDigit()))) {
                    j++
                }
                digits += numberSyllables(say.substring(i, j))
                i = j
            }

            c.isLetter() -> {
                var j = i + 1
                while (j < say.length && (say[j].isLetter() || say[j] == '\'' || say[j] == '-')) j++
                val word = say.substring(i, j)
                if (spelledOut(word)) letters += word.length else words++
                i = j
            }

            c in BoardTiming.MID_PAUSE -> {
                pauses += BoardTiming.MID_PAUSE_MS
                i++
            }

            c in BoardTiming.END_PAUSE -> {
                pauses += BoardTiming.END_PAUSE_MS
                i++
            }

            c.isWhitespace() -> i++

            else -> {
                syllables += symbolSyllables(c)
                i++
            }
        }
    }
    return syllables * BoardTiming.SYLLABLE_MS +
        digits * BoardTiming.DIGIT_MS +
        words * BoardTiming.WORD_MS +
        letters * BoardTiming.LETTER_MS +
        pauses
}

/** 旁白切成念出来的句子：句末标点断句，收尾的引号留在本句（inline.js:357 captionSentences）。 */
internal fun splitSentences(say: String): List<String> {
    val out = ArrayList<String>()
    val current = StringBuilder()
    fun flush() {
        val sentence = current.toString().trim()
        if (sentence.isNotEmpty()) out.add(sentence)
        current.setLength(0)
    }
    var i = 0
    while (i < say.length) {
        val c = say[i]
        if (c == '\n') {
            flush()
            i++
            continue
        }
        current.append(c)
        val next = say.getOrNull(i + 1)
        val englishStop = c == '.' && next != null && next.isWhitespace() &&
            (say.getOrNull(i + 2)?.isUpperCase() == true)
        i++
        if (c in BoardTiming.SENTENCE_END || englishStop) {
            while (i < say.length && say[i] in BoardTiming.CLOSERS) {
                current.append(say[i])
                i++
            }
            flush()
        }
    }
    flush()
    if (out.isEmpty() && say.isNotBlank()) out.add(say.trim())
    return out
}

/** 一个 op 在时间轴上的两段：先逐字写完，再长强调笔画。 */
internal data class OpTiming(
    val op: BoardOp,
    val writeMs: Int,
    val strokeMs: Int,
    /** 归第几句旁白；-1 = 这一段不同步。 */
    val sentence: Int
) {
    val totalMs: Int get() = writeMs + strokeMs
}

/** 一段的时间轴。 */
internal class StepTiming(
    val speakMs: Int,
    val sentenceMs: List<Int>,
    val sentences: List<String>,
    val ops: List<OpTiming>
)

/** 播放位置：第几步、第几个 op、这个 op 的进度（0~1）。op 可以等于这一段 op 的数量，表示这段全写完。 */
internal data class BoardPosition(val step: Int, val op: Int, val progress: Float)

/** 一个 op 此刻该露多少：隐藏（chars < 0）/ 已写几个字 / 笔画画到几成 / 要不要画书写光标。 */
internal data class OpReveal(val chars: Int, val stroke: Float, val cursor: Boolean) {
    val visible: Boolean get() = chars >= 0

    companion object {
        val Hidden = OpReveal(-1, 0f, false)
    }
}

/** 逐字书写这一段的预算：可见长度 × 55ms，夹在 450~7000 之间（board-script.js:368-373）；图类一次性给 2200ms。 */
internal fun writeBudgetMs(op: BoardOp): Int = when (op.t) {
    BoardOp.TYPE_MOL, BoardOp.TYPE_PLOT, BoardOp.TYPE_FBD, BoardOp.TYPE_ANIM,
    BoardOp.TYPE_MERMAID, BoardOp.TYPE_FLOW -> BoardTiming.FIGURE_MS

    else -> {
        val length = opVisibleLength(op)
        (length * BoardTiming.CHAR_WRITE_MS).coerceIn(BoardTiming.MIN_WRITE_MS, BoardTiming.MAX_WRITE_MS)
    }
}

/**
 * 强调笔画的毫秒数：一笔直线最短，圈一整圈最长。aha 给 mark 类 op 的预算是固定 600ms
 * （board-script.js:370），我们的强调 op 自带文字，所以文字走 55ms/字的预算，笔画另算这一段。
 */
internal fun strokeMs(type: String): Int = when (type) {
    BoardOp.TYPE_UNDERLINE -> 260
    BoardOp.TYPE_HIGHLIGHT -> 300
    BoardOp.TYPE_WAVE -> 520
    BoardOp.TYPE_CIRCLE -> 600
    else -> 0
}

/** aha 的 opVisibleLength：这个 op 算「要写多少个字」。 */
private fun opVisibleLength(op: BoardOp): Int = when (op.t) {
    BoardOp.TYPE_FORMULA -> minOf(80, op.text.length)
    BoardOp.TYPE_TITLE, BoardOp.TYPE_HEADING, BoardOp.TYPE_PARAGRAPH, BoardOp.TYPE_BULLET -> op.text.length
    else -> 60
}

/**
 * 一段的时间轴。voiceOn = false 时不追旁白，按自然速度写。
 *
 * 同步规则（board-script.js:179-194 + 409-439）：一段里只要有一个 op 带了 at，
 * 其余 op 按前值顺延；每句的 op 只在这一句的时间窗里写，写完收在这一句的 85% 处。
 */
internal fun stepTiming(step: BoardStep, voiceOn: Boolean): StepTiming {
    val sentences = splitSentences(step.say)
    val sentenceMs = sentences.map { estimateSpeechMs(it) }
    val speakMs = if (voiceOn) sentenceMs.sum() else 0
    val lastSentence = (sentences.size - 1).coerceAtLeast(0)

    // 顺延补齐 at：一旦有 op 指定了第几句，后续 op 至少跟到这里（board-script.js:182-189）
    val owners: List<Int> = if (speakMs > 0 && sentences.size > 1 && step.ops.any { it.at >= 0 }) {
        var current = 0
        step.ops.map {
            current = max(current, it.at.coerceIn(0, lastSentence))
            current
        }
    } else {
        step.ops.map { -1 }
    }

    val base = step.ops.mapIndexed { index, op ->
        OpTiming(op, writeBudgetMs(op), strokeMs(op.t), owners[index])
    }

    if (base.none { it.sentence >= 0 }) {
        // 不同步：整段统一缩放，让书写收尾落在旁白的 85% 处
        val total = base.sumOf { it.writeMs }.toDouble()
        val target = if (speakMs > 0) speakMs * BoardTiming.WRITE_LEAD else total
        val scale = writeScale(target, total)
        return StepTiming(
            speakMs = speakMs,
            sentenceMs = sentenceMs,
            sentences = sentences,
            ops = base.map { it.copy(writeMs = (it.writeMs * scale).roundToInt()) }
        )
    }

    // 同步：每句的 op 只在属于这一句的时间窗里写
    val stretch = if (sentenceMs.sum() > 0) speakMs.toDouble() / sentenceMs.sum() else 1.0
    val starts = DoubleArray(sentences.size)
    var passed = 0.0
    for (i in sentences.indices) {
        starts[i] = passed * stretch
        passed += sentenceMs[i]
    }
    val scaled = base.map { it.writeMs.toDouble() }.toMutableList()
    var first = 0
    while (first < base.size) {
        var end = first
        while (end < base.size && base[end].sentence == base[first].sentence) end++
        val owner = base[first].sentence
        val until = if (end < base.size) starts[base[end].sentence] else speakMs.toDouble()
        val room = (until - starts[owner]).coerceAtLeast(1.0) * BoardTiming.WRITE_LEAD
        val scale = writeScale(room, scaled.subList(first, end).sum())
        for (i in first until end) scaled[i] *= scale
        first = end
    }
    return StepTiming(
        speakMs = speakMs,
        sentenceMs = sentenceMs,
        sentences = sentences,
        ops = base.mapIndexed { index, op -> op.copy(writeMs = scaled[index].roundToInt()) }
    )
}

private fun writeScale(target: Double, total: Double): Double =
    if (total > 0) (target / total).coerceIn(BoardTiming.MIN_SCALE, BoardTiming.MAX_SCALE) else 1.0

/**
 * 一段的书写时钟：给一个已经跑过的毫秒数，回一个播放位置。
 * 同步段里书写不会跑到还没念到的那句前面（player.js:138-159）。
 */
internal class StepClock(private val stepIndex: Int, private val timing: StepTiming) {

    private val durations = timing.ops.map { it.totalMs }
    private val synced = timing.ops.any { it.sentence >= 0 }
    /** 这一段的时间轴总长：念完/写完取长的那个，末尾再停一下（board-script.js:438 durationMs）。 */
    val totalMs: Int = max(timing.speakMs, durations.sum()) + BoardTiming.STEP_GAP_MS

    private var lastElapsed = 0
    private var written = 0.0

    fun positionAt(elapsedMs: Int): BoardPosition {
        val clock = elapsedMs.coerceIn(0, totalMs)
        // 走到这一段的时间轴末端，就是全写完了（包括「跳过书写」直接跳到末尾）
        if (clock >= totalMs) return BoardPosition(stepIndex, durations.size, 1f)
        val speechDone = clock >= timing.speakMs
        val writeTime = writingTime(clock, sentenceAt(clock, speechDone), speechDone)
        var acc = 0.0
        for (index in durations.indices) {
            val end = acc + durations[index]
            if (writeTime < end || index == durations.lastIndex) {
                val local = if (durations[index] <= 0) 1f else ((writeTime - acc) / durations[index]).toFloat()
                val progress = local.coerceIn(0f, 1f)
                if (progress >= 1f && index == durations.lastIndex) {
                    return BoardPosition(stepIndex, durations.size, 1f)
                }
                return BoardPosition(stepIndex, index, progress)
            }
            acc = end
        }
        return BoardPosition(stepIndex, durations.size, 1f)
    }

    /** 正在念第几句（旁白念完就停在最后一句）。 */
    private fun sentenceAt(clock: Int, speechDone: Boolean): Int {
        if (speechDone) return timing.sentenceMs.lastIndex.coerceAtLeast(0)
        val total = timing.sentenceMs.sum()
        if (timing.sentenceMs.size < 2 || total <= 0) return 0
        var passed = 0.0
        for (index in timing.sentenceMs.indices) {
            passed += timing.sentenceMs[index]
            if (clock.toDouble() < passed) return index
        }
        return timing.sentenceMs.lastIndex
    }

    /** 到此刻为止允许写多少毫秒：同步段被「念到哪」卡住，落后就用 2.5 倍追。 */
    private fun writingTime(clock: Int, sentence: Int, speechDone: Boolean): Double {
        if (!synced) return clock.toDouble()
        val delta = (clock - lastElapsed).coerceAtLeast(0)
        lastElapsed = clock
        val reached = if (speechDone) Int.MAX_VALUE else sentence
        var allowed = 0
        var cap = 0.0
        while (allowed < durations.size && timing.ops[allowed].sentence <= reached) {
            cap += durations[allowed]
            allowed++
        }
        var current = 0
        var end = durations.firstOrNull()?.toDouble() ?: 0.0
        while (current < durations.size - 1 && written >= end) {
            current++
            end += durations[current]
        }
        val behind = written < cap &&
            timing.ops[(allowed - 1).coerceAtLeast(0)].sentence > timing.ops[current].sentence
        written = max(written, minOf(written + delta * (if (behind) BoardTiming.CATCH_UP else 1.0), cap))
        return written
    }
}

/** 位置 → 某个 op 露出多少（Board.jsx:17-24 + 本工程的「先写字再画线」两段式）。 */
internal fun revealOf(position: BoardPosition, stepIndex: Int, timing: StepTiming, opIndex: Int): OpReveal {
    val timingOfOp = timing.ops.getOrNull(opIndex) ?: return OpReveal.Hidden
    val length = timingOfOp.op.text.length
    val full = OpReveal(length, 1f, false)
    if (stepIndex < position.step) return full
    if (stepIndex > position.step) return OpReveal.Hidden
    if (opIndex < position.op) return full
    if (opIndex > position.op) return OpReveal.Hidden

    val atMs = position.progress * timingOfOp.totalMs
    val chars = when {
        timingOfOp.writeMs <= 0 || atMs >= timingOfOp.writeMs -> length
        else -> charsAt(timingOfOp.op.text, timingOfOp.writeMs, atMs.toInt())
    }
    val stroke = if (timingOfOp.strokeMs <= 0) {
        1f
    } else {
        ((atMs - timingOfOp.writeMs) / timingOfOp.strokeMs).coerceIn(0f, 1f)
    }
    return OpReveal(chars, stroke, cursor = chars in 0 until length)
}

/**
 * 逐字进度 → 已写几个字。标点比普通字多占时间，但一个 op 的总时长不变：
 * 预算由 aha 的「可见长度 × 55ms」定，这里只是把它按字符权重分摊。
 */
internal fun charsAt(text: String, writeMs: Int, atMs: Int): Int {
    if (text.isEmpty() || writeMs <= 0 || atMs <= 0) return 0
    if (atMs >= writeMs) return text.length
    var budget = atMs.toDouble() / writeMs * text.fold(0.0) { sum, c -> sum + charWeight(c) }
    var visible = 0
    for (index in text.indices) {
        val weight = charWeight(text[index])
        if (budget < weight) break
        budget -= weight
        visible++
    }
    return visible
}

/** 标点停一下、换行停更久，普通字算一份。 */
private fun charWeight(c: Char): Double = when {
    c == '\n' -> 5.0
    c in "，。、；：！？,.;:!?—…" -> 3.5
    c == ' ' -> 1.6
    else -> 1.0
}

private fun isCjk(c: Char): Boolean =
    c in '\u4e00'..'\u9fff' || c in '\u3400'..'\u4dbf' || c in '\u3040'..'\u30ff' || c in '\uac00'..'\ud7af'

/** 「298」是二百九十八（5 音节），「2024」是二千零二十四。 */
private fun integerSyllables(value0: String): Int {
    val value = value0.trimStart('0').ifEmpty { "0" }
    if (value.length > 4) return value.length
    var count = 0
    var gap = false
    for (index in value.indices) {
        val place = value.length - 1 - index
        if (value[index] == '0') {
            gap = count > 0
            continue
        }
        if (gap) count++
        gap = false
        count += if (place == 0 || (place == 1 && index == 0 && value[index] == '1')) 1 else 2
    }
    return max(1, count)
}

/** 负号 1 音节 + 整数 + 「点」1 音节 + 小数逐位。 */
private fun numberSyllables(token: String): Int {
    val unsigned = token.removePrefix("-")
    val negative = unsigned != token
    val dot = unsigned.indexOf('.')
    val whole = if (dot >= 0) unsigned.substring(0, dot) else unsigned
    val fraction = if (dot >= 0) unsigned.substring(dot + 1) else ""
    return (if (negative) 1 else 0) +
        integerSyllables(whole) +
        (if (fraction.isNotEmpty()) 1 + fraction.length else 0)
}

/** DNA、kJ、ln 这类逐字母念。 */
private fun spelledOut(word: String): Boolean =
    word.length <= 4 && (word.none { it.isLowerCase() } || word.none { it.lowercaseChar() in "aeiouy" })

/** 符号念成几个音节（board-script.js:258-262 的常用子集）。 */
private fun symbolSyllables(c: Char): Int = when (c) {
    '×', '·', '⋅', '/', '+', '−', '→', '←', '∪', '∩', '∠', '°', '′', '″' -> 1
    '÷', '±', '=', '<', '>', '⇒', '↔', '⇔', '√', '∫', '∑', '∏', '∂', '∇', '∈', '⊂', '⊥', '∥', '²', '³' -> 2
    '≈', '≠', '≡', '∝', '%', '‰', '∛', '∞', '∉', '△' -> 3
    '≤', '≥' -> 4
    else -> when {
        c in 'Α'..'Ω' || c in 'α'..'ω' -> 2
        c in '\u00b9'..'\u208f' -> 1
        else -> 0
    }
}
