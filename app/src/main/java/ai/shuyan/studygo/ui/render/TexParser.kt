package ai.shuyan.studygo.ui.render

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.shuyan.studygo.ui.theme.SgFonts

/*
 * 公式渲染：LaTeX 子集 → 原生 Compose 排版（不引 WebView，也不引第三方渲染库）。
 *
 * 设计对齐参考项目 aha-tutor 的 src/ui/math.jsx：那边交给 KaTeX，但开着 throwOnError:false /
 * strict:'ignore'，所以写错命令不会炸整条式子，渲染不出来才退化成纯文本（math.jsx:26-31）。
 * 这里自己排版，同样的取向落成四条：
 *   1. 认不出的命令只丢命令名，紧跟的 {...} 参数照常渲染 —— 绝不把反斜杠吐到屏幕上；
 *   2. 花括号不配对只影响局部：不抛异常、不吞整行；
 *   3. 上下标里的内容也走完整解析（\text 放在下标里不能吐字面量），且 x_i^2 这种双标并到一个底数上；
 *   4. 字形颜色一律用传进来的 color（黑板粉笔色 / 聊天主色），内部不写死颜色。
 * KaTeX 的 \text{} 是文本模式：直立、保留半角空格、中文照排 —— 这里照办，中文另走正文字体。
 */

/** 公式节点：一个行内排版元素。 */
sealed interface Fx {
    /** 一段文字。italic 为 false 表示直立（\text / \mathrm / 运算符 / 定界符）。 */
    data class Txt(
        val text: String,
        val italic: Boolean = true,
        val bold: Boolean = false
    ) : Fx

    /** 分式：分子、分母各一串节点，内部还能再嵌上下标或分式。 */
    data class Frac(val num: List<Fx>, val den: List<Fx>) : Fx

    /** 根号：√ 加一条当横杠用的顶线。 */
    data class Sqrt(val body: List<Fx>) : Fx

    /** 顶标：overline 的横线、vec 的箭头。 */
    data class Over(val body: List<Fx>, val arrow: Boolean = false) : Fx

    /** 上下标。base 为空表示孤立的 _ 或 ^（照小号字排，不崩）。 */
    data class Script(val base: List<Fx>, val sub: List<Fx>? = null, val sup: List<Fx>? = null) : Fx
}

private const val BASE_SP = 22f
private const val SCRIPT_SCALE = 0.62f
private const val FRAC_SCALE = 0.92f
private const val MAX_DEPTH = 12

@Composable
fun NativeFormula(latex: String, color: Color, modifier: Modifier = Modifier) {
    val items = remember(latex) { TexParser.parse(latex) }
    val scroll = rememberScrollState()
    // 换了一条式子就从最左边开始看，别继承上一条的横向偏移
    LaunchedEffect(latex) { scroll.scrollTo(0) }

    // 公式块独占一行、绝不折行：Row 放在 horizontalScroll 里量到的是无限宽约束，内部 Text 因此
    // 永远不会自己换行（原来 Row 被气泡宽度卡死，长式子会在「=」和分式中间被挤成两行）。
    // 宽度够时 Row 被撑到 viewport 宽、Arrangement.Center 让短公式照样居中；超出时整行横向滑动。
    Box(
        modifier = modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val viewport = if (maxWidth.value.isFinite()) maxWidth else 0.dp
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier
                    .horizontalScroll(scroll)
                    .widthIn(min = viewport)
            ) {
                items.forEach { item -> FxNode(item, color, 1f) }
            }
        }
    }
}

@Composable
private fun FxNode(item: Fx, color: Color, scale: Float) {
    when (item) {
        is Fx.Txt -> FxText(item, color, scale)
        is Fx.Frac -> FxFraction(item, color, scale)
        is Fx.Sqrt -> Row(verticalAlignment = Alignment.CenterVertically) {
            // 根号用「√ + 顶线」拼：横杠和 \overline 共用一套画法
            FxText(Fx.Txt("√", italic = false), color, scale)
            FxOver(Fx.Over(item.body), color, scale)
        }

        is Fx.Over -> FxOver(item, color, scale)
        is Fx.Script -> FxScript(item, color, scale)
    }
}

