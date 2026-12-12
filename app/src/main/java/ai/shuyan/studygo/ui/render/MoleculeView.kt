package ai.shuyan.studygo.ui.render

import ai.shuyan.studygo.core.motion.SgMotion
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * 分子式：2D 平面骨架式（CPK 配色 + 杂原子元素符号）/ 3D 球棍模型（两轴拖动旋转）。
 *
 * 配色自己定，**不跟随外部 textColor**：外部 textColor 只用来判断"我画在浅底还是深底上"
 * （聊天是 onSurface 深色 → 浅底；黑板是 chalk 浅色 → 深底）。
 * 元素文字颜色由原子底色算对比度决定，所以深绿黑板上也不会再出现"纯白字压纯白球"。
 */
@Composable
fun NativeMolecule(smiles: String, color: Color, modifier: Modifier = Modifier) {
    val mol = remember(smiles) { MoleculeModel.parse(smiles) }
    // 3D 要补隐式氢（球棍模型的棍），原子下标必须和坐标同源，所以整个模型一起换
    val model = remember(mol) { MoleculeModel.withHydrogens(mol) }
    val flat = remember(mol) { MoleculeModel.layout2d(mol) }
    // 浅底画深键、深底画浅键；黑板 chalk 亮度高，聊天 onSurface 亮度低
    val darkSurface = color.luminance() > 0.5f
    val ink = if (darkSurface) color.copy(alpha = 0.92f) else Color(0xFF3C4043)

    var is3d by remember { mutableStateOf(false) }
    var spin by remember { mutableStateOf(true) }
    var dragging by remember { mutableStateOf(false) }
    var yaw by remember { mutableFloatStateOf(0.7f) }
    var pitch by remember { mutableFloatStateOf(-0.18f) }

    // 松弛只在切到 3D 时才跑：2D 列表里不该为它付开销
    val solid = remember(model, is3d) {
        if (is3d) MoleculeModel.build3d(model) else emptyList()
    }

    // 缓慢自转（一圈 ≈ SPIN_TURN_MS），拖住时暂停，保证「跟手」
    LaunchedEffect(is3d, spin, dragging) {
        if (!is3d || !spin || dragging) return@LaunchedEffect
        var last = 0L
        while (true) {
            withFrameNanos { now ->
                if (last != 0L) {
                    yaw += (now - last) / 1_000_000_000f * (6.2832f / (SPIN_TURN_MS / 1000f))
                }
                last = now
            }
        }
    }

    Column(modifier = modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (is3d) "上下左右拖动旋转" else "平面结构式",
                style = MaterialTheme.typography.labelSmall,
                color = ink.copy(alpha = 0.55f)
            )
            Spacer(Modifier.width(8.dp))
            if (is3d) {
                MolChip(text = if (spin) "自转 开" else "自转 关", ink = ink) { spin = !spin }
                Spacer(Modifier.width(6.dp))
            }
            MolChip(text = if (is3d) "切换 2D" else "切换 3D", ink = ink) { is3d = !is3d }
        }

        if (!mol.ok) {
            // 解析不了就把原文摆出来，至少别留空白
            Text(
                text = smiles.ifBlank { "（空 SMILES）" },
                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                color = ink,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 14.dp)
            )
            return@Column
        }

        Canvas(
            Modifier
                .fillMaxWidth()
                .height(200.dp)
                .then(
                    if (is3d) {
                        Modifier.pointerInput(Unit) {
                            detectDragGestures(
                                onDragStart = { dragging = true },
                                onDragEnd = { dragging = false },
                                onDragCancel = { dragging = false }
                            ) { change, drag ->
                                change.consume()
                                yaw += drag.x / 150f
                                pitch = (pitch + drag.y / 150f).coerceIn(-1.45f, 1.45f)
                            }
                        }
                    } else {
                        Modifier
                    }
                )
        ) {
            if (is3d) {
                drawBallAndStick(model, solid, yaw, pitch, darkSurface)
            } else {
                drawSkeleton(mol, flat, darkSurface, ink)
            }
        }
    }
}

