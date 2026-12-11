package ai.shuyan.studygo.ui.render

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * 分子模型：SMILES 子集 → 原子/键图 → 2D 平面坐标 / 3D 坐标 → 透视投影。
 * 纯 Kotlin，不碰 Compose/Android，可直接 JVM 单测（见 MoleculeView 的绘制端）。
 */

/** 平面坐标，单位 = 键长 1.0。 */
data class MolPoint(val x: Float, val y: Float)

/** 三维坐标，单位 = 键长 1.0。 */
data class MolPoint3(val x: Float, val y: Float, val z: Float)

/** 透视投影结果：depth ∈ [0,1]，1 = 离观察者最近。 */
data class MolProjected(val x: Float, val y: Float, val depth: Float)

data class MolAtom(
    val symbol: String,
    val charge: Int = 0,
    val aromatic: Boolean = false,
    val bracketed: Boolean = false,
    val explicitH: Int = 0
)

data class MolBond(val a: Int, val b: Int, val order: Int = 1, val aromatic: Boolean = false)

data class Molecule(
    val atoms: List<MolAtom> = emptyList(),
    val bonds: List<MolBond> = emptyList(),
    /** 环：按顺序排好的环上原子下标，给 2D 内圈双线与 3D 平面环用。 */
    val rings: List<List<Int>> = emptyList(),
    val error: String? = null
) {
    val ok: Boolean get() = error == null && atoms.isNotEmpty()
}

object MoleculeModel {

    /** 补氢上限：超过就不再补隐式氢（只画重原子），2D 照旧显示。 */
    private const val MAX_ATOMS = 90

    /** 理想键长（模型单位）。 */
    private const val IDEAL = 1f

    /** 3D 松弛非键最小距离，约等于两球的可见间距。 */
    private const val MIN_GAP = 1.45f

    private const val RELAX_ITER = 120

    private val TWO_LETTER = setOf("Cl", "Br", "Si", "Na", "Li", "Ca", "Mg", "Zn", "Fe", "Cu", "Al", "Se")

    private val AROMATIC = mapOf('b' to "B", 'c' to "C", 'n' to "N", 'o' to "O", 'p' to "P", 's' to "S")

    /* ---------------- 解析 ---------------- */

    fun parse(smiles: String): Molecule {
        val src = smiles.trim()
        if (src.isEmpty()) return Molecule(error = "空 SMILES")

        val atoms = ArrayList<MolAtom>()
        val bonds = ArrayList<MolBond>()
        val ringFirst = HashMap<String, Int>()
        val ringOrder = HashMap<String, Int>()
        val branch = ArrayList<Int>()
        var prev = -1
        var pending = -1
        var i = 0

        while (i < src.length) {
            val c = src[i]
            when {
                c == '(' -> {
                    branch.add(prev)
                    i++
                }

                c == ')' -> {
                    prev = if (branch.isEmpty()) -1 else branch.removeAt(branch.size - 1)
                    i++
                }

                c == '.' -> {
                    prev = -1
                    pending = -1
                    i++
                }

                c == '-' || c == ':' || c == '/' || c == '\\' -> {
                    pending = 1
                    i++
                }

                c == '=' -> {
                    pending = 2
                    i++
                }

                c == '#' -> {
                    pending = 3
                    i++
                }

                c == '[' -> {
                    val end = src.indexOf(']', i + 1)
                    if (end < 0) return Molecule(atoms, bonds, error = "方括号未闭合")
                    val atom = parseBracket(src.substring(i + 1, end))
                    val idx = atoms.size
                    atoms.add(atom)
                    if (prev >= 0) bonds.add(MolBond(prev, idx, if (pending < 0) 1 else pending))
                    prev = idx
                    pending = -1
                    i = end + 1
                }

                c.isDigit() || c == '%' -> {
                    val label: String
                    val next: Int
                    if (c == '%') {
                        if (i + 2 >= src.length) return Molecule(atoms, bonds, error = "环标号不完整")
                        label = src.substring(i + 1, i + 3)
                        next = i + 3
                    } else {
                        label = c.toString()
                        next = i + 1
                    }
                    if (prev >= 0) {
                        val other = ringFirst[label]
                        if (other == null) {
                            ringFirst[label] = prev
                            ringOrder[label] = pending
                        } else {
                            val stored = ringOrder[label] ?: -1
                            val order = if (pending > 0) pending else if (stored > 0) stored else 1
                            val arom = pending < 0 && stored < 0 &&
                                atoms[prev].aromatic && atoms[other].aromatic
                            bonds.add(MolBond(other, prev, order, arom))
                            ringFirst.remove(label)
                            ringOrder.remove(label)
                        }
                    }
                    pending = -1
                    i = next
                }

                c.isUpperCase() -> {
                    val two = if (i + 1 < src.length) src.substring(i, i + 2) else ""
                    val sym = if (two.length == 2 && TWO_LETTER.contains(two)) two else c.toString()
                    val idx = atoms.size
                    atoms.add(MolAtom(normalize(sym)))
                    if (prev >= 0) bonds.add(MolBond(prev, idx, if (pending < 0) 1 else pending))
                    prev = idx
                    pending = -1
                    i += sym.length
                }

                c.isLowerCase() -> {
                    val idx = atoms.size
                    atoms.add(MolAtom(normalize(AROMATIC[c] ?: "C"), aromatic = true))
                    if (prev >= 0) {
                        val arom = pending < 0 && atoms[prev].aromatic
                        bonds.add(MolBond(prev, idx, if (pending < 0) 1 else pending, arom))
                    }
                    prev = idx
                    pending = -1
                    i++
                }

                else -> i++ // @ / 空格 / 手性标记一律跳过
            }
        }

        if (atoms.isEmpty()) return Molecule(error = "未识别到原子")
        // 再大也照样画 2D，只是 3D 不再补氢（见 withHydrogens），别为了体积退回成一行文字
        return Molecule(atoms, bonds, findRings(atoms.size, bonds))
    }