@Composable
private fun FxText(item: Fx.Txt, color: Color, scale: Float) {
    if (item.text.isEmpty()) return
    // 中文（含 \text{} 里的中文）走正文字体并强制直立：衬线族缺中文字形会掉回系统字体，
    // 再叠 FontStyle.Italic 就是合成假斜体，正是用户说的「别扭」。西文变量仍用衬线 + 真斜体。
    val cjk = hasCjk(item.text)
    val family = if (cjk) SgFonts.mathText else SgFonts.math
    Text(
        text = item.text,
        color = color,
        style = MaterialTheme.typography.bodyLarge.copy(
            fontFamily = family,
            fontStyle = if (item.italic && !cjk) FontStyle.Italic else FontStyle.Normal,
            fontSize = sizeSp(scale),
            fontWeight = if (item.bold) FontWeight.Bold else FontWeight.Medium
        )
    )
}

@Composable
private fun FxScript(item: Fx.Script, color: Color, scale: Float) {
    val sub = item.sub
    val sup = item.sup
    val scriptScale = scale * SCRIPT_SCALE
    Row(verticalAlignment = Alignment.CenterVertically) {
        item.base.forEach { FxNode(it, color, scale) }
        Column(horizontalAlignment = Alignment.Start) {
            if (sup != null) {
                // 只有上标时往上抬；上下标同现时靠中叠成两层，靠 padding 占位所以不会和上下行重叠
                val lift = if (sub == null) 14.dp else 1.dp
                Row(Modifier.padding(bottom = lift)) {
                    sup.forEach { FxNode(it, color, scriptScale) }
                }
            }
            if (sub != null) {
                val drop = if (sup == null) 14.dp else 1.dp
                Row(Modifier.padding(top = drop)) {
                    sub.forEach { FxNode(it, color, scriptScale) }
                }
            }
        }
    }
}

@Composable
private fun FxFraction(item: Fx.Frac, color: Color, scale: Float) {
    val inner = scale * FRAC_SCALE
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        // 分子/分母各让 2dp：分数线贴字时中文勾、撇会被压住，看着发挤
        Row(modifier = Modifier.padding(bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            item.num.forEach { FxNode(it, color, inner) }
        }
        HorizontalDivider(
            modifier = Modifier.width(fracBarWidth(item)).padding(vertical = 1.dp),
            thickness = 1.5.dp,
            color = color
        )
        Row(modifier = Modifier.padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            item.den.forEach { FxNode(it, color, inner) }
        }
    }
}

@Composable
private fun FxOver(item: Fx.Over, color: Color, scale: Float) {
    // 顶标不缩字号（课本里 \overline{v} 与原字同号），只在上方留出画线/画箭头的空间
    val headroom = if (item.arrow) 5.dp else 1.dp
    Box(
        modifier = Modifier
            .drawBehind {
                val strokeWidth = 1.4.dp.toPx()
                val y = 1.2.dp.toPx()
                drawLine(color, Offset(0f, y), Offset(size.width, y), strokeWidth)
                if (item.arrow) {
                    val head = 3.2.dp.toPx()
                    val midX = size.width / 2f
                    drawLine(color, Offset(midX, y), Offset(midX - head, y + head * 1.2f), strokeWidth)
                    drawLine(color, Offset(midX, y), Offset(midX + head, y + head * 1.2f), strokeWidth)
                }
            }
            .padding(top = headroom)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            item.body.forEach { FxNode(it, color, scale) }
        }
    }
}

private fun sizeSp(scale: Float) = (BASE_SP * scale).coerceIn(9f, 32f).sp

private fun hasCjk(text: String) = text.any { it.code >= 0x2E80 }

/** 分数线宽度：写死一个值在分子一长时就露出两截，按内容字宽估（中文按双倍算）。 */
private fun fracBarWidth(item: Fx.Frac): Dp =
    (maxOf(fxWidth(item.num), fxWidth(item.den)) * 9f + 12f).coerceIn(28f, 220f).dp