@Composable
private fun MolChip(text: String, ink: Color, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .background(ink.copy(alpha = 0.08f), RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(text = text, style = MaterialTheme.typography.labelSmall, color = ink.copy(alpha = 0.8f))
    }
}

/* ---------------- CPK 配色与半径 ---------------- */

/**
 * CPK 惯例：C 深灰、H 白、O 红、N 蓝、S 黄、P 橙、F/Cl/Br/I 绿系，其余中性灰蓝。
 * 半径按元素分大小（H 最小，S/P/卤素最大），球棍模型里一眼就能分出元素种类。
 */
private object MolStyle {
    private val INK_LIGHT = Color(0xFFFFFFFF)
    private val INK_DARK = Color(0xFF14181C)

    private val colors = mapOf(
        "H" to Color(0xFFFFFFFF),
        "C" to Color(0xFF3C4043),
        "N" to Color(0xFF448AFF),
        "O" to Color(0xFFFF5252),
        "S" to Color(0xFFFFD740),
        "P" to Color(0xFFFF9800),
        "B" to Color(0xFFFFB74D),
        "F" to Color(0xFF66BB6A),
        "Cl" to Color(0xFF43A047),
        "Br" to Color(0xFF2E7D32),
        "I" to Color(0xFF1B5E20),
        "Si" to Color(0xFF9575CD)
    )

    private val fallback = Color(0xFF78909C)

    fun color(symbol: String, darkSurface: Boolean): Color {
        val base = colors[symbol] ?: fallback
        // 深色背景上纯白球太扎眼，冷一点的白既像 CPK 的白球又不和粉笔字打架
        return if (darkSurface && symbol == "H") Color(0xFFE3EAF2) else base
    }

    fun radius(symbol: String): Float = when (symbol) {
        "H" -> 0.62f
        "C" -> 1.0f
        "N" -> 0.96f
        "O" -> 0.90f
        "S", "P" -> 1.16f
        "F", "Cl", "Br", "I" -> 1.08f
        else -> 1.05f
    }

    /** 元素符号用色：跟底色算 WCAG 对比度，谁高用谁 —— 白底深字、深底亮字。 */
    fun ink(fill: Color): Color =
        if (contrast(fill, INK_LIGHT) >= contrast(fill, INK_DARK)) INK_LIGHT else INK_DARK

    private fun contrast(a: Color, b: Color): Float {
        val la = a.luminance()
        val lb = b.luminance()
        return (maxOf(la, lb) + 0.05f) / (minOf(la, lb) + 0.05f)
    }
}

/* ---------------- 2D：平面骨架式 ---------------- */