    /** [O-] / [Na+] / [nH] / [13CH3] 这类方括号原子：取元素、氢数、电荷。 */
    private fun parseBracket(inner: String): MolAtom {
        var i = 0
        while (i < inner.length && inner[i].isDigit()) i++ // 同位素
        while (i < inner.length && inner[i] == '@') i++ // 手性
        if (i >= inner.length) return MolAtom("C", bracketed = true)

        val symbol: String
        // 大写元素符号写进方括号就是不芳香的（[Na+] / [O-] / [CH3]），默认 false
        var aromatic = false
        if (inner[i].isLowerCase()) {
            symbol = normalize(AROMATIC[inner[i]] ?: "C")
            aromatic = true
            i++
        } else {
            val two = if (i + 1 < inner.length) inner.substring(i, i + 2) else ""
            symbol = if (two.length == 2 && TWO_LETTER.contains(two)) normalize(two) else normalize(inner[i].toString())
            i += symbol.length
        }

        var h = 0
        var charge = 0
        while (i < inner.length) {
            when (val ch = inner[i]) {
                'H' -> {
                    i++
                    var digits = 0
                    var count = 0
                    while (i < inner.length && inner[i].isDigit()) {
                        count = count * 10 + (inner[i] - '0')
                        digits++
                        i++
                    }
                    h = if (digits == 0) 1 else count
                }

                '+', '-' -> {
                    val sign = if (ch == '+') 1 else -1
                    var repeatTimes = 0
                    i++
                    var digits = 0
                    var value = 0
                    while (i < inner.length && inner[i] == ch) {
                        repeatTimes++
                        i++
                    }
                    while (i < inner.length && inner[i].isDigit()) {
                        value = value * 10 + (inner[i] - '0')
                        digits++
                        i++
                    }
                    charge = sign * if (digits > 0) value else (repeatTimes + 1)
                }

                ':' -> {
                    i++
                    while (i < inner.length && inner[i].isDigit()) i++
                }

                else -> i++
            }
        }
        return MolAtom(symbol, charge = charge, aromatic = aromatic, bracketed = true, explicitH = h)
    }

    private fun normalize(raw: String): String =
        if (raw.length <= 1) raw.uppercase() else raw.substring(0, 1).uppercase() + raw.substring(1).lowercase()

    /* ---------------- 环识别（生成树 + 回边） ---------------- */

