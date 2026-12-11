package ai.shuyan.studygo.core.render

/** 消息里的一段：普通文本，或一个需要渲染引擎的块。 */
sealed interface SgSegment {
    data class Text(val text: String) : SgSegment
    data class Block(val kind: String, val payload: String) : SgSegment
}

/**
 * 把模型输出切成「文本 + 渲染块」。支持：
 *   [三个反引号]sg:mol {"smiles":"CCO"}   围栏指令
 *   [两个美元符] x^2 + 1 [两个美元符]       独立公式
 * 行内公式暂按纯文本处理。
 */
object SgBlockParser {

    private const val TICK = "\u0060"

    /** 正则里 $ 是行尾锚点，拼 pattern 前必须先转义成字面美元符，否则 $$…$$ 永远匹配不到。 */
    private const val DOLLAR = "\\\$"

    private val fenceRegex = Regex(TICK.repeat(3) + "sg:([A-Za-z0-9_]+)[ \\t]*\\n?([\\s\\S]*?)" + TICK.repeat(3))
    private val displayMathRegex = Regex(DOLLAR.repeat(2) + "([\\s\\S]+?)" + DOLLAR.repeat(2))

    fun parse(raw: String): List<SgSegment> {
        if (raw.isBlank()) return emptyList()
        val result = mutableListOf<SgSegment>()

        val fences = mutableListOf<Pair<Int, Int>>()
        val matches = mutableListOf<Triple<Int, Int, SgSegment.Block>>()
        fenceRegex.findAll(raw).forEach { match ->
            val start = match.range.first
            val end = match.range.last + 1
            fences.add(start to end)
            matches.add(Triple(start, end, SgSegment.Block(match.groupValues[1], match.groupValues[2].trim())))
        }
        displayMathRegex.findAll(raw).forEach { match ->
            val start = match.range.first
            val end = match.range.last + 1
            // 落在 sg 围栏里的 $$…$$ 归围栏 payload 所有，不再单独成 formula 块（否则同一段内容渲染两次）
            if (fences.any { start < it.second && it.first < end }) return@forEach
            matches.add(Triple(start, end, SgSegment.Block("formula", match.groupValues[1].trim())))
        }
        matches.sortBy { it.first }

        var cursor = 0
        matches.forEach { triple ->
            val start = triple.first
            val end = triple.second
            val block = triple.third
            if (start > cursor) {
                val text = raw.substring(cursor, start).trim()
                if (text.isNotEmpty()) result.add(SgSegment.Text(text))
            }
            result.add(block)
            cursor = end
        }

        if (cursor < raw.length) {
            val tail = raw.substring(cursor).trim()
            if (tail.isNotEmpty()) result.add(SgSegment.Text(tail))
        }
        return result
    }

    fun hasBlocks(raw: String): Boolean = parse(raw).any { it is SgSegment.Block }
}
