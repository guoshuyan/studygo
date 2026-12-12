package ai.shuyan.studygo.feature.chat

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.LinkInteractionListener
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp

private const val FENCE = "```"
private val ORDERED = Regex("""^(\d{1,2}\.)\s+(.*)$""")

/**
 * 轻量 Markdown + 内联样式标签 → AnnotatedString。
 * 纯函数：不持 Compose 状态、不碰平台 API，可直接 JVM 单测。
 *
 * Markdown 子集：#/##/### 标题、**粗**、*斜* / _斜_、行内 `code`、
 * "- "/"* " 无序列表、"1. " 有序列表、"> " 引用、``` 围栏代码块（等宽 + 淡底色）、
 * [文字](https://…) 链接、裸 http(s):// 自动识别成链接。
 * 在此之上支持内联样式标签 {verb=value}内容{/}：
 *   {c=#e53935} 文字色 · {bg=#fff59d} 背景 · {s=1.3} 字号倍数(0.8~2.0)
 *   {b} 粗 · {i} 斜 · {u} 下划线；可嵌套，{/} 关闭最近一层。
 *
 * 链接只生成 [LinkAnnotation.Url]（主色 + 下划线），点击回调交给 [onOpenUrl]：传 null
 * 就一条链接都不生成、原样当文字，所以这个函数永远不碰系统 UriHandler（没浏览器也不会崩）。
 * 只认 http/https，其它 scheme（javascript: / tel: / file: …）按纯文本显示、不可点。
 * 围栏代码块与行内 `code` 走的是另一条输出路径，里面的 URL 不会变成链接。
 *
 * 容错：SgBlockParser 会把「{c=#hex} + $$公式$$ + {/}」切成 文本 / 块 / 文本 三段，
 * 标签因此常常只剩半边。所以合法但未闭合的标签**自动闭合到行尾**（标签本身不再露出，
 * 其后文字按该样式染色；标签后面什么都没有时整行跟着染色，与紧随的块同色），
 * 孤儿的 {/} 直接丢弃，只由标签组成的行整行丢掉。未知 verb / 非法值仍原样显示，
 * 绝不吞字、不抛异常。跨段落传递的颜色见 [pendingColorAtEnd]。
 */
fun markdownAnnotated(
    text: String,
    base: TextStyle,
    scheme: ColorScheme,
    mono: FontFamily = FontFamily.Monospace,
    onOpenUrl: ((String) -> Unit)? = null
): AnnotatedString {
    // 入口先做本地兜底格式化：修正模型没按 Markdown 写的中文习惯（围栏内部不动）
    val src = normalizeForDisplay(text)
    if (src.isEmpty()) return AnnotatedString("")
    val root = base.toSpanStyle()
    val code = SpanStyle(fontFamily = mono, background = scheme.surfaceContainerHigh)
    val inline = InlineCtx(code, linkRule(scheme, onOpenUrl))
    val out = AnnotatedString.Builder()
    val lines = src.split('\n')
    var inFence = false

    for (index in lines.indices) {
        val line = lines[index].trimEnd()
        val body = line.trimStart()
        val fenceMark = body.startsWith(FENCE)
        // 只剩样式标签的行（典型是孤儿的 {/}）整行丢掉：既不露字，也不留一个空行
        if (!inFence && !fenceMark && isTagOnlyLine(body)) continue
        // 首行被整行丢掉（孤儿标签）时不要留下一个开头的空行
        if (index > 0 && out.length > 0) out.append("\n")
        if (fenceMark) {
            inFence = !inFence
            continue
        }
        if (inFence) {
            span(out, line, root.merge(code))
            continue
        }
        val heading = when {
            body.startsWith("### ") -> 3
            body.startsWith("## ") -> 2
            body.startsWith("# ") -> 1
            else -> 0
        }
        if (heading > 0) {
            val scale = when (heading) {
                1 -> 1.5f
                2 -> 1.28f
                else -> 1.12f
            }
            val style = root.copy(
                fontSize = scaled(root.fontSize, scale),
                fontWeight = FontWeight.SemiBold
            )
            appendInline(out, body.substring(heading + 1), style, inline)
            continue
        }
        if (body.startsWith(">")) {
            span(out, "▎ ", root.copy(color = scheme.primary))
            appendInline(
                out,
                body.removePrefix(">").trimStart(),
                root.copy(color = scheme.onSurfaceVariant, fontStyle = FontStyle.Italic),
                inline
            )
            continue
        }
        if (body.startsWith("- ") || body.startsWith("* ")) {
            span(out, "• ", root.copy(color = scheme.primary))
            appendInline(out, body.substring(2), root, inline)
            continue
        }
        val ordered = ORDERED.matchEntire(body)
        if (ordered != null) {
            span(
                out,
                ordered.groupValues[1] + " ",
                root.copy(color = scheme.primary, fontWeight = FontWeight.Medium)
            )
            appendInline(out, ordered.groupValues[2], root, inline)
            continue
        }
        appendInline(out, body, root, inline)
    }
    return out.toAnnotatedString()
}