    private fun findRings(atomCount: Int, bonds: List<MolBond>): List<List<Int>> {
        if (atomCount == 0) return emptyList()
        val adj = Array(atomCount) { ArrayList<Int>() }
        bonds.forEachIndexed { i, b ->
            adj[b.a].add(i)
            adj[b.b].add(i)
        }
        val parent = IntArray(atomCount) { -1 }
        val parentBond = IntArray(atomCount) { -1 }
        val depth = IntArray(atomCount) { -1 }
        val seen = BooleanArray(atomCount)
        for (root in 0 until atomCount) {
            if (seen[root]) continue
            seen[root] = true
            depth[root] = 0
            val queue = ArrayDeque<Int>()
            queue.add(root)
            while (queue.isNotEmpty()) {
                val u = queue.removeFirst()
                for (bi in adj[u]) {
                    val b = bonds[bi]
                    val v = if (b.a == u) b.b else b.a
                    if (!seen[v]) {
                        seen[v] = true
                        parent[v] = u
                        parentBond[v] = bi
                        depth[v] = depth[u] + 1
                        queue.add(v)
                    }
                }
            }
        }

        val rings = ArrayList<List<Int>>()
        bonds.forEachIndexed { bi, b ->
            if (parentBond[b.a] == bi || parentBond[b.b] == bi) return@forEachIndexed
            // 回边两端各自往公共祖先爬，左链顺序 + 右链逆序才是真正的环上相邻次序
            val left = ArrayList<Int>()
            val right = ArrayList<Int>()
            var u = b.a
            var v = b.b
            var guard = 0
            while (depth[u] > depth[v] && guard++ < atomCount) {
                left.add(u)
                u = parent[u]
            }
            while (depth[v] > depth[u] && guard++ < atomCount) {
                right.add(v)
                v = parent[v]
            }
            while (u != v && guard++ < atomCount * 2) {
                left.add(u)
                right.add(v)
                u = parent[u]
                v = parent[v]
            }
            if (u != v) return@forEachIndexed
            left.add(u)
            for (k in right.indices.reversed()) left.add(right[k])
            if (left.size in 3..12) rings.add(left)
        }
        return rings
    }

    /* ---------------- 2D 平面布局 ---------------- */

    /**
     * 标准骨架式布局：有环的连通块先把最小的环摆成正多边形（六元环即苯环观感），
     * 其余原子从环上/链首沿 120° 锯齿长出去；多个碎片（离子）从左到右排开。
     */
    fun layout2d(mol: Molecule): List<MolPoint> {
        val n = mol.atoms.size
        if (n == 0) return emptyList()
        val adj = Array(n) { ArrayList<Int>() }
        mol.bonds.forEach { b ->
            if (b.a in 0 until n && b.b in 0 until n) {
                adj[b.a].add(b.b)
                adj[b.b].add(b.a)
            }
        }
        val pos = Array(n) { MolPoint(0f, 0f) }
        val visited = BooleanArray(n)
        var cursor = 0f

        for (root in 0 until n) {
            if (visited[root]) continue
            val comp = ArrayList<Int>()
            val queue = ArrayDeque<Int>()
            queue.add(root)
            visited[root] = true
            while (queue.isNotEmpty()) {
                val u = queue.removeFirst()
                comp.add(u)
                for (v in adj[u]) if (!visited[v]) {
                    visited[v] = true
                    queue.add(v)
                }
            }
            layoutComponent(mol, comp, adj, pos)

            val minX = comp.minOf { pos[it].x }
            val maxX = comp.maxOf { pos[it].x }
            val shift = cursor - minX
            if (shift != 0f) comp.forEach { pos[it] = MolPoint(pos[it].x + shift, pos[it].y) }
            cursor += (maxX - minX) + 1.6f
        }
        return pos.toList()
    }

