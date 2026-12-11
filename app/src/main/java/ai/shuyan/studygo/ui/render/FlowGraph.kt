package ai.shuyan.studygo.ui.render

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.max
import kotlin.math.min

/* ---------------- 流程图 / 思维导图：分层布局 ---------------- */

/** 布局后的节点，坐标是像素。 */
internal class FlowNode(
    val label: String,
    val layer: Int,
    val centerX: Float,
    val centerY: Float,
    val halfWidth: Float,
    val halfHeight: Float
)

internal class FlowEdge(val from: Int, val to: Int, val label: String?)

internal class FlowLayout(
    val nodes: List<FlowNode>,
    val edges: List<FlowEdge>,
    val width: Float,
    val height: Float,
    val textSize: Float,
    val horizontal: Boolean
)

private const val MAX_NODES = 60
private const val NODE_LINE_SPACING = 2.0f

/**
 * 解析 mermaid 子集 + 分层布局：
 *   graph TD / graph LR 方向前缀
 *   A[标签] --> B[标签]、A -->|标注| B、A --> B --> C、纯 id（无标签）
 * 没有连线但有缩进的行按缩进建树（思维导图），完全没有连线时按出现顺序连成竖排链（向后兼容）。
 */
internal object FlowGraph {

    fun layout(source: String, baseTextSize: Float, maxWidth: Float): FlowLayout? {
        if (maxWidth <= 1f) return null
        val raw = parse(source)
        val ids = raw.labels.keys.toList()
        if (ids.isEmpty()) return null
        val index = HashMap<String, Int>(ids.size)
        ids.forEachIndexed { i, id -> index[id] = i }

        val edges = ArrayList<Triple<Int, Int, String?>>()
        raw.edges.forEach { (from, to, label) ->
            val a = index[from] ?: return@forEach
            val b = index[to] ?: return@forEach
            if (a != b) edges.add(Triple(a, b, label))
        }

        val layer = layerOf(ids.size, edges)
        val layers = ArrayList<MutableList<Int>>()
        for (v in 0 until ids.size) {
            while (layers.size <= layer[v]) layers.add(ArrayList())
            layers[layer[v]].add(v)
        }

        val measure = android.graphics.Paint().apply {
            isAntiAlias = true
            textSize = baseTextSize
        }
        val widest = raw.labels.values.maxOf { measure.measureText(it) }
        val padding = baseTextSize * 0.75f
        val nodeHeight = baseTextSize * NODE_LINE_SPACING
        val perLayer = layers.maxOf { it.size }
        val gapCross = baseTextSize * 1.1f
        val gapMain = baseTextSize * 2.0f
        val margin = baseTextSize * 0.8f

        val cap = ((maxWidth - margin * 2f - (perLayer - 1) * gapCross) / perLayer)
            .coerceAtLeast(baseTextSize * 2.4f)
        val nodeWidth = min(widest + padding * 2f, cap)
        var textSize = baseTextSize
        val fit = (nodeWidth - padding * 2f).coerceAtLeast(1f) / widest.coerceAtLeast(1f)
        if (fit < 1f) textSize = (baseTextSize * fit).coerceAtLeast(baseTextSize * 0.55f)

        val horizontal = raw.horizontal
        val layerSpan = layers.size
        val crossSpan = perLayer

        // TD：层沿 y 增长、同层沿 x 均分；LR：层沿 x 增长、同层沿 y 均分
        var totalWidth: Float
        var totalHeight: Float
        if (horizontal) {
            totalWidth = margin * 2f + layerSpan * nodeWidth + (layerSpan - 1) * gapMain
            totalHeight = margin * 2f + crossSpan * nodeHeight + (crossSpan - 1) * gapCross
        } else {
            totalWidth = margin * 2f + crossSpan * nodeWidth + (crossSpan - 1) * gapCross
            totalHeight = margin * 2f + layerSpan * nodeHeight + (layerSpan - 1) * gapMain
        }
        val scale = if (totalWidth > maxWidth) maxWidth / totalWidth else 1f
        totalWidth *= scale
        totalHeight *= scale

        fun px(value: Float) = value * scale

        val halfWidth = px(nodeWidth) / 2f
        val halfHeight = px(nodeHeight) / 2f
        val crossGap = px(gapCross)
        val mainGap = px(gapMain)
        val edge = px(margin)

        val placed = arrayOfNulls<FlowNode>(ids.size)
        layers.forEachIndexed { layerIndex, nodesInLayer ->
            val count = nodesInLayer.size
            val crossUsed = count * (if (horizontal) px(nodeHeight) else px(nodeWidth)) + (count - 1) * crossGap
            val crossStart = if (horizontal) {
                edge + (totalHeight - 2f * edge - crossUsed) / 2f
            } else {
                edge + (totalWidth - 2f * edge - crossUsed) / 2f
            }
            nodesInLayer.forEachIndexed { i, nodeIndex ->
                val mainPosition = if (horizontal) {
                    edge + layerIndex * (px(nodeWidth) + mainGap) + px(nodeWidth) / 2f
                } else {
                    edge + layerIndex * (px(nodeHeight) + mainGap) + px(nodeHeight) / 2f
                }
                val crossPosition = if (horizontal) {
                    crossStart + i * (px(nodeHeight) + crossGap) + px(nodeHeight) / 2f
                } else {
                    crossStart + i * (px(nodeWidth) + crossGap) + px(nodeWidth) / 2f
                }
                placed[nodeIndex] = FlowNode(
                    label = raw.labels.getValue(ids[nodeIndex]),
                    layer = layerIndex,
                    centerX = if (horizontal) mainPosition else crossPosition,
                    centerY = if (horizontal) crossPosition else mainPosition,
                    halfWidth = halfWidth,
                    halfHeight = halfHeight
                )
            }
        }

        val nodes = placed.map { it ?: return null }
        val flowEdges = edges.map { FlowEdge(it.first, it.second, it.third) }
        return FlowLayout(nodes, flowEdges, totalWidth, totalHeight, textSize * scale, horizontal)
    }

