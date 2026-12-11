package ai.shuyan.studygo.feature.chat

import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SgMarkdown：Markdown 子集 + {verb=value}…{/} 内联标签（feature/chat/SgMarkdown.kt:29-102）。
 * 只断言纯数据结构（AnnotatedString.text 与 spanStyles 的区间/样式），不碰 Compose 运行时。
 */
class SgMarkdownTest {

    private val scheme = lightColorScheme()
    private val base = TextStyle(fontSize = 16.sp, color = Color.Black)

    private fun spanOf(out: AnnotatedString, start: Int, end: Int): SpanStyle =
        out.spanStyles.first { it.start == start && it.end == end }.item

    @Test
    fun plainTextIsKeptVerbatim() {
        val out = markdownAnnotated("第一行\n第二行", base, scheme)
        assertEquals("第一行\n第二行", out.text)
    }

    @Test
    fun boldMarkdownProducesBoldSpan() {
        val out = markdownAnnotated("**加粗**普通", base, scheme)
        assertEquals("加粗普通", out.text)
        assertEquals(FontWeight.Bold, spanOf(out, 0, 2).fontWeight)
    }

    @Test
    fun headingScalesFontSize() {
        val out = markdownAnnotated("# 标题", base, scheme)
        assertEquals("标题", out.text)
        val heading = spanOf(out, 0, out.text.length)
        assertEquals(24.0, heading.fontSize.value.toDouble(), 0.01)
        assertEquals(FontWeight.SemiBold, heading.fontWeight)
    }

    @Test
    fun unorderedListGetsBulletMarker() {
        val out = markdownAnnotated("- 第一\n- 第二", base, scheme)
        assertEquals("• 第一\n• 第二", out.text)
        assertEquals(scheme.primary, spanOf(out, 0, 2).color)
    }

    @Test
    fun inlineCodeUsesMonospaceAndBackground() {
        val out = markdownAnnotated("用 `x` 表示", base, scheme)
        assertEquals("用 x 表示", out.text)
        val code = spanOf(out, 2, 3)
        assertEquals(FontFamily.Monospace, code.fontFamily)
        assertEquals(scheme.surfaceContainerHigh, code.background)
    }

    @Test
    fun colorTagAppliesHexColor() {
        val out = markdownAnnotated("{c=#e53935}红字{/}", base, scheme)
        assertEquals("红字", out.text)
        assertEquals(Color(0xFFE53935), spanOf(out, 0, 2).color)
    }

    @Test
    fun nestedTagsCombineStyles() {
        val out = markdownAnnotated("{c=#e53935}{b}重点{/}{/}", base, scheme)
        assertEquals("重点", out.text)
        val span = spanOf(out, 0, 2)
        assertEquals(Color(0xFFE53935), span.color)
        assertEquals(FontWeight.SemiBold, span.fontWeight)
    }

    @Test
    fun unclosedTagStaysLiteral() {
        assertEquals("{c=#e53935}红字", markdownAnnotated("{c=#e53935}红字", base, scheme).text)
        assertEquals("{b}没关", markdownAnnotated("{b}没关", base, scheme).text)
        assertEquals("{/}多余的关闭", markdownAnnotated("{/}多余的关闭", base, scheme).text)
    }
}
