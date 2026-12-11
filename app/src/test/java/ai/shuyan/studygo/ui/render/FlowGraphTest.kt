package ai.shuyan.studygo.ui.render

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 流程图解析 + 分层（ui/render/FlowGraph.kt:66-203）。
 *
 * 依赖 app/build.gradle.kts 的
 * testOptions.unitTests.isReturnDefaultValues = true：
 * layout() 用 android.graphics.Paint 量文本（FlowGraph.kt:88），未开该开关时必抛
 * RuntimeException。开了之后 measureText 一律返回 0f，节点尺寸退化为 padding 宽度，
 * 但分层/方向/坐标顺序这些断言与文本宽度无关，因此是真断言。
 */
class FlowGraphTest {

    @Test
    fun blankOrNodeLessSourceHasNoLayout() {
        assertNull(FlowGraph.layout("", BASE_SIZE, 1080f))
        assertNull(FlowGraph.layout("   \n\t\n", BASE_SIZE, 1080f))
        assertNull(FlowGraph.layout("graph TD;", BASE_SIZE, 1080f))
    }

    @Test
    fun tooNarrowWidthHasNoLayout() {
        val source = "graph TD;A[开始]-->B[结束]"
        assertNull(FlowGraph.layout(source, BASE_SIZE, 0f))
        assertNull(FlowGraph.layout(source, BASE_SIZE, 1f))
    }

    @Test
    fun simpleChainIsLayeredTopToBottom() {
        val result = layout("graph TD;A[开始]-->B[中间]-->C[结束]")
        assertEquals(3, result.nodes.size)
        assertFalse(result.horizontal)
        assertEquals(0, layerOf(result, "开始"))
        assertEquals(1, layerOf(result, "中间"))
        assertEquals(2, layerOf(result, "结束"))
        assertTrue(node(result, "结束").centerY > node(result, "开始").centerY)
    }

    @Test
    fun branchMergePutsJoinIntoLastLayer() {
        val result = layout(
            "graph TD;A[开始]-->B[是];A[开始]-->C[否];B[是]-->D[结束];C[否]-->D[结束]"
        )
        assertEquals(4, result.nodes.size)
        assertEquals(4, result.edges.size)
        assertEquals(0, layerOf(result, "开始"))
        assertEquals(1, layerOf(result, "是"))
        assertEquals(1, layerOf(result, "否"))
        assertEquals(2, layerOf(result, "结束"))
    }

    @Test
    fun cycleIsCutInsteadOfLooping() {
        val result = layout("graph TD;A[甲]-->B[乙];B[乙]-->C[丙];C[丙]-->A[甲]")
        assertEquals(3, result.nodes.size)
        assertEquals(3, result.edges.size)
        assertEquals(0, layerOf(result, "甲"))
        assertEquals(1, layerOf(result, "乙"))
        assertEquals(2, layerOf(result, "丙"))
    }

    @Test
    fun graphLrLaysLayersAlongX() {
        val result = layout("graph LR;A[开始]-->B[结束]")
        assertEquals(2, result.nodes.size)
        assertTrue(result.horizontal)
        assertTrue(node(result, "结束").centerX > node(result, "开始").centerX)
        assertEquals(
            node(result, "开始").centerY.toDouble(),
            node(result, "结束").centerY.toDouble(),
            0.5
        )
    }

    @Test
    fun bracketOnlyLabelsChainVertically() {
        val result = layout("A[第一步]\nB[第二步]\nC[第三步]")
        assertEquals(3, result.nodes.size)
        assertEquals(2, result.edges.size)
        assertEquals(0, layerOf(result, "第一步"))
        assertEquals(1, layerOf(result, "第二步"))
        assertEquals(2, layerOf(result, "第三步"))
    }

    private fun layout(source: String): FlowLayout {
        val result = FlowGraph.layout(source, BASE_SIZE, 1080f)
        assertNotNull("layout returned null for: " + source, result)
        return result!!
    }

    private fun node(layout: FlowLayout, label: String): FlowNode =
        layout.nodes.first { it.label == label }

    private fun layerOf(layout: FlowLayout, label: String): Int = node(layout, label).layer

    private companion object {
        const val BASE_SIZE = 42f
    }
}