    /** DFS 剪掉回边保证成环不卡死，再按逆后序推最长路径分层。 */
    private fun layerOf(count: Int, edges: List<Triple<Int, Int, String?>>): IntArray {
        val out = Array(count) { ArrayList<Int>() }
        edges.forEachIndexed { i, e -> out[e.first].add(i) }
        val cut = BooleanArray(edges.size)
        val color = IntArray(count)
        val postOrder = ArrayList<Int>(count)

        fun dfs(v: Int) {
            color[v] = 1
            out[v].forEach { ei ->
                val u = edges[ei].second
                when (color[u]) {
                    0 -> dfs(u)
                    1 -> cut[ei] = true
                    else -> Unit
                }
            }
            color[v] = 2
            postOrder.add(v)
        }
        for (v in 0 until count) if (color[v] == 0) dfs(v)

        val layer = IntArray(count)
        for (k in postOrder.indices.reversed()) {
            val v = postOrder[k]
            out[v].forEach { ei ->
                if (!cut[ei]) {
                    val u = edges[ei].second
                    if (layer[u] < layer[v] + 1) layer[u] = layer[v] + 1
                }
            }
        }
        return layer
    }

    private fun parse(source: String): RawGraph {
        val labels = LinkedHashMap<String, String>()
        val edges = ArrayList<Triple<String, String, String?>>()
        var horizontal = false

        val chunks = ArrayList<String>()
        source.replace("\r", "").lines().forEach { line ->
            val text = line.trim()
            if (text.isEmpty()) return@forEach
            val lower = text.lowercase()
            if (lower.startsWith("flowchart") || lower.startsWith("graph")) {
                val prefix = if (lower.startsWith("flowchart")) 9 else 5
                val rest = text.substring(prefix).trim()
                val direction = rest.takeWhile { it.isLetter() }.uppercase()
                horizontal = direction == "LR" || direction == "RL"
                val tail = rest.substring(direction.length).trim().trimStart(';').trim()
                tail.split(';').forEach { piece -> if (piece.isNotBlank()) chunks.add(piece) }
                return@forEach
            }
            if (lower.startsWith("mindmap")) return@forEach
            text.split(';').forEach { piece -> if (piece.isNotBlank()) chunks.add(piece) }
        }

        val hasGraphSyntax = source.any { it == '[' || it == '(' || it == '{' || it == '>' || it == '|' }
        if (!hasGraphSyntax) {
            parseIndentTree(source)?.let { return it }
        }

        chunks.forEach { chunk ->
            var previous: String? = null
            chunk.split(ARROW).forEach { part ->
                var spec = part.trim()
                var edgeLabel: String? = null
                if (spec.startsWith("|")) {
                    val end = spec.indexOf('|', 1)
                    if (end > 1) {
                        edgeLabel = spec.substring(1, end).trim()
                        spec = spec.substring(end + 1).trim()
                    }
                }
                val node = readNodeSpec(spec) ?: return@forEach
                val nodeId = node.first
                val nodeLabel = node.second
                if (labels.size >= MAX_NODES && !labels.containsKey(nodeId)) return@forEach
                if (nodeLabel != null) {
                    labels[nodeId] = nodeLabel
                } else if (!labels.containsKey(nodeId)) {
                    labels[nodeId] = nodeId
                }
                previous?.let { from -> edges.add(Triple(from, nodeId, edgeLabel)) }
                previous = nodeId
            }
        }

        // 旧写法只有 [标签] 没有连线：按出现顺序接成竖排链
        if (edges.isEmpty() && labels.size >= 2) {
            val ids = labels.keys.toList()
            for (k in 0 until ids.size - 1) edges.add(Triple(ids[k], ids[k + 1], null))
        }
        return RawGraph(labels, edges, horizontal)
    }

