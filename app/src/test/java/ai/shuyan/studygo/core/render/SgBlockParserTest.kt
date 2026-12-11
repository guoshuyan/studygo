package ai.shuyan.studygo.core.render

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SgBlockParser：围栏 ```sg:kind``` 与 $$公式$$ 的切段行为。
 * 被测实现：core/render/SgBlockParser.kt:23-68。
 */
class SgBlockParserTest {

    private val tick3 = "```"

    @Test
    fun blankInputGivesNoSegments() {
        assertTrue(SgBlockParser.parse("").isEmpty())
        assertTrue(SgBlockParser.parse("  \n\t ").isEmpty())
        assertFalse(SgBlockParser.hasBlocks("   "))
    }

    @Test
    fun fenceBlockKeepsOrderAndTrimsPayload() {
        val raw = "看这个：\n" + tick3 + "sg:mol\nCCO\n" + tick3 + "\n先这样"
        val segments = SgBlockParser.parse(raw)
        assertEquals(3, segments.size)
        assertEquals(SgSegment.Text("看这个："), segments[0])
        assertEquals(SgSegment.Block("mol", "CCO"), segments[1])
        assertEquals(SgSegment.Text("先这样"), segments[2])
    }

    @Test
    fun displayMathBecomesFormulaBlock() {
        val segments = SgBlockParser.parse("求解 \$\$x^2+1\$\$ 即可")
        assertEquals(3, segments.size)
        assertEquals(SgSegment.Text("求解"), segments[0])
        assertEquals(SgSegment.Block("formula", "x^2+1"), segments[1])
        assertEquals(SgSegment.Text("即可"), segments[2])
    }

    @Test
    fun mathAndFenceAreSortedByPosition() {
        val segments = SgBlockParser.parse("\$\$F1\$\$\n" + tick3 + "sg:flow A-->B" + tick3)
        assertEquals(2, segments.size)
        assertEquals(SgSegment.Block("formula", "F1"), segments[0])
        assertEquals(SgSegment.Block("flow", "A-->B"), segments[1])
    }

    @Test
    fun everyMathBlockIsCaptured() {
        val segments = SgBlockParser.parse("\$\$a\$\$ 与 \$\$b\$\$")
        assertEquals(3, segments.size)
        assertEquals(SgSegment.Block("formula", "a"), segments[0])
        assertEquals(SgSegment.Text("与"), segments[1])
        assertEquals(SgSegment.Block("formula", "b"), segments[2])
    }

    @Test
    fun emptyFencePayloadIsStillABlock() {
        assertEquals(
            listOf(SgSegment.Block("mol", "")),
            SgBlockParser.parse(tick3 + "sg:mol" + tick3)
        )
    }

    @Test
    fun unclosedFenceAndMathStayAsText() {
        val fenceRaw = tick3 + "sg:mol CCO"
        val fenceSegments = SgBlockParser.parse(fenceRaw)
        assertEquals(1, fenceSegments.size)
        assertEquals(SgSegment.Text(fenceRaw), fenceSegments[0])

        val mathRaw = "\$\$x^2"
        val mathSegments = SgBlockParser.parse(mathRaw)
        assertEquals(1, mathSegments.size)
        assertEquals(SgSegment.Text(mathRaw), mathSegments[0])
    }

    @Test
    fun hasBlocksMatchesBlockPresence() {
        assertTrue(SgBlockParser.hasBlocks("\$\$x\$\$"))
        assertTrue(SgBlockParser.hasBlocks(tick3 + "sg:mol" + tick3))
        assertFalse(SgBlockParser.hasBlocks("纯文本没有块"))
    }
}