private fun DrawScope.drawSkeleton(mol: Molecule, points: List<MolPoint>, dark: Boolean, ink: Color) {
    if (points.isEmpty()) return
    val w = size.width
    val h = size.height

    val minX = points.minOf { it.x }
    val maxX = points.maxOf { it.x }
    val minY = points.minOf { it.y }
    val maxY = points.maxOf { it.y }
    val spanX = (maxX - minX).coerceAtLeast(0.5f)
    val spanY = (maxY - minY).coerceAtLeast(0.5f)

    val textSize = (minOf(w, h) * 0.085f).coerceIn(15f, 34f)
    // 键线按 dp 给：深底粉笔线要更实（2.2dp），浅底细一档（1.7dp），端点一律圆头
    val bondWidth = (if (dark) BOND_DP_DARK else BOND_DP_LIGHT).dp.toPx()

    // 杂原子标签：字号按字符数缩，圆半径跟着「量出来的字宽」走 —— 单字 O 和双字 Cl 不会一般大
    val glyph = android.graphics.Paint().apply {
        isAntiAlias = true
        isFakeBoldText = true
    }

    /** 只有杂原子和带电原子压标签；C 只留圆点，H 默认不画（显式写进 SMILES 的才画）。 */
    fun needsLabel(atom: MolAtom): Boolean = atom.symbol != "C" || atom.charge != 0

    fun glyphSize(atom: MolAtom): Float = textSize * if (atom.symbol.length > 1) 0.68f else 0.94f

    fun labelRadius(atom: MolAtom): Float {
        if (!needsLabel(atom)) return 0f
        glyph.textSize = glyphSize(atom)
        return glyph.measureText(atom.symbol) * 0.5f + textSize * 0.16f
    }

    // 每帧只量一次：标签圆半径 + 键端留白（压在标签上的那头留「标签半径 + 1dp」，碳顶点不留，
    // 圆点会盖住线头）
    val labelRs = FloatArray(mol.atoms.size) { labelRadius(mol.atoms[it]) }
    val endGaps = FloatArray(mol.atoms.size) {
        if (needsLabel(mol.atoms[it])) labelRs[it] + 1.dp.toPx() else 0f
    }

    // 四周留白 12dp 起，再让最外圈的标签半径（和带电荷时的上标）也装得下，否则最外面的 O/Na 会顶出画布
    val pad = EDGE_PAD_DP.dp.toPx() + (labelRs.maxOrNull() ?: 0f) +
        (if (mol.atoms.any { it.charge != 0 }) textSize * 0.6f else 0f)
    // 两轴同时拟合（不溢出），再压一个最大放大倍率，免得三个原子的乙酸被拉满整屏
    val scale = minOf((w - pad * 2f) / spanX, (h - pad * 2f) / spanY)
        .coerceAtMost(minOf(w, h) * BASE_BOND_OF_MIN * MAX_ZOOM)
        .coerceAtLeast(6f)
    val midX = (maxX + minX) / 2f
    val midY = (maxY + minY) / 2f

    // 碳顶点圆点：直径 ≈ 0.16 键长，但别细到看不见
    val vertexR = (scale * 0.08f).coerceAtLeast(bondWidth * 0.55f)

    fun screen(i: Int): Offset {
        val p = points[i]
        return Offset(w / 2f + (p.x - midX) * scale, h / 2f - (p.y - midY) * scale)
    }

    // 键线：两端按原子标签半径收短，保证线不穿字
    fun trim(from: Offset, to: Offset, r1: Float, r2: Float): Pair<Offset, Offset>? {
        val dx = to.x - from.x
        val dy = to.y - from.y
        val len = sqrt(dx * dx + dy * dy)
        if (len < 1f) return null
        val ux = dx / len
        val uy = dy / len
        val start = Offset(from.x + ux * r1, from.y + uy * r1)
        val end = Offset(to.x - ux * r2, to.y - uy * r2)
        return if ((end - start).getDistance() < 2f) null else start to end
    }

    fun ringCenter(ring: List<Int>): Offset {
        var sx = 0f
        var sy = 0f
        ring.forEach {
            val p = screen(it)
            sx += p.x
            sy += p.y
        }
        return Offset(sx / ring.size, sy / ring.size)
    }

    // 每条键「唯一的」所属环；稠环共享边同时属于两个环 → null（共享键只画一条线，也没有唯一内侧）
    val bondRings: List<List<Int>?> = mol.bonds.map { bond ->
        var solo: List<Int>? = null
        var owners = 0
        for (ring in mol.rings) {
            if (ring.size < 3 || !ring.contains(bond.a) || !ring.contains(bond.b)) continue
            owners++
            if (owners == 1) solo = ring else break
        }
        if (owners == 1) solo else null
    }

    fun alternatingEdge(ring: List<Int>, a: Int, b: Int): Boolean {
        val n = ring.size
        for (k in 0 until n) {
            val p = ring[k]
            val q = ring[(k + 1) % n]
            if ((p == a && q == b) || (p == b && q == a)) return k % 2 == 0
        }
        return false
    }

    // 1) 每条键的轴线都画；双键/三键的内线在第 2 步补，不再把轴线换掉
    mol.bonds.forEach { bond ->
        if (bond.a !in mol.atoms.indices || bond.b !in mol.atoms.indices) return@forEach
        val seg = trim(
            screen(bond.a),
            screen(bond.b),
            endGaps[bond.a],
            endGaps[bond.b]
        ) ?: return@forEach
        drawLine(ink, seg.first, seg.second, bondWidth, StrokeCap.Round)
    }

    // 2) 双键/三键的内线、芳香键按凯库勒式隔一条补的内侧线：
    //    偏移 0.12~0.15 键长、缩短到 78%；芳香内侧线更短也更靠环心；环内一律朝环心
    mol.bonds.forEachIndexed { bi, bond ->
        val ring = bondRings[bi]
        val aromaticInner = bond.aromatic && bond.order <= 1 && ring != null &&
            alternatingEdge(ring, bond.a, bond.b)
        if (bond.order < 2 && !aromaticInner) return@forEachIndexed
        if (bond.a !in mol.atoms.indices || bond.b !in mol.atoms.indices) return@forEachIndexed

        val seg = trim(
            screen(bond.a),
            screen(bond.b),
            endGaps[bond.a],
            endGaps[bond.b]
        ) ?: return@forEachIndexed
        val dx = seg.second.x - seg.first.x
        val dy = seg.second.y - seg.first.y
        val len = sqrt(dx * dx + dy * dy)
        if (len < 2f) return@forEachIndexed
        val ux = dx / len
        val uy = dy / len
        val nx = -uy
        val ny = ux
        // 环内的那条一律朝环心；链上的双键固定往同一侧，不去和取代基抢位
        val inward = if (ring != null) {
            val c = ringCenter(ring)
            val mx = seg.first.x + ux * len * 0.5f
            val my = seg.first.y + uy * len * 0.5f
            if ((c.x - mx) * nx + (c.y - my) * ny >= 0f) 1f else -1f
        } else {
            1f
        }
        // 三键两侧各一条；双键/芳香内侧线只有一条，长度按「轴线长 × 系数」取，两端对称收短
        val triple = bond.order >= 3
        val sides = if (triple) listOf(1f, -1f) else listOf(inward)
        val offset = scale * (when {
            triple -> TRIPLE_OFFSET
            aromaticInner -> AROMATIC_OFFSET
            else -> DOUBLE_OFFSET
        })
        val keep = len * 0.5f * (when {
            triple -> TRIPLE_LEN
            aromaticInner -> AROMATIC_LEN
            else -> DOUBLE_LEN
        })
        val w2 = (if (triple) bondWidth * 0.80f else bondWidth * 0.85f).coerceAtLeast(1.dp.toPx())
        val cx = seg.first.x + dx * 0.5f
        val cy = seg.first.y + dy * 0.5f
        sides.forEach { side ->
            val ox = nx * offset * side
            val oy = ny * offset * side
            drawLine(
                ink,
                Offset(cx - ux * keep + ox, cy - uy * keep + oy),
                Offset(cx + ux * keep + ox, cy + uy * keep + oy),
                w2,
                StrokeCap.Round
            )
        }
    }

    // 3) 原子：碳只留圆点（不标 C），杂原子压标签（元素色 + 符号 + 电荷），氢默认不画
    val chargePaint = android.graphics.Paint().apply {
        isAntiAlias = true
        textAlign = android.graphics.Paint.Align.CENTER
        isFakeBoldText = true
    }
    // 这里必须用限定写法：apply 里的裸 textSize 会被解析成外层的局部 val
    chargePaint.textSize = textSize * 0.50f
    glyph.textAlign = android.graphics.Paint.Align.CENTER

    mol.atoms.forEachIndexed { i, atom ->
        if (i >= points.size) return@forEachIndexed
        val p = screen(i)
        if (!needsLabel(atom)) {
            drawCircle(ink, vertexR, p)
            return@forEachIndexed
        }
        val r = labelRs[i]
        val fill = MolStyle.color(atom.symbol, dark)
        val labelInk = MolStyle.ink(fill)
        drawCircle(fill, r, p)
        drawCircle(labelInk.copy(alpha = 0.30f), r, p, style = Stroke(1.dp.toPx()))
        glyph.color = labelInk.toArgb()
        glyph.textSize = glyphSize(atom)
        drawContext.canvas.nativeCanvas.drawText(atom.symbol, p.x, p.y + glyph.textSize * 0.36f, glyph)
        if (atom.charge != 0) {
            val magnitude = abs(atom.charge)
            val sign = if (atom.charge > 0) "+" else "−"
            // 电荷摆在标签圆外的右上角，颜色跟键一样取 ink：圆里塞不下，
            // 而一旦落到圆外，标签字色（可能是白的）在浅底上就看不见了
            val d = (r + textSize * 0.35f) * 0.72f
            chargePaint.color = ink.toArgb()
            drawContext.canvas.nativeCanvas.drawText(
                if (magnitude > 1) sign + magnitude else sign,
                p.x + d,
                p.y - d + chargePaint.textSize * 0.36f,
                chargePaint
            )
        }
    }
}