/** 粗略字宽（以半角西文为单位），只用来定分数线的长度。 */
private fun fxWidth(nodes: List<Fx>): Float {
    var width = 0f
    for (node in nodes) {
        width += when (node) {
            is Fx.Txt -> {
                var w = 0f
                for (c in node.text) w += if (c.code >= 0x2E80) 1.9f else 1f
                w
            }

            is Fx.Frac -> maxOf(fxWidth(node.num), fxWidth(node.den))
            is Fx.Sqrt -> 1f + fxWidth(node.body)
            is Fx.Over -> fxWidth(node.body)
            is Fx.Script -> fxWidth(node.base) + SCRIPT_SCALE * (fxWidth(node.sub.orEmpty()) + fxWidth(node.sup.orEmpty()))
        }
    }
    return width
}

/* ---------------- 解析 ---------------- */

/** 解析时携带的样式：\mathrm{\mathbf{\mathit{ 都只是改这两个开关。 */
private data class FxStyle(val italic: Boolean = true, val bold: Boolean = false)

private object TexParser {

    /** 解析整条公式。任何输入都不抛异常，最坏退化成一段直立纯文本。 */
    fun parse(latex: String): List<Fx> {
        val cleaned = latex.trim().removePrefix("$$").removeSuffix("$$").replace("$", "").trim()
        if (cleaned.isEmpty()) return emptyList()
        return FxReader(cleaned).read(stopAtBrace = false, style = FxStyle(), depth = 0)
    }
}

private class FxReader(private val src: String) {
    private var pos = 0

    /** 读到结尾，或（stopAtBrace 时）读到配对的右花括号；右花括号一并吃掉。 */
    fun read(stopAtBrace: Boolean, style: FxStyle, depth: Int): List<Fx> {
        if (depth > MAX_DEPTH) {
            // 病态嵌套（几百层花括号）：不再递归，剩下的当纯文本，别把栈打爆
            val rest = src.substring(pos).replace("{", "").replace("}", "")
            pos = src.length
            return if (rest.isEmpty()) emptyList() else listOf(Fx.Txt(rest, style.italic, style.bold))
        }
        val out = ArrayList<Fx>()
        val buffer = StringBuilder()

        fun flush() {
            if (buffer.isEmpty()) return
            out.add(Fx.Txt(buffer.toString(), italic = style.italic, bold = style.bold))
            buffer.clear()
        }

        while (pos < src.length) {
            val c = src[pos]
            if (stopAtBrace && c == '}') {
                pos++
                flush()
                return out
            }
            when {
                c == '\\' -> {
                    // 命令节点要排在已读文字之后，所以先 flush
                    flush()
                    out.addAll(readCommand(style, depth))
                }

                c == '{' -> {
                    // 裸花括号只是分组，内容照常解析（只有 \text 才当字面）
                    flush()
                    pos++
                    out.addAll(read(stopAtBrace = true, style = style, depth = depth + 1))
                }

                c == '_' || c == '^' -> {
                    flush()
                    pos++
                    attachScript(out = out, isSup = c == '^', arg = readArgument(style, depth + 1))
                }

                c == '}' -> pos++ // 多余的右括号：丢掉一个字符，不吞整行

                else -> {
                    buffer.append(c)
                    pos++
                }
            }
        }
        flush()
        return out
    }

    /**
     * 把 _ / ^ 挂到上一个节点上。
     * x_i^2、x^2_i 这种双标要并进同一个 Script，否则会叠成两层字号。
     */
    private fun attachScript(out: MutableList<Fx>, isSup: Boolean, arg: List<Fx>) {
        val last = out.lastOrNull()
        if (last == null) {
            // 公式以 _ / ^ 开头：照小号字排，别丢内容
            out.add(if (isSup) Fx.Script(emptyList(), sup = arg) else Fx.Script(emptyList(), sub = arg))
            return
        }
        if (last is Fx.Script) {
            val slotFree = if (isSup) last.sup == null else last.sub == null
            out[out.lastIndex] = if (slotFree) {
                if (isSup) last.copy(sup = arg) else last.copy(sub = arg)
            } else {
                // 同一个标写了两次（x^2^3）：再套一层，读起来还是上标，不丢内容
                if (isSup) Fx.Script(listOf(last), sup = arg) else Fx.Script(listOf(last), sub = arg)
            }
            return
        }
        // 上一个节点当底数包进来：上下标要贴着这个字形的右下/右上角，由同一个节点统一排
        out[out.lastIndex] = if (isSup) Fx.Script(listOf(last), sup = arg) else Fx.Script(listOf(last), sub = arg)
    }

