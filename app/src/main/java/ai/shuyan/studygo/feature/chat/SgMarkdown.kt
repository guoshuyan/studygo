package ai.shuyan.studygo.feature.chat

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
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
 * "- "/"* " 无序列表、"1. " 有序列表、"> " 引用、``` 围栏代码块（等宽 + 淡底色）。
 * 在此之上支持内联样式标签 {verb=value}内容{/}：
 *   {c=#e53935} 文字色 · {bg=#fff59d} 背景 · {s=1.3} 字号倍数(0.8~2.0)
 *   {b} 粗 · {i} 斜 · {u} 下划线；可嵌套，{/} 关闭最近一层。
 * 未闭合或格式错误一律原样显示，绝不吞字、不抛异常。
 */
fun markdownAnnotated(
    text: String,
    base: TextStyle,
    scheme: ColorScheme,
    mono: FontFamily = FontFamily.Monospace
): AnnotatedString {
    // 入口先做本地兜底格式化：修正模型没按 Markdown 写的中文习惯（围栏内部不动）
    val src = normalizeForDisplay(text)
    if (src.isEmpty()) return AnnotatedString("")
    val root = base.toSpanStyle()
    val code = SpanStyle(fontFamily = mono, background = scheme.surfaceContainerHigh)
    val out = AnnotatedString.Builder()
    val lines = src.split('\n')
    var inFence = false

    for (index in lines.indices) {
        val line = lines[index].trimEnd()
        if (index > 0) out.append("\n")
        val body = line.trimStart()
        if (body.startsWith(FENCE)) {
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
            appendInline(out, body.substring(heading + 1), style, mono, code)
            continue
        }
        if (body.startsWith(">")) {
            span(out, "▎ ", root.copy(color = scheme.primary))
            appendInline(
                out,
                body.removePrefix(">").trimStart(),
                root.copy(color = scheme.onSurfaceVariant, fontStyle = FontStyle.Italic),
                mono,
                code
            )
            continue
        }
        if (body.startsWith("- ") || body.startsWith("* ")) {
            span(out, "• ", root.copy(color = scheme.primary))
            appendInline(out, body.substring(2), root, mono, code)
            continue
        }
        val ordered = ORDERED.matchEntire(body)
        if (ordered != null) {
            span(
                out,
                ordered.groupValues[1] + " ",
                root.copy(color = scheme.primary, fontWeight = FontWeight.Medium)
            )
            appendInline(out, ordered.groupValues[2], root, mono, code)
            continue
        }
        appendInline(out, body, root, mono, code)
    }
    return out.toAnnotatedString()
}

/** 行内扫描：样式标签、粗体、行内代码、斜体；其余原样累积成一段。 */
private fun appendInline(
    out: AnnotatedString.Builder,
    src: String,
    style: SpanStyle,
    mono: FontFamily,
    code: SpanStyle
) {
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
                    flush()
                    span(out, "{/}", style)
                    i = tag.end
                    continue
                }
                val close = matchingClose(src, tag.end)
                val nested = tagStyle(tag, style)
                if (close >= 0 && nested != null) {
                    flush()
                    appendInline(out, src.substring(tag.end, close), nested, mono, code)
                    i = close + 3
                    continue
                }
                flush()
                span(out, src.substring(i, tag.end), style)
                i = tag.end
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
                    mono,
                    code
                )
                i = close + 2
                continue
            }
        }
        if (c == '`') {
            val close = src.indexOf('`', i + 1)
            if (close > i) {
                flush()
                span(out, src.substring(i + 1, close), style.merge(code))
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
                    mono,
                    code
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
private class Tag(val verb: String, val value: String?, val end: Int)

private fun parseTag(src: String, start: Int): Tag? {
    if (src[start] != '{') return null
    val body = StringBuilder()
    var i = start + 1
    while (i < src.length && i - start <= 24) {
        val c = src[i]
        if (c == '}') {
            val raw = body.toString()
            if (raw == "/") return Tag("/", null, i + 1)
            val eq = raw.indexOf('=')
            val verb = if (eq >= 0) raw.substring(0, eq) else raw
            if (verb.isEmpty() || verb.any { it !in 'a'..'z' }) return null
            val value = if (eq >= 0) raw.substring(eq + 1) else null
            return Tag(verb, value, i + 1)
        }
        if (c == '{' || c == '\n') return null
        body.append(c)
        i++
    }
    return null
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