/* ---------------- 3D：球棍模型 ---------------- */

private fun DrawScope.drawBallAndStick(
    mol: Molecule,
    coords: List<MolPoint3>,
    yaw: Float,
    pitch: Float,
    dark: Boolean
) {
    if (coords.isEmpty()) return
    val projected = MoleculeModel.project3d(coords, yaw, pitch)
    val w = size.width
    val h = size.height
    var extent = 0.35f
    projected.forEach {
        if (abs(it.x) > extent) extent = abs(it.x)
        if (abs(it.y) > extent) extent = abs(it.y)
    }
    // 透视后半径落在 [0.8,1.2]，留 0.12 余量给球径
    val scale = ((minOf(w, h) * 0.5f - 16f) / (extent * 1.12f)).coerceIn(10f, 260f)
    val cx = w / 2f
    val cy = h / 2f

    fun screen(p: MolProjected) = Offset(cx + p.x * scale, cy - p.y * scale)

    val ball = scale * 0.30f
    val radii = FloatArray(coords.size) { ball * MolStyle.radius(mol.atoms[it].symbol) }
    val stick = (ball * 0.46f).coerceAtLeast(2.5f)

    // 远 → 近：远的先画、更小更暗，近的压上来
    val order = ArrayList<Int>(coords.size + mol.bonds.size)
    coords.indices.forEach { order.add(it) }
    mol.bonds.indices.forEach { order.add(-1 - it) }
    order.sortBy { tag ->
        if (tag >= 0) projected[tag].depth
        else {
            val b = mol.bonds[-1 - tag]
            (projected[b.a].depth + projected[b.b].depth) / 2f
        }
    }

    for (tag in order) {
        if (tag >= 0) {
            val atom = mol.atoms[tag]
            val p = screen(projected[tag])
            val r = radii[tag]
            val d = projected[tag].depth
            val base = dim(MolStyle.color(atom.symbol, dark), (1f - d) * 0.35f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        lerp(base, Color.White, 0.42f),
                        base,
                        dim(base, 0.42f)
                    ),
                    center = Offset(p.x - r * 0.30f, p.y - r * 0.34f),
                    radius = r * 1.5f
                ),
                radius = r,
                center = p
            )
            drawCircle(MolStyle.ink(base).copy(alpha = 0.28f), r, p, style = Stroke(r * 0.07f))
            if (r >= 11f) {
                val paint = android.graphics.Paint().apply {
                    isAntiAlias = true
                    textAlign = android.graphics.Paint.Align.CENTER
                    isFakeBoldText = true
                    color = MolStyle.ink(base).copy(alpha = 0.9f).toArgb()
                    textSize = r * if (atom.symbol.length > 1) 0.72f else 1.0f
                }
                drawContext.canvas.nativeCanvas.drawText(
                    atom.symbol,
                    p.x,
                    p.y + paint.textSize * 0.36f,
                    paint
                )
            }
        } else {
            val bond = mol.bonds[-1 - tag]
            if (bond.a !in coords.indices || bond.b !in coords.indices) continue
            val pa = screen(projected[bond.a])
            val pb = screen(projected[bond.b])
            val ra = radii[bond.a]
            val rb = radii[bond.b]
            val mid = Offset((pa.x + pb.x) / 2f, (pa.y + pb.y) / 2f)
            val a2 = shrinkToward(pa, mid, ra * 0.68f)
            val b2 = shrinkToward(pb, mid, rb * 0.68f)
            val depth = (projected[bond.a].depth + projected[bond.b].depth) / 2f
            val dimF = (1f - depth) * 0.35f
            val ca = dim(MolStyle.color(mol.atoms[bond.a].symbol, dark), dimF)
            val cb = dim(MolStyle.color(mol.atoms[bond.b].symbol, dark), dimF)
            drawLine(ca, a2, mid, stick, StrokeCap.Round)
            drawLine(cb, mid, b2, stick, StrokeCap.Round)
            // 圆柱高光：沿垂直方向偏一点，棍子就有了体积感
            val dx = pb.x - pa.x
            val dy = pb.y - pa.y
            val len = sqrt(dx * dx + dy * dy).coerceAtLeast(0.01f)
            val nx = -dy / len * stick * 0.22f
            val ny = dx / len * stick * 0.22f
            drawLine(
                Color.White.copy(alpha = 0.16f),
                Offset(a2.x + nx, a2.y + ny),
                Offset(b2.x + nx, b2.y + ny),
                stick * 0.28f,
                StrokeCap.Round
            )
        }
    }
}