/**
 * 一段文本读完时「还没闭合的文字色」，[incoming] 是上一段传下来的颜色。
 *
 * SgBlockParser 会把 `{c=#hex}` + `$$公式$$` + `{/}` 切成三段，颜色标签落在文本段末尾：
 * 文本段自己只能把同一行染红，随后的渲染块要靠这个函数拿到的颜色上色，{/} 出现后再清掉。
 * 只认 SgMarkdown 自己支持的标签，未知 verb / 非法值当普通文字，不参与配对。
 */
fun pendingColorAtEnd(text: String, incoming: Color?): Color? {
    var color = incoming
    val nest = ArrayList<Color?>(4)
    var i = 0
    while (i < text.length) {
        if (text[i] == '{') {
            val tag = parseTag(text, i)
            if (tag != null) {
                when {
                    tag.verb == "/" -> color = if (nest.isEmpty()) null else nest.removeAt(nest.lastIndex)
                    isSupportedTag(tag) -> {
                        nest.add(color)
                        if (tag.verb == "c") color = hexColor(tag.value) ?: color
                    }
                    // 其它一律按字面量显示，不参与配对
                }
                i = tag.end
                continue
            }
        }
        i++
    }
    return color
}

/** 行内扫描：样式标签、Markdown 链接、裸 URL、粗体、行内代码、斜体；其余原样累积成一段。 */
private fun appendInline(
    out: AnnotatedString.Builder,
    src: String,
    style: SpanStyle,
    ctx: InlineCtx
) {
    // 段尾悬空的开标签（紧跟其后的是被切走的渲染块）：它管的就是块本身，
    // 所以同一行的前半截也按它的样式染色，否则只有块变色、前半行还是默认色。
    val tail = trailingOpenTag(src)
    if (tail != null) {
        val nested = tagStyle(tail, style)
        if (nested != null) {
            appendInline(out, src.substring(0, tail.start), nested, ctx)
            return
        }
    }

    val run = StringBuilder()
    var i = 0
    fun flush() {
        if (run.isNotEmpty()) {
            span(out, run.toString(), style)
            run.setLength(0)
        }
    }

    while (i < src.length) {
        val c = src[i]
        if (c == '{') {
            val tag = parseTag(src, i)
            if (tag != null) {
                if (tag.verb == "/") {
                    // 配对的 {/} 由上面的 substring 消费掉；走到这里都是孤儿，直接丢弃不显示
                    flush()
                    i = tag.end
                    continue
                }
                val nested = tagStyle(tag, style)
                if (nested != null) {
                    // 找不到配对就自动闭合到行尾（不吞字，也不再露出大括号）
                    val close = matchingClose(src, tag.end)
                    val bodyEnd = if (close >= 0) close else src.length
                    flush()
                    appendInline(out, src.substring(tag.end, bodyEnd), nested, ctx)
                    i = if (close >= 0) close + 3 else src.length
                    continue
                }
                // 未知 verb / 非法 hex / 越界字号：原样显示
                flush()
                span(out, src.substring(i, tag.end), style)
                i = tag.end
                continue
            }
        }
        // [文字](https://…)：只认 http/https，其它 scheme 不当链接，落到下面的原样输出
        if (!ctx.linksDisabled && c == '[' && (i == 0 || src[i - 1] != '!')) {
            val markdown = LINK_MARKDOWN.matchAt(src, i)
            val url = markdown?.groupValues?.get(2)?.let { trimUrlTail(it) }
            if (markdown != null && url != null && isWebUrl(url)) {
                flush()
                appendLink(out, markdown.groupValues[1], url, style, ctx)
                i += markdown.value.length
                continue
            }
        }
        // 裸 URL：只认 http(s)://，左邻不能是 ASCII 词/路径字符（"xhttps://" 不算链接）
        if (!ctx.linksDisabled && (c == 'h' || c == 'H') && startsWebUrl(src, i)) {
            val match = LINK_BARE.matchAt(src, i)
            val raw = match?.value
            val url = raw?.let { trimUrlTail(it) }
            if (raw != null && url != null && isWebUrl(url)) {
                flush()
                appendLink(out, url, url, style, ctx)
                // 砍掉的尾部标点（"。" 或多余的 ")"）回到正文，一个字都不吞
                run.append(raw, url.length, raw.length)
                i += raw.length
                continue
            }
        }
        if (src.startsWith("**", i)) {
            val close = src.indexOf("**", i + 2)
            if (close > i + 1) {
                flush()
                appendInline(
                    out,
                    src.substring(i + 2, close),
                    style.copy(fontWeight = FontWeight.Bold),
                    ctx
                )
                i = close + 2
                continue
            }
        }
        if (c == '`') {
            val close = src.indexOf('`', i + 1)
            if (close > i) {
                flush()
                // 行内代码整段原样输出、不参与链接识别，里面的 URL 因此不会变成链接
                span(out, src.substring(i + 1, close), style.merge(ctx.code))
                i = close + 1
                continue
            }
        }
        if ((c == '*' || c == '_') && !src.startsWith("**", i)) {
            val close = src.indexOf(c, i + 1)
            if (close > i + 1) {
                flush()
                appendInline(
                    out,
                    src.substring(i + 1, close),
                    style.copy(fontStyle = FontStyle.Italic),
                    ctx
                )
                i = close + 1
                continue
            }
        }
        run.append(c)
        i++
    }
    flush()
}