    private fun layoutComponent(
        mol: Molecule,
        comp: List<Int>,
        adj: Array<ArrayList<Int>>,
        pos: Array<MolPoint>
    ) {
        val inComp = comp.toHashSet()
        val local = BooleanArray(pos.size)
        val ring = mol.rings.firstOrNull { it.size in 3..8 && it.all { a -> a in inComp } }

        if (ring != null) {
            val k = ring.size
            val radius = 1f / (2f * sin(PI / k).toFloat())
            val start = if (k % 2 == 0) 0.0 else PI / 2.0
            ring.forEachIndexed { idx, atom ->
                val angle = start + 2.0 * PI * idx / k
                pos[atom] = MolPoint((radius * cos(angle)).toFloat(), (radius * sin(angle)).toFloat())
                local[atom] = true
            }
            val cx = ring.sumOf { pos[it].x.toDouble() }.toFloat() / k
            val cy = ring.sumOf { pos[it].y.toDouble() }.toFloat() / k
            val seeds = ring.map { atom ->
                atom to atan2f(pos[atom].y - cy, pos[atom].x - cx)
            }
            grow(adj, pos, local, seeds)
        } else {
            pos[comp[0]] = MolPoint(0f, 0f)
            local[comp[0]] = true
            grow(adj, pos, local, listOf(comp[0] to 0f))
        }

        // 兜底：理论上不会剩下未落位的原子，留下也不会叠在原点
        var fallbackX = comp.maxOf { pos[it].x } + IDEAL
        comp.forEach { atom ->
            if (!local[atom]) {
                pos[atom] = MolPoint(fallbackX, 0f)
                fallbackX += IDEAL * 0.9f
            }
        }
    }

    /**
     * 从已落位的种子按 BFS 铺骨架：相对入射方向 ±60° 交替 ⇒ 120° 锯齿链；
     * 一个原子挂多个分支时依次换 60/-60/180 方向，尽量不重叠。
     */
    private fun grow(
        adj: Array<ArrayList<Int>>,
        pos: Array<MolPoint>,
        local: BooleanArray,
        seeds: List<Pair<Int, Float>>
    ) {
        val queue = ArrayDeque<Triple<Int, Float, Int>>()
        seeds.forEach { queue.add(Triple(it.first, it.second, 0)) }
        var guard = 0
        while (queue.isNotEmpty() && guard++ < 4000) {
            val item = queue.removeFirst()
            val atom = item.first
            val inc = item.second
            val depth = item.third
            var k = 0
            for (nb in adj[atom]) {
                if (local[nb]) continue
                val sign = if (depth % 2 == 0) 1f else -1f
                val rel = when (k) {
                    0 -> sign * 60f
                    1 -> -sign * 60f
                    2 -> 180f
                    else -> sign * 120f
                }
                val angle = inc + (rel * PI / 180.0).toFloat()
                pos[nb] = MolPoint(
                    pos[atom].x + cos(angle) * IDEAL,
                    pos[atom].y + sin(angle) * IDEAL
                )
                local[nb] = true
                queue.add(Triple(nb, angle, depth + 1))
                k++
            }
        }
    }

    /* ---------------- 3D（球棍模型） ---------------- */

    /** 给 3D 补隐式氢：球棍模型没有氢就只是一串球，看不出元素分界。 */
    fun withHydrogens(mol: Molecule): Molecule {
        if (!mol.ok) return mol
        val n = mol.atoms.size
        val orders = IntArray(n)
        mol.bonds.forEach { b ->
            if (b.a in 0 until n) orders[b.a] += b.order
            if (b.b in 0 until n) orders[b.b] += b.order
        }
        val added = IntArray(n)
        for (i in 0 until n) {
            val a = mol.atoms[i]
            added[i] = if (a.bracketed) {
                a.explicitH
            } else {
                val v = valence(a)
                if (v <= 0) 0 else (v - orders[i]).coerceIn(0, 4)
            }
        }
        val total = added.sum()
        if (total == 0 || n + total > MAX_ATOMS) return mol

        val atoms = ArrayList<MolAtom>(n + total)
        atoms.addAll(mol.atoms)
        val bonds = ArrayList<MolBond>(mol.bonds.size + total)
        bonds.addAll(mol.bonds)
        for (i in 0 until n) {
            repeat(added[i]) {
                bonds.add(MolBond(i, atoms.size, 1))
                atoms.add(MolAtom("H"))
            }
        }
        return Molecule(atoms, bonds, mol.rings)
    }