private fun shrinkToward(from: Offset, to: Offset, amount: Float): Offset {
    val dx = to.x - from.x
    val dy = to.y - from.y
    val len = sqrt(dx * dx + dy * dy)
    if (len <= amount || len < 0.01f) return to
    return Offset(from.x + dx / len * amount, from.y + dy / len * amount)
}

private fun dim(color: Color, amount: Float): Color =
    lerp(color, Color.Black, amount.coerceIn(0f, 0.85f))

/** 自转一圈的时长：借 SgMotion.BREATH 当节拍基准，不另造魔法数字。 */
private const val SPIN_TURN_MS = SgMotion.BREATH * 20

/* ---------------- 2D 骨架式的观感常量（长度类都按键长比例，不跟画布像素走） ---------------- */

/** 键线粗细：浅底 1.7dp、深底 2.2dp（粉笔线在深底上要更实）。 */
private const val BOND_DP_LIGHT = 1.7f
private const val BOND_DP_DARK = 2.2f

/** 结构式四周的最小留白。 */
private const val EDGE_PAD_DP = 12f

/** 以画布短边的 20% 作为「一根键」的基准长度，最大放大不超过它的 1.6 倍。 */
private const val BASE_BOND_OF_MIN = 0.20f
private const val MAX_ZOOM = 1.6f

/** 双键内线：离轴 0.135 键长、缩到轴线长的 78%。 */
private const val DOUBLE_OFFSET = 0.135f
private const val DOUBLE_LEN = 0.78f

/** 芳香内侧线：更短（66%）、更靠环心（0.155 键长）。 */
private const val AROMATIC_OFFSET = 0.155f
private const val AROMATIC_LEN = 0.66f

/** 三键：两侧各一条 0.115 键长、92% 长。 */
private const val TRIPLE_OFFSET = 0.115f
private const val TRIPLE_LEN = 0.92f