/** {verb} 或 {verb=value} 或 {/}；不是标签就返回 null（调用方原样输出）。 */
private class Tag(val verb: String, val value: String?, val start: Int, val end: Int)

private fun parseTag(src: String, start: Int): Tag? {
    if (src[start] != '{') return null
    val body = StringBuilder()
    var i = start + 1
    while (i < src.length && i - start <= 24) {
        val c = src[i]
        if (c == '}') {
            val raw = body.toString()
            if (raw == "/") return Tag("/", null, start, i + 1)
            val eq = raw.indexOf('=')
            val verb = if (eq >= 0) raw.substring(0, eq) else raw
            if (verb.isEmpty() || verb.any { it !in 'a'..'z' }) return null
            val value = if (eq >= 0) raw.substring(eq + 1) else null
            return Tag(verb, value, start, i + 1)
        }
        if (c == '{' || c == '\n') return null
        body.append(c)
        i++
    }
    return null
}

/** 行尾（trimEnd 后）恰好是一个合法开标签 → 返回它；用来补「标签被切到段尾」的染色。 */
private fun trailingOpenTag(src: String): Tag? {
    val end = src.trimEnd().length
    if (end == 0 || src[end - 1] != '}') return null
    var i = end - 1
    while (i >= 0 && src[i] != '{') i--
    if (i < 0) return null
    val tag = parseTag(src, i) ?: return null
    return if (tag.verb != "/" && tag.end == end) tag else null
}