    /** 缩进即层级（思维导图常用写法），没有连线也能长成树。 */
    private fun parseIndentTree(source: String): RawGraph? {
        val lines = source.replace("\r", "").lines().filter { it.isNotBlank() }
        if (lines.size < 2) return null
        val indented = lines.any { line ->
            val first = line.firstOrNull()
            first == ' ' || first == '\t'
        }
        if (!indented) return null

        val labels = LinkedHashMap<String, String>()
        val edges = ArrayList<Triple<String, String, String?>>()
        val stack = ArrayList<Pair<Int, String>>()
        var counter = 0
        lines.forEach { line ->
            if (counter >= MAX_NODES) return@forEach
            val indent = line.takeWhile { it == ' ' || it == '\t' }.length
            val text = line.trim().trimStart('-', '*', '·', '+', '#').trim()
            if (text.isEmpty()) return@forEach
            val id = "n" + counter
            counter += 1
            labels[id] = text
            while (stack.isNotEmpty() && stack.last().first >= indent) stack.removeAt(stack.size - 1)
            stack.lastOrNull()?.let { edges.add(Triple(it.second, id, null)) }
            stack.add(indent to id)
        }
        if (labels.size < 2) return null
        return RawGraph(labels, edges, false)
    }

    private fun readNodeSpec(spec: String): Pair<String, String?>? {
        val text = spec.trim().trimEnd(';').trim()
        if (text.isEmpty()) return null
        val bracket = text.indexOfFirst { it == '[' || it == '(' || it == '{' }
        if (bracket < 0) {
            val id = text.split(' ', '\t').firstOrNull { it.isNotEmpty() } ?: return null
            return id to null
        }
        val close = text.lastIndexOfAny(charArrayOf(']', ')', '}'))
        val rawLabel = if (close > bracket) {
            text.substring(bracket + 1, close).trim().trim('"', '\'')
        } else {
            ""
        }
        val rawId = text.substring(0, bracket).trim()
        val id = rawId.ifEmpty { rawLabel }
        if (id.isEmpty()) return null
        return id to rawLabel.ifEmpty { id }
    }

    private val ARROW = Regex("""-\.-+>|={2,}>|-{2,}>|-+>|={2,}|-{2,}""")
}

private class RawGraph(
    val labels: LinkedHashMap<String, String>,
    val edges: List<Triple<String, String, String?>>,
    val horizontal: Boolean
)