    /** 读一个参数：{...} 整组解析，否则只吃一个字符（\frac12 也是合法写法）。 */
    private fun readArgument(style: FxStyle, depth: Int): List<Fx> {
        skipSpaces()
        if (pos >= src.length || depth > MAX_DEPTH) return emptyList()
        return when (src[pos]) {
            '{' -> {
                pos++
                read(stopAtBrace = true, style = style, depth = depth)
            }

            '\\' -> readCommand(style, depth)
            else -> {
                val ch = src[pos]
                pos++
                listOf(Fx.Txt(ch.toString(), italic = style.italic, bold = style.bold))
            }
        }
    }

    /** 反斜杠命令。调用时 pos 指向反斜杠。 */
    private fun readCommand(style: FxStyle, depth: Int): List<Fx> {
        pos++ // 反斜杠
        if (pos >= src.length) return emptyList()
        if (!src[pos].isLetter()) {
            // 控制符：\{ \$ \% \, \; \! \\ 之类
            val ch = src[pos]
            pos++
            return when (ch) {
                ',', ':', ';', ' ' -> listOf(Fx.Txt(" ", italic = false))
                '!' -> emptyList()
                '\\' -> listOf(Fx.Txt(" ", italic = false))
                else -> listOf(Fx.Txt(ch.toString(), italic = false))
            }
        }
        val start = pos
        while (pos < src.length && src[pos].isLetter()) pos++
        val name = src.substring(start, pos)
        return when (name) {
            "frac", "dfrac", "tfrac" -> listOf(
                Fx.Frac(readArgument(style, depth + 1), readArgument(style, depth + 1))
            )

            "sqrt" -> {
                skipOptionalIndex()
                listOf(Fx.Sqrt(readArgument(style, depth + 1)))
            }

            "overline", "bar" -> listOf(Fx.Over(readArgument(style, depth + 1)))
            "vec", "overrightarrow" -> listOf(Fx.Over(readArgument(style, depth + 1), arrow = true))
            "text", "textrm", "mbox", "operatorname" -> listOf(
                Fx.Txt(readLiteral(), italic = false, bold = style.bold)
            )

            "textbf" -> listOf(Fx.Txt(readLiteral(), italic = false, bold = true))
            "mathrm" -> readArgument(style.copy(italic = false), depth + 1)
            "mathbf" -> readArgument(style.copy(italic = false, bold = true), depth + 1)
            "mathit" -> readArgument(style.copy(italic = true), depth + 1)
            // \left( \right) 只影响括号尺寸，这里尺寸统一，把符号摆上就行
            "left", "right", "big", "Big", "bigg", "Bigg", "bigl", "bigr", "Bigl", "Bigr" ->
                readDelimiter(style, depth)

            "quad" -> listOf(Fx.Txt("  ", italic = false))
            "qquad" -> listOf(Fx.Txt("    ", italic = false))
            "limits", "nolimits", "displaystyle", "textstyle", "scriptstyle", "rm", "bf" -> emptyList()
            else -> when {
                FxUpright.containsKey(name) -> listOf(Fx.Txt(FxUpright.getValue(name), italic = false))
                FxItalic.containsKey(name) -> listOf(Fx.Txt(FxItalic.getValue(name), italic = true))
                name in FxFunctions -> listOf(
                    Fx.Txt(if (nextWordFollows()) "$name " else name, italic = false)
                )

                // 认不出的命令：只丢命令名，紧跟的 {...} 参数照渲染
                else -> readUnknown(style, depth)
            }
        }
    }

    /** \left( 这类定界符：. 表示不画，\<cmd>（如 \{）交给命令分支取字面量。 */
    private fun readDelimiter(style: FxStyle, depth: Int): List<Fx> {
        skipSpaces()
        if (pos >= src.length) return emptyList()
        if (src[pos] == '\\') return readCommand(style, depth)
        val ch = src[pos]
        pos++
        return if (ch == '.') emptyList() else listOf(Fx.Txt(ch.toString(), italic = false))
    }