/** 整行只有样式标签（如孤儿的 {/}）→ 整行丢掉；未知 verb 仍按字面量显示，不算纯标签行。 */
private fun isTagOnlyLine(body: String): Boolean {
    if (body.isEmpty()) return false
    var i = 0
    var sawTag = false
    while (i < body.length) {
        if (body[i].isWhitespace()) {
            i++
            continue
        }
        val tag = if (body[i] == '{') parseTag(body, i) else null
        if (tag == null || !isSupportedTag(tag)) return false
        sawTag = true
        i = tag.end
    }
    return sawTag
}

/** 返回与 depth 配对的 {/} 起点；没有配对返回 -1。 */
private fun matchingClose(src: String, from: Int): Int {
    var depth = 1
    var i = from
    while (i < src.length) {
        if (src[i] == '{') {
            val tag = parseTag(src, i)
            if (tag != null) {
                if (tag.verb == "/") {
                    depth--
                    if (depth == 0) return i
                } else {
                    depth++
                }
                i = tag.end
                continue
            }
        }
        i++
    }
    return -1
}

/** 空样式基准：只用来判断「这个标签我们认得且值合法」。 */
private val PLAIN = SpanStyle()

private fun isSupportedTag(tag: Tag): Boolean =
    tag.verb == "/" || tagStyle(tag, PLAIN) != null

private fun tagStyle(tag: Tag, style: SpanStyle): SpanStyle? = when (tag.verb) {
    "b" -> style.copy(fontWeight = FontWeight.SemiBold)
    "i" -> style.copy(fontStyle = FontStyle.Italic)
    "u" -> style.copy(textDecoration = TextDecoration.Underline)
    "c" -> hexColor(tag.value)?.let { style.copy(color = it) }
    "bg" -> hexColor(tag.value)?.let { style.copy(background = it) }
    "s" -> tag.value?.toFloatOrNull()
        ?.takeIf { it in 0.8f..2.0f }
        ?.let { style.copy(fontSize = scaled(style.fontSize, it)) }
    else -> null
}

private fun hexColor(raw: String?): Color? {
    val hex = raw?.trim()?.removePrefix("#") ?: return null
    val value = hex.toLongOrNull(16) ?: return null
    return when (hex.length) {
        6 -> Color(0xFF000000L or value)
        8 -> Color(value)
        else -> null
    }
}

private fun scaled(size: TextUnit, factor: Float): TextUnit {
    val base = if (size == TextUnit.Unspecified) 16f else size.value
    return (base * factor).sp
}

private fun span(out: AnnotatedString.Builder, text: String, style: SpanStyle) {
    if (text.isEmpty()) return
    out.pushStyle(style)
    out.append(text)
    out.pop()
}

/** 行内扫描共享的三样东西：行内代码样式、链接规则、「这次不认链接」。 */
private class InlineCtx(
    val code: SpanStyle,
    val link: LinkRule,
    val linksDisabled: Boolean = false
) {
    /**
     * 关掉链接识别。链接文字（label）必须用它：label 里再出现 URL 时按普通文字，
     * 否则「裸 URL 的 label 就是自己」会 appendInline ↔ appendLink 无限递归。
     */
    fun withoutLinks(): InlineCtx = InlineCtx(code, link, linksDisabled = true)
}

/** 链接外观与点击回调；[listener] 为 null 表示这份上下文不生成任何链接。 */
private class LinkRule(val styles: TextLinkStyles, val listener: LinkInteractionListener?)

/**
 * 链接被点 → 交给宿主传进来的 open。
 * 必须自己实现：LinkAnnotation.Url 的 listener 为空时 Compose 会退回 LocalUriHandler
 * （startActivity 抛 ActivityNotFoundException 就是崩溃），这里永远不走那条路。
 */