@Composable
fun NativeFlow(source: String, color: Color, modifier: Modifier = Modifier) {
    val density = LocalDensity.current
    BoxWithConstraints(modifier = modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        val maxWidthPx = if (constraints.maxWidth == Constraints.Infinity) {
            with(density) { 340.dp.toPx() }
        } else {
            constraints.maxWidth.toFloat()
        }
        val baseTextSize = with(density) { 15.sp.toPx() }
        val layout = remember(source, maxWidthPx, baseTextSize) {
            runCatching { FlowGraph.layout(source, baseTextSize, maxWidthPx) }.getOrNull()
        }
        val target = layout
        if (target == null || target.nodes.isEmpty()) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text(
                    text = source.trim(),
                    style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                    color = color
                )
            }
        } else {
            val paint = remember {
                android.graphics.Paint().apply { isAntiAlias = true }
            }
            Canvas(
                Modifier
                    .fillMaxWidth()
                    .height(with(density) { max(target.height, 40f).toDp() })
            ) {
                drawFlow(target, color, paint)
            }
        }
    }
}

private fun DrawScope.drawFlow(layout: FlowLayout, color: Color, paint: android.graphics.Paint) {
    val strokeWidth = max(layout.textSize * 0.11f, 1.4f)
    val arrowSize = layout.textSize * 0.75f
    val path = Path()

    layout.edges.forEach { edge ->
        val from = layout.nodes[edge.from]
        val to = layout.nodes[edge.to]
        val forward = if (layout.horizontal) {
            to.centerX >= from.centerX
        } else {
            to.centerY >= from.centerY
        }
        val start = if (layout.horizontal) {
            Offset(from.centerX + if (forward) from.halfWidth else -from.halfWidth, from.centerY)
        } else {
            Offset(from.centerX, from.centerY + if (forward) from.halfHeight else -from.halfHeight)
        }
        val end = if (layout.horizontal) {
            Offset(to.centerX - if (forward) to.halfWidth else -to.halfWidth, to.centerY)
        } else {
            Offset(to.centerX, to.centerY - if (forward) to.halfHeight else -to.halfHeight)
        }

        path.reset()
        path.moveTo(start.x, start.y)
        if (layout.horizontal) {
            val mid = (start.x + end.x) / 2f
            path.cubicTo(mid, start.y, mid, end.y, end.x, end.y)
        } else {
            val mid = (start.y + end.y) / 2f
            path.cubicTo(start.x, mid, end.x, mid, end.x, end.y)
        }
        drawPath(path, color.copy(alpha = 0.55f), style = Stroke(width = strokeWidth))
        if (layout.horizontal) {
            arrowHead(color.copy(alpha = 0.8f), end, if (forward) 1f else -1f, 0f, arrowSize)
        } else {
            arrowHead(color.copy(alpha = 0.8f), end, 0f, if (forward) 1f else -1f, arrowSize)
        }

        edge.label?.let { label ->
            if (label.isNotEmpty()) {
                paint.color = color.copy(alpha = 0.7f).toArgb()
                paint.textSize = layout.textSize * 0.82f
                paint.textAlign = android.graphics.Paint.Align.CENTER
                drawContext.canvas.nativeCanvas.drawText(
                    label,
                    (start.x + end.x) / 2f,
                    (start.y + end.y) / 2f - layout.textSize * 0.2f,
                    paint
                )
            }
        }
    }

    layout.nodes.forEach { node ->
        val topLeft = Offset(node.centerX - node.halfWidth, node.centerY - node.halfHeight)
        val boxSize = Size(node.halfWidth * 2f, node.halfHeight * 2f)
        val corner = CornerRadius(node.halfHeight * 0.42f)
        drawRoundRect(color.copy(alpha = 0.10f), topLeft, boxSize, corner)
        drawRoundRect(color.copy(alpha = 0.5f), topLeft, boxSize, corner, style = Stroke(width = strokeWidth))
        paint.color = color.toArgb()
        paint.textSize = layout.textSize
        paint.textAlign = android.graphics.Paint.Align.CENTER
        drawContext.canvas.nativeCanvas.drawText(
            node.label,
            node.centerX,
            node.centerY + layout.textSize * 0.35f,
            paint
        )
    }
}

private fun DrawScope.arrowHead(tint: Color, tip: Offset, dirX: Float, dirY: Float, size: Float) {
    val backX = tip.x - dirX * size
    val backY = tip.y - dirY * size
    val wingX = dirY * size * 0.55f
    val wingY = dirX * size * 0.55f
    drawLine(tint, tip, Offset(backX - wingX, backY - wingY), size * 0.22f)
    drawLine(tint, tip, Offset(backX + wingX, backY + wingY), size * 0.22f)
}