    /**
     * 3D 坐标：2D 布局 + 非环原子轻微起伏做起点，再用「键长弹簧 + 非键斥力」松弛几十轮。
     * 不是真实构象搜索（离线做不了量化），但球棍模型看起来是立体的。
     */
    fun build3d(mol: Molecule): List<MolPoint3> {
        val flat = layout2d(mol)
        val n = flat.size
        if (n == 0) return emptyList()
        val inRing = BooleanArray(n)
        mol.rings.forEach { r -> r.forEach { if (it in 0 until n) inRing[it] = true } }

        val px = FloatArray(n)
        val py = FloatArray(n)
        val pz = FloatArray(n)
        for (i in 0 until n) {
            px[i] = flat[i].x
            py[i] = flat[i].y
            pz[i] = if (inRing[i]) 0f else 0.42f * sin(i * 2.1f)
        }

        val bonded = HashSet<Long>()
        mol.bonds.forEach { bonded.add(edgeKey(it.a, it.b, n)) }

        repeat(RELAX_ITER) { iter ->
            val spring = 0.5f * (1f - iter * 0.4f / RELAX_ITER)
            mol.bonds.forEach { b ->
                val ia = b.a
                val ib = b.b
                if (ia !in 0 until n || ib !in 0 until n) return@forEach
                var dx = px[ib] - px[ia]
                var dy = py[ib] - py[ia]
                var dz = pz[ib] - pz[ia]
                var len = sqrt(dx * dx + dy * dy + dz * dz)
                if (len < 1e-3f) {
                    dz = 0.1f
                    len = 0.1f
                }
                val corr = (len - IDEAL) / len * spring
                dx *= corr
                dy *= corr
                dz *= corr
                px[ia] += dx
                py[ia] += dy
                pz[ia] += dz
                px[ib] -= dx
                py[ib] -= dy
                pz[ib] -= dz
            }
            for (a in 0 until n) {
                for (b in a + 1 until n) {
                    if (bonded.contains(edgeKey(a, b, n))) continue
                    val dx = px[b] - px[a]
                    val dy = py[b] - py[a]
                    val dz = pz[b] - pz[a]
                    var len = sqrt(dx * dx + dy * dy + dz * dz)
                    if (len < 1e-3f) {
                        pz[b] += 0.05f
                        len = 1e-3f
                    }
                    if (len >= MIN_GAP) continue
                    val push = (MIN_GAP - len) / len * 0.22f
                    px[a] -= dx * push
                    py[a] -= dy * push
                    pz[a] -= dz * push
                    px[b] += dx * push
                    py[b] += dy * push
                    pz[b] += dz * push
                }
            }
        }

        var cx = 0f
        var cy = 0f
        var cz = 0f
        for (i in 0 until n) {
            cx += px[i]
            cy += py[i]
            cz += pz[i]
        }
        cx /= n
        cy /= n
        cz /= n
        return (0 until n).map { MolPoint3(px[it] - cx, py[it] - cy, pz[it] - cz) }
    }

    /** 先绕竖直轴 yaw，再绕水平轴 pitch，最后按深度做透视缩放。 */
    fun project3d(points: List<MolPoint3>, yaw: Float, pitch: Float): List<MolProjected> {
        if (points.isEmpty()) return emptyList()
        val cy = cos(yaw)
        val sy = sin(yaw)
        val cp = cos(pitch)
        val sp = sin(pitch)
        val rx = FloatArray(points.size)
        val ry = FloatArray(points.size)
        val rz = FloatArray(points.size)
        var maxZ = 1e-4f
        points.forEachIndexed { i, p ->
            val x1 = p.x * cy + p.z * sy
            val z1 = -p.x * sy + p.z * cy
            val y2 = p.y * cp - z1 * sp
            val z2 = p.y * sp + z1 * cp
            rx[i] = x1
            ry[i] = y2
            rz[i] = z2
            if (abs(z2) > maxZ) maxZ = abs(z2)
        }
        return points.indices.map { i ->
            val d = (rz[i] / maxZ).coerceIn(-1f, 1f)
            val persp = 1f + 0.20f * d
            MolProjected(rx[i] * persp, ry[i] * persp, (d + 1f) / 2f)
        }
    }

    /* ---------------- 小工具 ---------------- */

    private fun valence(atom: MolAtom): Int {
        val base = when (atom.symbol) {
            "H" -> 1
            "B" -> 3
            "C", "Si" -> 4
            "N", "P" -> 3
            "O", "S" -> 2
            "F", "Cl", "Br", "I" -> 1
            else -> 0
        }
        return if (atom.aromatic) base - 1 else base
    }

    private fun edgeKey(a: Int, b: Int, n: Int): Long {
        val lo = if (a < b) a else b
        val hi = if (a < b) b else a
        return lo.toLong() * (n + 1).toLong() + hi.toLong()
    }

    private fun atan2f(y: Float, x: Float): Float =
        kotlin.math.atan2(y.toDouble(), x.toDouble()).toFloat()
}