private class UrlTap(private val open: (String) -> Unit) : LinkInteractionListener {
    override fun onClick(link: LinkAnnotation) {
        val url = (link as? LinkAnnotation.Url)?.url ?: return
        open(url)
    }
}

/** 主色 + 下划线；按下加一层主色底。不做过渡动画，系统「移除动画」无需特判。 */
private fun linkRule(scheme: ColorScheme, onOpenUrl: ((String) -> Unit)?): LinkRule {
    val base = SpanStyle(color = scheme.primary, textDecoration = TextDecoration.Underline)
    return LinkRule(
        styles = TextLinkStyles(
            style = base,
            pressedStyle = base.copy(background = scheme.primary.copy(alpha = 0.16f))
        ),
        listener = onOpenUrl?.let { UrlTap(it) }
    )
}

private fun appendLink(
    out: AnnotatedString.Builder,
    label: String,
    url: String,
    style: SpanStyle,
    ctx: InlineCtx
) {
    if (label.isEmpty()) return
    // addLink 而不是 withLink：Builder.addLink(Url, start, end) 是稳定 API，
    // 且先把 label 写进去再标区间，label 里全是样式标签（长度为 0）时不会留下空链接
    val start = out.length
    appendInline(out, label, style, ctx.withoutLinks())
    val listener = ctx.link.listener ?: return
    if (out.length > start) {
        out.addLink(LinkAnnotation.Url(url, ctx.link.styles, listener), start, out.length)
    }
}

/** [文字](https://…)：label 不含方括号与换行，url 不含空格与圆括号。 */
private val LINK_MARKDOWN = Regex("""\[([^\[\]\n]{1,300})]\(\s*<?([^()\s<>]+)>?\s*\)""")

/**
 * 裸 URL：只吃 ASCII 的 URL 可见字符（RFC3986），所以遇到空格、中文、引号、
 * 反引号、`*`、括号外的标点就停；粘在尾部的标点再由 [trimUrlTail] 还回正文。
 */
private val LINK_BARE = Regex("""https?://[A-Za-z0-9\-._~:/?#@!&()+,;=%\x24]+""", RegexOption.IGNORE_CASE)

/** http(s) 链接吗（冒号后面确实有东西）。 */
private fun isWebUrl(url: String): Boolean {
    val lower = url.lowercase()
    val prefix = when {
        lower.startsWith("https://") -> 8
        lower.startsWith("http://") -> 7
        else -> return false
    }
    return url.length > prefix
}

/** i 处是裸链接吗：左邻不能是 ASCII 词/路径字符（xhttps://… 只是普通文字）。 */
private fun startsWebUrl(src: String, i: Int): Boolean {
    val head = src.regionMatches(i, "https://", 0, 8, ignoreCase = true) ||
        src.regionMatches(i, "http://", 0, 7, ignoreCase = true)
    if (!head) return false
    if (i == 0) return true
    val prev = src[i - 1]
    val asciiWord = prev.code < 128 && (
        prev.isLetterOrDigit() || prev == '/' || prev == '.' ||
            prev == '_' || prev == '-' || prev == '@'
        )
    return !asciiWord
}

/** 中文标点收尾会被正则一起吞掉，这里退回去：正文一个字都不少。 */
private const val URL_TAIL = ".,;:!?'\"`。，；：！？、）》」』】”’…"

private fun trimUrlTail(raw: String): String {
    var end = raw.length
    while (end > 0) {
        val c = raw[end - 1]
        if (c in URL_TAIL) {
            end--
            continue
        }
        // 右括号只在括号没配对时才还回去（维基那种 …(xxx) 要保留）
        if (c == ')' || c == ']') {
            val open = if (c == ')') '(' else '['
            val body = raw.substring(0, end)
            if (body.count { it == open } < body.count { it == c }) {
                end--
                continue
            }
        }
        break
    }
    return raw.substring(0, end)
}

