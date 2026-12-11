package ai.shuyan.studygo.feature.chat

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * normalizeForDisplay：中文习惯兜底格式化（feature/chat/SgFormat.kt:28-76）。
 * 全部用精确相等断言：该函数是纯字符串变换，没有“大致正确”的灰区。
 */
class SgFormatTest {

    @Test
    fun alreadyCorrectMarkdownIsUntouched() {
        val raw = listOf(
            "## 结论",
            "- 先画受力图",
            "**粗体** 与 `x` 都在",
            "> 引用一句",
            "1. 有序条目"
        ).joinToString("\n")
        assertEquals(raw, normalizeForDisplay(raw))
    }

    @Test
    fun bulletGlyphsBecomeDash() {
        val raw = "· 先画受力图\n• 再列方程\n▪ 第三条\n● 第四条"
        assertEquals(
            "- 先画受力图\n- 再列方程\n- 第三条\n- 第四条",
            normalizeForDisplay(raw)
        )
    }

    @Test
    fun chineseOrderedPrefixesBecomeAsciiDots() {
        val raw = "1、判断方向\n2）代入数据\n(3) 检验单位\n１. 写答案\n4) 半角右括号"
        assertEquals(
            "1. 判断方向\n2. 代入数据\n3. 检验单位\n1. 写答案\n4. 半角右括号",
            normalizeForDisplay(raw)
        )
    }

    @Test
    fun crlfTrailingSpacesAndBlankRunsAreNormalized() {
        assertEquals("行A\n\n行B", normalizeForDisplay("行A\r\n\r\n\r\n\r\n\r\n行B   "))
    }

    @Test
    fun fenceInteriorIsPreservedByteForByte() {
        val raw = listOf(
            "· 外面",
            "```sg:mol",
            "{\"smiles\":\"CCO\"}   ",
            "· 围栏内不动",
            "1、围栏内不动",
            "",
            "```",
            "1、后面"
        ).joinToString("\n")
        val expected = listOf(
            "- 外面",
            "```sg:mol",
            "{\"smiles\":\"CCO\"}   ",
            "· 围栏内不动",
            "1、围栏内不动",
            "",
            "```",
            "1. 后面"
        ).joinToString("\n")
        assertEquals(expected, normalizeForDisplay(raw))
    }

    @Test
    fun emptyAndBlankInputGivesEmptyString() {
        assertEquals("", normalizeForDisplay(""))
        assertEquals("", normalizeForDisplay("   "))
        assertEquals("", normalizeForDisplay("   \n\n  "))
    }
}