    private fun readUnknown(style: FxStyle, depth: Int): List<Fx> {
        skipSpaces()
        if (pos >= src.length) return emptyList()
        return if (src[pos] == '{') {
            pos++
            read(stopAtBrace = true, style = style, depth = depth + 1)
        } else {
            emptyList()
        }
    }

    /**
     * \text 走文本模式：整段字面收进来（保留半角空格），不解析命令；
     * 花括号只当分组去掉。没收口的 { 也把已读到的内容给出去。
     */
    private fun readLiteral(): String {
        skipSpaces()
        if (pos >= src.length) return ""
        if (src[pos] != '{') {
            val ch = src[pos]
            pos++
            return ch.toString()
        }
        pos++
        val sb = StringBuilder()
        var nesting = 0
        while (pos < src.length) {
            val ch = src[pos]
            pos++
            when {
                ch == '{' -> nesting++
                ch == '}' -> {
                    if (nesting == 0) return sb.toString()
                    nesting--
                }

                ch == '\\' -> while (pos < src.length && src[pos].isLetter()) pos++
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    /** \sqrt[3]{x} 的根指数：先跳过（这里不做根的指数排版），别把 "[3]" 露出来。 */
    private fun skipOptionalIndex() {
        skipSpaces()
        if (pos >= src.length || src[pos] != '[') return
        pos++
        while (pos < src.length && src[pos] != ']') pos++
        if (pos < src.length) pos++
    }

    private fun skipSpaces() {
        while (pos < src.length && src[pos].isWhitespace()) pos++
    }

    /** 函数名后面紧跟字母或命令时要留一个空格（\sin x 不能连成 sinx）。 */
    private fun nextWordFollows(): Boolean {
        var i = pos
        while (i < src.length && src[i].isWhitespace()) i++
        if (i >= src.length) return false
        return src[i].isLetter() || src[i] == '\\'
    }
}

/** 直立符号：运算符、关系符、箭头、大写希腊字母（数学里 \Delta 是直的）。 */
private val FxUpright = mapOf(
    "cdot" to "·", "times" to "×", "div" to "÷", "pm" to "±", "mp" to "∓", "ast" to "∗",
    "approx" to "≈", "neq" to "≠", "ne" to "≠", "leq" to "≤", "le" to "≤", "geq" to "≥", "ge" to "≥",
    "equiv" to "≡", "propto" to "∝", "sim" to "∼", "cong" to "≅", "ll" to "≪", "gg" to "≫",
    "to" to "→", "rightarrow" to "→", "leftarrow" to "←", "leftrightarrow" to "↔",
    "Rightarrow" to "⇒", "Leftarrow" to "⇐", "Leftrightarrow" to "⇔", "iff" to "⇔",
    "infty" to "∞", "angle" to "∠", "perp" to "⊥", "parallel" to "∥", "degree" to "°", "circ" to "∘",
    "ldots" to "…", "dots" to "…", "cdots" to "⋯",
    "Delta" to "Δ", "Gamma" to "Γ", "Theta" to "Θ", "Lambda" to "Λ", "Xi" to "Ξ", "Pi" to "Π",
    "Sigma" to "Σ", "Upsilon" to "Υ", "Phi" to "Φ", "Psi" to "Ψ", "Omega" to "Ω"
)

/** 斜体希腊字母：数学体。 */
private val FxItalic = mapOf(
    "alpha" to "α", "beta" to "β", "gamma" to "γ", "delta" to "δ", "epsilon" to "ε",
    "varepsilon" to "ε", "zeta" to "ζ", "eta" to "η", "theta" to "θ", "vartheta" to "ϑ",
    "iota" to "ι", "kappa" to "κ", "lambda" to "λ", "mu" to "μ", "nu" to "ν", "xi" to "ξ",
    "pi" to "π", "rho" to "ρ", "sigma" to "σ", "tau" to "τ", "upsilon" to "υ",
    "phi" to "φ", "varphi" to "φ", "chi" to "χ", "psi" to "ψ", "omega" to "ω"
)

/** 函数名：直立，后面接变量时补一个半角空格。 */
private val FxFunctions = setOf(
    "sin", "cos", "tan", "cot", "sec", "csc", "arcsin", "arccos", "arctan",
    "sinh", "cosh", "tanh", "log", "ln", "lg", "exp", "max", "min", "lim", "det"
)
