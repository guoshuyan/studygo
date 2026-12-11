package ai.shuyan.studygo.ui.render

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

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

    /** 2D 退化松弛：迭代轮数 / 非键最小间距 / 落位时的最小间隙。 */
    private const val RELAX_2D_ITER = 200
    private const val MIN_GAP_2D = 0.9f
    private const val CLEARANCE_OK = 0.9f

    /** 稠环落位的自洽容差：已落位顶点与新多边形的偏差超过它就视为「对不上」。 */
    private const val CONSISTENT = 0.12f

    /** 新环顶点离任何已落位原子的最小距离：小于它就是压在别的原子上（例如把邻居环重画一遍）。 */
    private const val COLLIDE = 0.6f

    /** 角度换算：sin/cos 都吃弧度，rel 用度写更好读。 */
    private val DEG = (PI / 180.0).toFloat()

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

    /* ---------------- 环识别（SSSR 近似：每键最短环 + GF(2) 独立基） ---------------- */

    /** 环大小上限：更大的环不当作可布局的环（大环按链长出去，交叉交给松弛兜底）。 */
    private const val MAX_RING = 16

    /**
     * 环基 = 环空间的独立生成集。做法：对每条键求「去掉它之后两端的最短路」→ 经过该键的最短环，
     * 再按环空间维度 E - V + C 用 GF(2) 消元挑出线性独立的那些（SSSR 的常用近似）。
     * 稠环（共享一条键）/ 桥环 / 螺环都能识别；旧的「生成树回边」对稠环会给出大圈套小圈。
     */
    private fun findRings(atomCount: Int, bonds: List<MolBond>): List<List<Int>> {
        if (atomCount == 0 || bonds.isEmpty()) return emptyList()
        val adj = Array(atomCount) { ArrayList<Int>() }
        bonds.forEachIndexed { i, b ->
            if (b.a in 0 until atomCount && b.b in 0 until atomCount && b.a != b.b) {
                adj[b.a].add(i)
                adj[b.b].add(i)
            }
        }
        val usable = bonds.count { it.a in 0 until atomCount && it.b in 0 until atomCount && it.a != it.b }
        val rank = usable - atomCount + componentCount(atomCount, bonds, adj)
        if (rank <= 0) return emptyList()

        val seen = HashSet<String>()
        val candidates = ArrayList<List<Int>>()
        bonds.forEachIndexed { e, b ->
            if (b.a !in 0 until atomCount || b.b !in 0 until atomCount || b.a == b.b) return@forEachIndexed
            val cycle = shortestCycle(atomCount, bonds, adj, b.a, b.b, e) ?: return@forEachIndexed
            if (cycle.size < 3 || cycle.size > MAX_RING) return@forEachIndexed
            if (seen.add(cycleKey(cycle))) candidates.add(cycle)
        }
        if (candidates.isEmpty()) return emptyList()
        candidates.sortWith(compareBy({ it.size }, { it.minOrNull() ?: 0 }))

        // 每个环是「键」上的 0/1 向量，按最高位消元取一组独立基（= 环空间的生成集）
        val edgeIndex = HashMap<Long, Int>()
        bonds.forEachIndexed { i, b -> edgeIndex.putIfAbsent(edgeKey(b.a, b.b, atomCount), i) }
        val pivot = HashMap<Int, BooleanArray>()
        val picked = ArrayList<List<Int>>()
        for (cycle in candidates) {
            val vector = BooleanArray(bonds.size)
            for (k in cycle.indices) {
                val bi = edgeIndex[edgeKey(cycle[k], cycle[(k + 1) % cycle.size], atomCount)] ?: continue
                vector[bi] = true
            }
            for (bit in vector.indices.reversed()) {
                if (!vector[bit]) continue
                val p = pivot[bit]
                if (p == null) {
                    pivot[bit] = vector
                    picked.add(cycle)
                    break
                }
                for (k in 0..bit) if (p[k]) vector[k] = !vector[k]
            }
            if (picked.size >= rank) break
        }
        picked.sortWith(compareBy({ it.size }, { it.minOrNull() ?: 0 }))
        return picked
    }

    /** 连通块数（环空间维度要用）。 */
    private fun componentCount(atomCount: Int, bonds: List<MolBond>, adj: Array<ArrayList<Int>>): Int {
        val seen = BooleanArray(atomCount)
        var count = 0
        for (s in 0 until atomCount) {
            if (seen[s]) continue
            count++
            seen[s] = true
            val queue = ArrayDeque<Int>()
            queue.add(s)
            while (queue.isNotEmpty()) {
                val u = queue.removeFirst()
                for (bi in adj[u]) {
                    val bond = bonds[bi]
                    val v = if (bond.a == u) bond.b else bond.a
                    if (v in 0 until atomCount && !seen[v]) {
                        seen[v] = true
                        queue.add(v)
                    }
                }
            }
        }
        return count
    }

    /** 去掉 skipEdge 后 a→b 的最短路；加上那条键就是经过它最短的环（原子序列，a…b 顺序）。 */
    private fun shortestCycle(
        atomCount: Int,
        bonds: List<MolBond>,
        adj: Array<ArrayList<Int>>,
        a: Int,
        b: Int,
        skipEdge: Int
    ): List<Int>? {
        val prev = IntArray(atomCount) { -1 }
        val seen = BooleanArray(atomCount)
        seen[a] = true
        val queue = ArrayDeque<Int>()
        queue.add(a)
        while (queue.isNotEmpty()) {
            val u = queue.removeFirst()
            if (u == b) break
            for (bi in adj[u]) {
                if (bi == skipEdge) continue
                val bond = bonds[bi]
                val v = if (bond.a == u) bond.b else bond.a
                if (v !in 0 until atomCount || seen[v]) continue
                seen[v] = true
                prev[v] = u
                queue.add(v)
            }
        }
        if (!seen[b]) return null
        val path = ArrayList<Int>()
        var cur = b
        var guard = 0
        while (cur >= 0 && guard++ <= atomCount) {
            path.add(cur)
            if (cur == a) break
            cur = prev[cur]
        }
        path.reverse()
        return if (path.size >= 3 && path.first() == a) path else null
    }

    /** 环的规范形式：旋转 + 反向里取字典序最小，用来给候选环去重。 */
    private fun cycleKey(cycle: List<Int>): String {
        val n = cycle.size
        var best: String? = null
        for (dir in 0..1) {
            for (s in 0 until n) {
                val sb = StringBuilder()
                for (k in 0 until n) {
                    val idx = if (dir == 0) (s + k) % n else (s - k + n * 2) % n
                    sb.append(cycle[idx]).append(',')
                }
                val text = sb.toString()
                if (best == null || text < best) best = text
            }
        }
        return best ?: ""
    }

    /**
     * 环系归并：共享原子的环并成一系 —— 稠环共享一条键、螺环共享一个顶点，
     * 同一系里的环要按「贴着已摆好的环」的顺序依次落位，不能各自独立摆正多边形。
     */
    private fun groupRings(rings: List<List<Int>>): List<List<List<Int>>> {
        val n = rings.size
        if (n == 0) return emptyList()
        val parent = IntArray(n) { it }
        fun find(start: Int): Int {
            var x = start
            while (parent[x] != x) {
                parent[x] = parent[parent[x]]
                x = parent[x]
            }
            return x
        }
        val owner = HashMap<Int, Int>()
        rings.forEachIndexed { i, ring ->
            ring.forEach { atom ->
                val other = owner[atom]
                if (other == null) {
                    owner[atom] = i
                } else {
                    val ra = find(other)
                    val rb = find(i)
                    if (ra != rb) parent[ra] = rb
                }
            }
        }
        val groups = LinkedHashMap<Int, ArrayList<List<Int>>>()
        rings.forEachIndexed { i, ring -> groups.getOrPut(find(i)) { ArrayList() }.add(ring) }
        return groups.values.map { list -> list.sortedWith(compareBy({ it.size }, { it.minOrNull() ?: 0 })) }
    }

    /* ---------------- 2D 平面布局 ---------------- */

    /**
     * 骨架式布局，四层：
     * 1) 环基 → 环系（共享原子的环并成一系）；
     * 2) 环系内先把一个环摆成正多边形（边长恒为 1），其余环沿**共享边**镜像到另一侧
     *    （共享边两侧角度对称），或绕**共享顶点**外接（螺环）—— 稠环不再各自独立摆多边形；
     * 3) 环外取代基 / 链从已落位原子往「背离邻居」的方向按 120° 锯齿长出去；
     * 4) 落位后跑 [countBondCrossings] 自检，真有交叉才退化到 [relax2d]（弹簧松弛 + 键长吸附）。
     *
     * @param relaxOnCrossing 自检发现交叉时是否允许退化松弛（关掉可验证精确层本身）
     */
    fun layout2d(mol: Molecule, relaxOnCrossing: Boolean = true): List<MolPoint> {
        val n = mol.atoms.size
        if (n == 0) return emptyList()
        val adj = Array(n) { ArrayList<Int>() }
        mol.bonds.forEach { b ->
            if (b.a in 0 until n && b.b in 0 until n && b.a != b.b) {
                adj[b.a].add(b.b)
                adj[b.b].add(b.a)
            }
        }
        val ringAtom = BooleanArray(n)
        mol.rings.forEach { r -> r.forEach { if (it in 0 until n) ringAtom[it] = true } }

        val pos = Array(n) { MolPoint(0f, 0f) }
        val placed = BooleanArray(n)
        val comps = ArrayList<List<Int>>()
        val visited = BooleanArray(n)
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
            comps.add(comp)
        }

        var cursor = 0f
        for (comp in comps) {
            layoutComponent(mol, comp, adj, ringAtom, pos, placed)
            val minX = comp.minOf { pos[it].x }
            val maxX = comp.maxOf { pos[it].x }
            val shift = cursor - minX
            if (shift != 0f) comp.forEach { pos[it] = MolPoint(pos[it].x + shift, pos[it].y) }
            cursor += (maxX - minX) + 1.6f
        }

        // 自检兜底：只有退化确实减少了交叉才采用退化结果（松弛也可能越弄越挤）
        if (relaxOnCrossing) {
            val before = countBondCrossings(pos.toList(), mol)
            if (before > 0) {
                val backup = pos.toList()
                relax2d(mol, pos)
                if (countBondCrossings(pos.toList(), mol) >= before) {
                    backup.forEachIndexed { i, p -> pos[i] = p }
                }
            }
        }
        return pos.toList()
    }

    /** 2D 几何自检：任意两条「不相邻」（不共原子）的键是否相交，返回相交的对数。 */
    fun countBondCrossings(layout: List<MolPoint>, mol: Molecule): Int {
        val n = layout.size
        if (n == 0) return 0
        val bonds = mol.bonds.filter { it.a in 0 until n && it.b in 0 until n && it.a != it.b }
        var count = 0
        for (i in bonds.indices) {
            val b1 = bonds[i]
            for (j in i + 1 until bonds.size) {
                val b2 = bonds[j]
                if (b1.a == b2.a || b1.a == b2.b || b1.b == b2.a || b1.b == b2.b) continue
                if (segmentsCross(layout[b1.a], layout[b1.b], layout[b2.a], layout[b2.b])) count++
            }
        }
        return count
    }

    private fun segmentsCross(p1: MolPoint, p2: MolPoint, q1: MolPoint, q2: MolPoint): Boolean {
        val eps = 1e-4f
        val d1 = cross(q1, q2, p1)
        val d2 = cross(q1, q2, p2)
        val d3 = cross(p1, p2, q1)
        val d4 = cross(p1, p2, q2)
        if (((d1 > eps && d2 < -eps) || (d1 < -eps && d2 > eps)) &&
            ((d3 > eps && d4 < -eps) || (d3 < -eps && d4 > eps))
        ) return true
        // 端点压在另一条键上 / 两键共线重叠，同样算「交叉」
        if (abs(d1) <= eps && onSegment(q1, q2, p1)) return true
        if (abs(d2) <= eps && onSegment(q1, q2, p2)) return true
        if (abs(d3) <= eps && onSegment(p1, p2, q1)) return true
        if (abs(d4) <= eps && onSegment(p1, p2, q2)) return true
        return false
    }

    private fun onSegment(a: MolPoint, b: MolPoint, p: MolPoint): Boolean =
        p.x >= minOf(a.x, b.x) - 1e-4f && p.x <= maxOf(a.x, b.x) + 1e-4f &&
            p.y >= minOf(a.y, b.y) - 1e-4f && p.y <= maxOf(a.y, b.y) + 1e-4f

    private fun cross(o: MolPoint, a: MolPoint, b: MolPoint): Float =
        (a.x - o.x) * (b.y - o.y) - (a.y - o.y) * (b.x - o.x)

    private fun layoutComponent(
        mol: Molecule,
        comp: List<Int>,
        adj: Array<ArrayList<Int>>,
        ringAtom: BooleanArray,
        pos: Array<MolPoint>,
        placed: BooleanArray
    ) {
        val inComp = BooleanArray(pos.size)
        comp.forEach { inComp[it] = true }
        val rings = mol.rings.filter { r ->
            r.size in 3..MAX_RING && r.all { it in 0 until inComp.size && inComp[it] }
        }
        val systems = groupRings(rings)

        if (systems.isEmpty()) {
            val root = comp[0]
            pos[root] = MolPoint(0f, 0f)
            placed[root] = true
        } else {
            val pending = BooleanArray(systems.size) { true }
            var guard = 0
            while (guard++ <= systems.size) {
                val next = systems.indices.firstOrNull { pending[it] && touchesPlaced(systems[it], adj, placed) }
                    ?: systems.indices.firstOrNull { pending[it] } ?: break
                placeSystem(systems[next], adj, ringAtom, pos, placed)
                pending[next] = false
                growChains(comp, adj, ringAtom, rings, pos, placed)
            }
        }

        growChains(comp, adj, ringAtom, rings, pos, placed)
        // 兜底：理论上不会剩下未落位的原子，留下也不会叠在原点
        var fallback = comp.filter { placed[it] }.maxOfOrNull { pos[it].x } ?: 0f
        for (atom in comp) {
            if (placed[atom]) continue
            fallback += IDEAL
            pos[atom] = MolPoint(fallback, 0f)
            placed[atom] = true
        }
    }

    private fun touchesPlaced(system: List<List<Int>>, adj: Array<ArrayList<Int>>, placed: BooleanArray): Boolean =
        system.any { ring -> ring.any { atom -> adj[atom].any { placed[it] } } }

    /* ---- 环系落位 ---- */

    private fun placeSystem(
        system: List<List<Int>>,
        adj: Array<ArrayList<Int>>,
        ringAtom: BooleanArray,
        pos: Array<MolPoint>,
        placed: BooleanArray
    ) {
        // 种子环：优先挑「有原子连着环外已落位原子」的那个，让它贴着已有骨架长
        val seedIndex = system.indices.firstOrNull { i ->
            system[i].any { atom -> adj[atom].any { placed[it] } }
        } ?: 0
        val seed = system[seedIndex]
        val anchor = seed.firstOrNull { atom -> adj[atom].any { placed[it] } }
        if (anchor != null) {
            val outside = adj[anchor].first { placed[it] }
            val dir = outwardAngle(outside, adj, pos, placed)
            val vertex = MolPoint(pos[outside].x + cos(dir) * IDEAL, pos[outside].y + sin(dir) * IDEAL)
            if (!placeRingAroundVertex(seed, anchor, vertex, dir, pos, placed)) placeRingFree(seed, pos, placed)
        } else {
            placeRingFree(seed, pos, placed)
        }
        val done = BooleanArray(system.size)
        done[seedIndex] = true

        var guard = 0
        while (guard++ <= system.size + 2) {
            var progress = false
            // 1) 共享一条键（稠环）：沿共享边镜像到另一侧
            for (i in system.indices) {
                if (done[i]) continue
                if (tryPlaceAcrossEdge(system[i], pos, placed)) {
                    done[i] = true
                    progress = true
                }
            }
            if (!progress) {
                // 2) 只共享一个原子（螺环）：绕该顶点往背离已落位环的方向外接
                for (i in system.indices) {
                    if (done[i]) continue
                    val shared = spiroVertex(system[i], placed) ?: continue
                    val dir = awayAngle(shared, adj, pos, placed)
                    if (placeRingAroundVertex(system[i], shared, pos[shared], dir, pos, placed)) {
                        done[i] = true
                        progress = true
                    }
                }
            }
            if (!progress) break
        }
        // 摆不下的环（桥环：与已落位环共享多条键，平面内正则布局本来就无解）：
        // 先把「两端已落位、中间没落位」的那段摆成圆弧（键长仍为 1，且往外凸不穿环），
        // 还不行才放弃环布局，交回链生长。
        for (i in system.indices) {
            if (done[i]) continue
            if (placeBridgeArc(system[i], pos, placed)) {
                done[i] = true
                continue
            }
            system[i].forEach { atom -> if (!placed[atom]) ringAtom[atom] = false }
        }
    }

    /**
     * 桥环退化：环上找一段「两端已落位、中间全没落位」的路径，把中间原子摆成一段圆弧。
     * 弦长由两端实际距离解出（sin(mθ/2)/sin(θ/2) = d），相邻键长恒为 1，往环外凸。
     */
    private fun placeBridgeArc(ring: List<Int>, pos: Array<MolPoint>, placed: BooleanArray): Boolean {
        val k = ring.size
        for (i in 0 until k) {
            if (!placed[ring[i]]) continue
            var gap = 1
            while (gap < k && !placed[ring[(i + gap) % k]]) gap++
            if (gap < 2 || gap >= k) continue
            val interior = (1 until gap).map { ring[(i + it) % k] }
            if (placeArcBetween(ring[i], ring[(i + gap) % k], interior, pos, placed)) return true
        }
        return false
    }

    private fun placeArcBetween(
        start: Int,
        end: Int,
        interior: List<Int>,
        pos: Array<MolPoint>,
        placed: BooleanArray
    ): Boolean {
        val bonds = interior.size + 1
        val p0 = pos[start]
        val p1 = pos[end]
        val chord = distance(p0, p1).toDouble()
        if (chord < 1e-3 || chord >= bonds) return false
        // 单调递减地解 θ：sin(mθ/2)/sin(θ/2) = chord
        val limit = 2.0 * PI / bonds
        var lo = 1e-4
        var hi = limit - 1e-6
        repeat(90) {
            val mid = (lo + hi) / 2
            if (arcSpan(bonds, mid) > chord) lo = mid else hi = mid
        }
        val theta = (lo + hi) / 2
        val radius = 1.0 / (2.0 * sin(theta / 2))
        val phi = bonds * theta
        val half = radius * cos(phi / 2)
        val mx = (p0.x + p1.x) / 2.0
        val my = (p0.y + p1.y) / 2.0
        var nx = -(p1.y - p0.y).toDouble()
        var ny = (p1.x - p0.x).toDouble()
        val nlen = sqrt(nx * nx + ny * ny)
        if (nlen < 1e-9) return false
        nx /= nlen
        ny /= nlen

        var best: List<MolPoint>? = null
        var bestScore = -1f
        for (sign in intArrayOf(1, -1)) {
            val cx = mx + nx * half * sign
            val cy = my + ny * half * sign
            val startAngle = kotlin.math.atan2(p0.y - cy, p0.x - cx)
            val candidates = ArrayList<List<MolPoint>>(2)
            for (direction in intArrayOf(1, -1)) {
                val points = ArrayList<MolPoint>(bonds + 1)
                points.add(p0)
                for (j in 1..bonds) {
                    val angle = startAngle + direction * theta * j
                    points.add(MolPoint((cx + radius * cos(angle)).toFloat(), (cy + radius * sin(angle)).toFloat()))
                }
                candidates.add(points)
            }
            // 旋转方向必须让最后一站落在另一个锚点上
            val chosen = candidates.minByOrNull { distance(it.last(), p1) } ?: continue
            if (distance(chosen.last(), p1) > CONSISTENT * 4f) continue
            var score = Float.MAX_VALUE
            for (j in 1 until chosen.size - 1) {
                for (a in placed.indices) {
                    if (!placed[a]) continue
                    val d = distance(chosen[j], pos[a])
                    if (d < score) score = d
                }
            }
            // 圆弧压到别的原子上就不算可行解
            if (score < COLLIDE) continue
            if (score > bestScore) {
                bestScore = score
                best = chosen
            }
        }
        val path = best ?: return false
        interior.forEachIndexed { index, atom ->
            pos[atom] = path[index + 1]
            placed[atom] = true
        }
        return true
    }

    /** m 段单位弦绕成一段圆弧时两端点的弦长。 */
    private fun arcSpan(bonds: Int, theta: Double): Double =
        if (abs(sin(theta / 2)) < 1e-12) bonds.toDouble() else sin(bonds * theta / 2) / sin(theta / 2)

    /** 螺环：整个环只有这 1 个原子已落位时，才可以绕它外接。 */
    private fun spiroVertex(ring: List<Int>, placed: BooleanArray): Int? {
        var found: Int? = null
        for (atom in ring) {
            if (!placed[atom]) continue
            if (found != null) return null
            found = atom
        }
        return found
    }

    /** 环上「两个相邻原子都已落位」的那条边（= 与已摆好的环共享的键）。 */
    private fun sharedPlacedEdge(ring: List<Int>, pos: Array<MolPoint>, placed: BooleanArray): Pair<Int, Int>? {
        val k = ring.size
        for (i in 0 until k) {
            val u = ring[i]
            val v = ring[(i + 1) % k]
            if (!placed[u] || !placed[v]) continue
            val d = distance(pos[u], pos[v])
            if (d > 0.5f && d < 1.5f) return u to v
        }
        return null
    }

    /**
     * 沿已落位的共享键把环摆到另一侧：共享边是正 k 边形的一条边，圆心在共享边中垂线上、
     * 距离 = 边心距，两侧角度因此天然对称，环内键长恒为 1。
     * 两侧候选都算出来，取「离已落位原子更远」的那侧；只有当环上其它**已落位**顶点
     * 与新多边形吻合时才提交（桥环共享多条键时两侧都对不上 → 返回 false 交给退化路径）。
     */
    private fun tryPlaceAcrossEdge(ring: List<Int>, pos: Array<MolPoint>, placed: BooleanArray): Boolean {
        val edge = sharedPlacedEdge(ring, pos, placed) ?: return false
        val k = ring.size
        val seq = rotateRing(ring, edge.first, edge.second)
        val pu = pos[edge.first]
        val pv = pos[edge.second]
        val mx = (pu.x + pv.x) / 2f
        val my = (pu.y + pv.y) / 2f
        var nx = -(pv.y - pu.y)
        var ny = pv.x - pu.x
        val nlen = sqrt(nx * nx + ny * ny)
        if (nlen < 1e-4f) return false
        nx /= nlen
        ny /= nlen
        val apothem = (0.5 / tan(PI / k)).toFloat()
        val candidates = listOf(
            polygonVertices(seq, MolPoint(mx + nx * apothem, my + ny * apothem), pu, pv),
            polygonVertices(seq, MolPoint(mx - nx * apothem, my - ny * apothem), pu, pv)
        ).sortedByDescending { placementScore(it, placed, pos) }
        for (vertices in candidates) {
            if (!verticesAcceptable(seq, vertices, pos, placed)) continue
            for (i in seq.indices) {
                if (placed[seq[i]]) continue
                pos[seq[i]] = vertices[i]
                placed[seq[i]] = true
            }
            return true
        }
        return false
    }

    /** 候选多边形可用＝已落位顶点对得上，且新顶点不压在别的原子上。 */
    private fun verticesAcceptable(
        seq: List<Int>,
        vertices: List<MolPoint>,
        pos: Array<MolPoint>,
        placed: BooleanArray
    ): Boolean {
        for (i in seq.indices) {
            val atom = seq[i]
            if (placed[atom]) {
                if (distance(vertices[i], pos[atom]) > CONSISTENT) return false
                continue
            }
            for (a in placed.indices) {
                if (!placed[a]) continue
                if (distance(vertices[i], pos[a]) < COLLIDE) return false
            }
        }
        return true
    }

    /** 以 pu 为起点、pv 为下一个顶点，绕 center 逐点转 2π/k 求出整圈顶点。 */
    private fun polygonVertices(
        seq: List<Int>,
        center: MolPoint,
        pu: MolPoint,
        pv: MolPoint
    ): List<MolPoint> {
        val k = seq.size
        val step = 2.0 * PI / k
        val r0x = (pu.x - center.x).toDouble()
        val r0y = (pu.y - center.y).toDouble()
        var sign = 1.0
        var bestErr = Double.MAX_VALUE
        for (s in intArrayOf(1, -1)) {
            val angle = s * step
            val rx = r0x * cos(angle) - r0y * sin(angle)
            val ry = r0x * sin(angle) + r0y * cos(angle)
            val ex = rx - (pv.x - center.x)
            val ey = ry - (pv.y - center.y)
            val err = ex * ex + ey * ey
            if (err < bestErr) {
                bestErr = err
                sign = s.toDouble()
            }
        }
        val out = ArrayList<MolPoint>(k)
        for (j in 0 until k) {
            val angle = sign * step * j
            val rx = r0x * cos(angle) - r0y * sin(angle)
            val ry = r0x * sin(angle) + r0y * cos(angle)
            out.add(MolPoint((center.x + rx).toFloat(), (center.y + ry).toFloat()))
        }
        return out
    }

    /** 候选摆放的得分：新环上非共享顶点离任何已落位原子的最小距离，越大越不挤。 */
    private fun placementScore(vertices: List<MolPoint>, placed: BooleanArray, pos: Array<MolPoint>): Float {
        var best = Float.MAX_VALUE
        for (i in 2 until vertices.size) {
            for (a in placed.indices) {
                if (!placed[a]) continue
                val d = distance(vertices[i], pos[a])
                if (d < best) best = d
            }
        }
        return if (best == Float.MAX_VALUE) 1f else best
    }

    /** 环挂在一个顶点上（种子环的挂接 / 螺环）：顶点在圆外，环整体往 dir 方向长出去。 */
    private fun placeRingAroundVertex(
        ring: List<Int>,
        vertex: Int,
        vertexPos: MolPoint,
        dir: Float,
        pos: Array<MolPoint>,
        placed: BooleanArray
    ): Boolean {
        // 除了这个顶点，环上其它原子必须都还没落位，否则说明它与已摆好的部分对不上
        if (ring.any { it != vertex && placed[it] }) return false
        val k = ring.size
        val radius = circumradius(k)
        val center = MolPoint(vertexPos.x + cos(dir) * radius, vertexPos.y + sin(dir) * radius)
        val firstAngle = dir + PI.toFloat()
        val seq = rotateRingTo(ring, vertex)
        val vertices = seq.mapIndexed { i, _ ->
            val angle = firstAngle + 2f * PI.toFloat() * i / k
            MolPoint(center.x + radius * cos(angle), center.y + radius * sin(angle))
        }
        if (!verticesAcceptable(seq, vertices, pos, placed)) return false
        seq.forEachIndexed { i, atom ->
            pos[atom] = vertices[i]
            placed[atom] = true
        }
        return true
    }

    /** 摆不下时的兜底：整块放在已有原子右侧，至少不和别的碎片重叠。 */
    private fun placeRingFree(ring: List<Int>, pos: Array<MolPoint>, placed: BooleanArray) {
        val k = ring.size
        val radius = circumradius(k)
        var cx = 0f
        var any = false
        for (a in placed.indices) {
            if (!placed[a]) continue
            any = true
            if (pos[a].x > cx) cx = pos[a].x
        }
        val center = if (any) MolPoint(cx + radius + 1.5f, 0f) else MolPoint(0f, 0f)
        val start = if (k % 2 == 0) 0.0 else PI / 2.0
        ring.forEachIndexed { i, atom ->
            val angle = (start + 2.0 * PI * i / k).toFloat()
            pos[atom] = MolPoint(center.x + radius * cos(angle), center.y + radius * sin(angle))
            placed[atom] = true
        }
    }

    private fun rotateRing(ring: List<Int>, u: Int, v: Int): List<Int> {
        val k = ring.size
        for (i in 0 until k) {
            if (ring[i] != u) continue
            if (ring[(i + 1) % k] == v) return (0 until k).map { ring[(i + it) % k] }
            if (ring[(i - 1 + k) % k] == v) return (0 until k).map { ring[(i - it + k * 2) % k] }
        }
        return ring
    }

    private fun rotateRingTo(ring: List<Int>, atom: Int): List<Int> {
        val k = ring.size
        val i = ring.indexOf(atom)
        if (i <= 0) return ring
        return (0 until k).map { ring[(i + it) % k] }
    }

    private fun circumradius(k: Int): Float = (1.0 / (2.0 * sin(PI / k))).toFloat()

    /* ---- 链 / 取代基生长 ---- */

    /**
     * 从所有已落位原子往外 BFS 铺链：方向取「背离已落位邻居」的角平分线，
     * 单取代原子再偏 ±60° 交替 ⇒ 120° 锯齿；候选方向按间隙挑最空的，避免压到别的原子。
     */
    private fun growChains(
        comp: List<Int>,
        adj: Array<ArrayList<Int>>,
        ringAtom: BooleanArray,
        rings: List<List<Int>>,
        pos: Array<MolPoint>,
        placed: BooleanArray
    ) {
        val depth = IntArray(placed.size)
        val queue = ArrayDeque<Int>()
        comp.forEach { if (placed[it]) queue.add(it) }
        var guard = 0
        while (queue.isNotEmpty() && guard++ < 40000) {
            val u = queue.removeFirst()
            val free = adj[u].filter { !placed[it] && !ringAtom[it] }
            if (free.isEmpty()) continue
            val base = awayAngle(u, adj, pos, placed)
            val placedNb = adj[u].count { placed[it] }
            val sign = if (depth[u] % 2 == 0) 1f else -1f
            free.forEachIndexed { index, next ->
                val rels = when {
                    placedNb >= 2 && free.size == 1 -> floatArrayOf(0f)
                    free.size == 1 -> floatArrayOf(sign * 60f)
                    placedNb >= 2 -> floatArrayOf(index * 90f, 0f, 180f)
                    else -> floatArrayOf(if (index % 2 == 0) sign * 60f else -sign * 60f, -sign * 60f, 120f)
                }
                pos[next] = placeAround(u, base, rels, rings, pos, placed)
                placed[next] = true
                depth[next] = depth[u] + 1
                queue.add(next)
            }
        }
    }

    /**
     * 沿 rels 依次试方向，取第一个「间隙够大且没落进环内」的（都不行就取最空的）。
     * 落进环内要重罚：环外取代基必须长在环外，不能戳进环里。
     */
    private fun placeAround(
        from: Int,
        base: Float,
        rels: FloatArray,
        rings: List<List<Int>>,
        pos: Array<MolPoint>,
        placed: BooleanArray
    ): MolPoint {
        val tries = ArrayList<Float>(rels.size + 14)
        rels.forEach { tries.add(it) }
        // 首选方向被判掉时，30° 一档绕一圈找最空的位置
        for (step in 0 until 12) {
            for (sign in floatArrayOf(1f, -1f)) {
                val fallback = step * 30f * sign
                if (!tries.contains(fallback)) tries.add(fallback)
            }
        }
        var best = MolPoint(pos[from].x + IDEAL, pos[from].y)
        var bestScore = -1f
        for (rel in tries) {
            val angle = base + rel * DEG
            val candidate = MolPoint(
                pos[from].x + cos(angle) * IDEAL,
                pos[from].y + sin(angle) * IDEAL
            )
            var score = clearance(candidate, placed, pos)
            if (insideAnyRing(candidate, rings, pos, placed)) score = minOf(score, 0.05f)
            if (score > bestScore) {
                bestScore = score
                best = candidate
            }
            if (score >= CLEARANCE_OK) return candidate
        }
        return best
    }

    /** 候选点是否落在某个已经摆好的环内（射线法）。 */
    private fun insideAnyRing(
        p: MolPoint,
        rings: List<List<Int>>,
        pos: Array<MolPoint>,
        placed: BooleanArray
    ): Boolean {
        for (ring in rings) {
            if (ring.size < 3 || !ring.all { placed[it] }) continue
            var inside = false
            var j = ring.size - 1
            for (i in ring.indices) {
                val a = pos[ring[i]]
                val b = pos[ring[j]]
                if ((a.y > p.y) != (b.y > p.y)) {
                    val x = a.x + (p.y - a.y) / (b.y - a.y) * (b.x - a.x)
                    if (p.x < x) inside = !inside
                }
                j = i
            }
            if (inside) return true
        }
        return false
    }

    private fun clearance(p: MolPoint, placed: BooleanArray, pos: Array<MolPoint>): Float {
        var best = Float.MAX_VALUE
        for (i in placed.indices) {
            if (!placed[i]) continue
            val d = distance(p, pos[i])
            if (d < best) best = d
        }
        return if (best == Float.MAX_VALUE) IDEAL else best
    }

    /** 背离已落位邻居的方向：邻居单位向量之和取反（环原子的外角平分线 / 链原子的入射反向）。 */
    private fun awayAngle(atom: Int, adj: Array<ArrayList<Int>>, pos: Array<MolPoint>, placed: BooleanArray): Float {
        var sx = 0f
        var sy = 0f
        var count = 0
        var first = Float.NaN
        for (v in adj[atom]) {
            if (!placed[v]) continue
            val dx = pos[v].x - pos[atom].x
            val dy = pos[v].y - pos[atom].y
            val len = sqrt(dx * dx + dy * dy)
            if (len < 1e-4f) continue
            sx += dx / len
            sy += dy / len
            count++
            if (first.isNaN()) first = atan2f(dy, dx)
        }
        if (count == 0 || first.isNaN()) return 0f
        val len = sqrt(sx * sx + sy * sy)
        // 三个邻居近似均分一周时角平分线退化，用「第一个邻居的反向」当基准
        return if (len < 0.25f) first + PI.toFloat() else atan2f(-sy, -sx)
    }

    /** 挂环时的方向：单键连出来的原子再偏 60°，免得环和上一段键连成一条直线。 */
    private fun outwardAngle(atom: Int, adj: Array<ArrayList<Int>>, pos: Array<MolPoint>, placed: BooleanArray): Float {
        val base = awayAngle(atom, adj, pos, placed)
        return if (adj[atom].count { placed[it] } == 1) base + 60f * DEG else base
    }

    private fun distance(a: MolPoint, b: MolPoint): Float {
        val dx = a.x - b.x
        val dy = a.y - b.y
        return sqrt(dx * dx + dy * dy)
    }

    /**
     * 退化路径（仅在 [countBondCrossings] 报出交叉时启用）：整块做 200 轮弹簧松弛
     * （键长约束 + 非键斥力），稳定后再把每条键精确吸回 IDEAL。
     */
    private fun relax2d(mol: Molecule, pos: Array<MolPoint>) {
        val n = pos.size
        if (n == 0) return
        val bonds = mol.bonds.filter { it.a in 0 until n && it.b in 0 until n && it.a != it.b }
        if (bonds.isEmpty()) return
        val px = FloatArray(n) { pos[it].x }
        val py = FloatArray(n) { pos[it].y }
        val bonded = HashSet<Long>()
        bonds.forEach { bonded.add(edgeKey(it.a, it.b, n)) }

        fun springs(pull: Float) {
            bonds.forEach { b ->
                var dx = px[b.b] - px[b.a]
                var dy = py[b.b] - py[b.a]
                var len = sqrt(dx * dx + dy * dy)
                if (len < 1e-3f) {
                    dx = 1e-3f
                    dy = 0f
                    len = 1e-3f
                }
                val corr = (len - IDEAL) / len * pull
                dx *= corr
                dy *= corr
                px[b.a] += dx
                py[b.a] += dy
                px[b.b] -= dx
                py[b.b] -= dy
            }
        }

        fun repel(strength: Float) {
            for (a in 0 until n) {
                for (c in a + 1 until n) {
                    if (bonded.contains(edgeKey(a, c, n))) continue
                    var dx = px[c] - px[a]
                    var dy = py[c] - py[a]
                    var len = sqrt(dx * dx + dy * dy)
                    if (len >= MIN_GAP_2D) continue
                    if (len < 1e-3f) {
                        dx = 1e-3f
                        dy = 0f
                        len = 1e-3f
                    }
                    val push = (MIN_GAP_2D - len) / len * strength
                    px[a] -= dx * push
                    py[a] -= dy * push
                    px[c] += dx * push
                    py[c] += dy * push
                }
            }
        }

        fun snap() {
            bonds.forEach { b ->
                val dx = px[b.b] - px[b.a]
                val dy = py[b.b] - py[b.a]
                val len = sqrt(dx * dx + dy * dy)
                if (len < 1e-6f) return@forEach
                val corr = (len - IDEAL) / len * 0.5f
                px[b.a] += dx * corr
                py[b.a] += dy * corr
                px[b.b] -= dx * corr
                py[b.b] -= dy * corr
            }
        }

        repeat(RELAX_2D_ITER) {
            springs(0.5f)
            repel(0.25f)
        }
        // 稳定后吸附键长；吸附会把原子挤在一起，所以「吸附—斥力」交替几轮再收尾
        repeat(6) {
            snap()
            repel(0.12f)
        }
        // 最后几轮只吸附键长，保证输出里每条键都是 IDEAL（长误差 < 1e-3）
        repeat(4) { snap() }
        for (i in 0 until n) pos[i] = MolPoint(px[i], py[i])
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
