package ai.shuyan.studygo.ui.render

import ai.shuyan.studygo.core.debug.DebugLog
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** 绘图块的一条曲线，全部用数学坐标表示（换算成像素是绘制阶段的事）。 */
internal sealed interface PlotCurve {
    /** y = f(x)：按当前可视区间逐帧采样，拖动缩放时跟着变。 */
    class Fn(val fn: (Float) -> Float) : PlotCurve

    /** 预先采样好的折线点（参数方程 / 极坐标），只算一次。 */
    class Polyline(val xs: FloatArray, val ys: FloatArray) : PlotCurve

    /** 隐函数等值线：每四个数是线段两端点 x0,y0,x1,y1。 */
    class Iso(val segments: FloatArray) : PlotCurve
}

/** 数据直角视窗（数学坐标）。 */
internal data class PlotWindow(
    val xMin: Float,
    val xMax: Float,
    val yMin: Float,
    val yMax: Float
)

/**
 * 一次解析的结果：曲线 + 轴语义。
 *
 * 轴标签跟着表达式走：`v = 2t + 1` → 横轴 t、纵轴 v；`sin(x)` → x / y；
 * 参数方程 → 横轴 t；极坐标 → 横轴 θ。纵轴标签只取第一个带名字的表达式。
 */
internal class PlotSpec(
    val curves: List<PlotCurve>,
    val xLabel: String,
    val yLabel: String,
    /** 横轴就是时间 t：默认视窗从 0 开始，不显示负时间。 */
    val timeAxis: Boolean
) {
    /** 函数曲线的默认采样区间（参数/极坐标/隐函数自带点，用不到这条）。 */
    val probeMin: Float = if (timeAxis) 0f else -6f
    val probeMax: Float = 6f
}

/**
 * plot 块的输入解析：一个 payload 里可以混着写
 *   y = f(x)             例：x^2-2、2x、sin(x)
 *   v = 2t + 1           物理量：等号左边当纵轴名，变量是 t 时横轴就是时间
 *   x=cos(3t), y=sin(2t) 参数方程（t 或 theta，默认 t ∈ [0, 2π]）
 *   r = 1+cos(theta)     极坐标
 *   x^2+y^2 = 4          隐函数（左边减右边 = 0，marching squares 求等值线）
 * 采样、网格求解与自适应视窗都在这里一次做完，绘制层只做坐标变换。
 */
internal object PlotModel {

    private const val PARAM_SAMPLES = 640
    private const val POLAR_SAMPLES = 720
    private const val ISO_GRID = 200
    private const val ISO_X_MIN = -6f
    private const val ISO_X_MAX = 6f
    private const val ISO_Y_MIN = -4f
    private const val ISO_Y_MAX = 4f

    /** 自适应时函数曲线的探测点数（只为求 y 包围盒，不参与绘制）。 */
    private const val PROBE_SAMPLES = 240

    /** 自适应留白比例（8~12% 区间取 10%）。 */
    private const val PAD_RATE = 0.1f

    /** 0 离边界不到这一比例就把 0 拉进视窗（「尽量包含 0」）。 */
    private const val SNAP_TO_ZERO = 0.35f

    private const val VAR_X = "x"
    private const val VAR_T = "t"

    private val TAU = (2.0 * Math.PI).toFloat()

    private val PLAIN_NAME = Regex("^[A-Za-z][A-Za-z0-9_]{0,3}$")
    private val CALL_NAME = Regex("^([A-Za-z])\\s*\\(\\s*([A-Za-z]+)\\s*\\)$")

    /** 只要曲线（单测与旧调用方用）；轴语义走 [analyze]。 */
    fun parse(payload: String): List<PlotCurve> = analyze(payload).curves

    fun analyze(payload: String): PlotSpec {
        val terms = payload.replace("；", ";").replace("\r", "")
            .split('\n', ';', ',')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        if (terms.isEmpty()) return PlotSpec(emptyList(), "x", "y", false)

        val out = ArrayList<PlotCurve>()
        var yLabel = "y"
        var namedY = false
        var tAxis = false
        var polar = false
        var timeAxis = false
        var i = 0
        while (i < terms.size) {
            val head = terms[i]
            val leftRaw = head.substringBefore('=').trim()
            val left = leftRaw.lowercase()
            val nextLeft = terms.getOrNull(i + 1)?.substringBefore('=')?.trim()?.lowercase()
            when {
                // 参数方程：两段成对出现，必须一起消费
                left == "x" && nextLeft == "y" -> {
                    addParametric(out, head.substringAfter('='), terms[i + 1].substringAfter('='))
                    tAxis = true
                    i += 2
                }

                left == "r" -> {
                    addPolar(out, head.substringAfter('='))
                    polar = true
                    i += 1
                }

                left == "y" -> {
                    if (addNamedFn(out, head.substringAfter('=')) == VAR_T) {
                        tAxis = true
                        timeAxis = true
                    }
                    i += 1
                }

                // 等号左边是量名（v / s / a / F / f(x)）：当单变量函数，名字做纵轴标签
                head.contains('=') && isQuantityLeft(leftRaw) -> {
                    val v = addNamedFn(out, head.substringAfter('='))
                    if (v == null) {
                        // 右边不是单变量函数（v = x^2+y^2 这类）→ 退回隐函数
                        addImplicit(out, head)
                    } else {
                        if (!namedY) {
                            yLabel = axisName(leftRaw)
                            namedY = true
                        }
                        if (v == VAR_T) {
                            tAxis = true
                            timeAxis = true
                        }
                    }
                    i += 1
                }

                head.contains('=') -> {
                    addImplicit(out, head)
                    i += 1
                }

                else -> {
                    if (addNamedFn(out, head) == VAR_T) {
                        tAxis = true
                        timeAxis = true
                    }
                    i += 1
                }
            }
        }
        val xLabel = when {
            polar && !tAxis -> "θ"
            tAxis -> "t"
            else -> "x"
        }
        return PlotSpec(out, xLabel, yLabel, timeAxis)
    }

    /**
     * 自适应视窗：按采样数据算包围盒，留 10% 余量，尽量把 0 包进来，退化情况兜底。
     * 纯函数曲线时横向就是它的采样区间（曲线铺满整幅）；参数/极坐标/隐函数按点集包围盒
     * （隐函数用等值线段的包围盒）。
     */
    fun autoWindow(spec: PlotSpec): PlotWindow {
        val xs = ArrayList<Float>(4096)
        val ys = ArrayList<Float>(4096)
        var hasPoints = false
        for (curve in spec.curves) {
            when (curve) {
                is PlotCurve.Fn -> {
                    val step = (spec.probeMax - spec.probeMin) / PROBE_SAMPLES
                    for (k in 0..PROBE_SAMPLES) {
                        val y = curve.fn(spec.probeMin + step * k)
                        if (drawable(y)) ys.add(y)
                    }
                }

                is PlotCurve.Polyline -> {
                    hasPoints = true
                    for (k in curve.xs.indices) {
                        val x = curve.xs[k]
                        val y = curve.ys[k]
                        if (drawable(x) && drawable(y)) {
                            xs.add(x)
                            ys.add(y)
                        }
                    }
                }

                is PlotCurve.Iso -> {
                    hasPoints = true
                    var k = 0
                    while (k + 3 < curve.segments.size) {
                        val x = curve.segments[k]
                        val y = curve.segments[k + 1]
                        if (drawable(x) && drawable(y)) {
                            xs.add(x)
                            ys.add(y)
                        }
                        k += 4
                    }
                }
            }
        }
        val xSpan = if (hasPoints) fitSpan(xs) else null
        var xMin = xSpan?.first ?: spec.probeMin
        val xMax = xSpan?.second ?: spec.probeMax
        // 时间轴不显示负时间；数据全为负时才放宽到负区间
        if (spec.timeAxis && xMin > 0f) xMin = 0f
        val ySpan = fitSpan(ys)
        val yMin = ySpan?.first ?: -4f
        val yMax = ySpan?.second ?: 4f
        return PlotWindow(xMin, maxOf(xMax, xMin + 0.5f), yMin, maxOf(yMax, yMin + 0.5f))
    }

    /** 一组数据的视窗：截掉渐近线尖刺，留 10% 余量，靠近 0 时把 0 拉进视窗。 */
    private fun fitSpan(values: MutableList<Float>): Pair<Float, Float>? {
        if (values.isEmpty()) return null
        values.sort()
        var low = values.first()
        var high = values.last()
        val inner = percentile(values, 0.03f)
        val outer = percentile(values, 0.97f)
        // tan / 1/x 这类：极少数点把包围盒撑爆了，只保留主体
        if (outer > inner && high - low > 6f * (outer - inner)) {
            low = inner
            high = outer
        }
        if (high - low < 1e-6f) {
            low -= 1f
            high += 1f
        }
        val span = high - low
        val pad = span * PAD_RATE
        if (low > 0f && low < span * SNAP_TO_ZERO) low = 0f
        if (high < 0f && -high < span * SNAP_TO_ZERO) high = 0f
        return Pair(if (low == 0f) 0f else low - pad, if (high == 0f) 0f else high + pad)
    }

    private fun percentile(sorted: List<Float>, share: Float): Float {
        val index = ((sorted.size - 1) * share).roundToInt()
        return sorted[index.coerceIn(0, sorted.size - 1)]
    }

    private fun drawable(v: Float): Boolean = !v.isNaN() && !v.isInfinite() && abs(v) < 1e5f

    /**
     * 单变量函数：只含 t 的式子按时间轴编译（物理量对时间），其余按 x；
     * 编译不出来返回 null，由调用方退回隐函数。
     */
    private fun addNamedFn(out: MutableList<PlotCurve>, expression: String): String? {
        val text = expression.trim()
        if (text.isEmpty()) return null
        val hasT = Formula.mentions(text, VAR_T) || Formula.mentions(text, "θ") || Formula.mentions(text, "theta")
        if (hasT && !Formula.mentions(text, VAR_X)) {
            Formula.compileWith(withT(text), VAR_T)?.let {
                out.add(PlotCurve.Fn(it))
                return VAR_T
            }
            return null
        }
        Formula.compile(text)?.let {
            out.add(PlotCurve.Fn(it))
            return VAR_X
        }
        if (hasT) {
            Formula.compileWith(withT(text), VAR_T)?.let {
                out.add(PlotCurve.Fn(it))
                return VAR_T
            }
        }
        return null
    }

    /** 等号左边是不是量名（v / s / a / F / v0 / f(x)）；x、y、r、t 归别的分支。 */
    private fun isQuantityLeft(left: String): Boolean {
        if (CALL_NAME.matches(left)) return true
        if (!PLAIN_NAME.matches(left)) return false
        val low = left.lowercase()
        if (low == "x" || low == "y" || low == "r" || low == "t" || low == "theta") return false
        // xy / sx 这种连写更像隐函数左式，不当量名
        return !(low.contains('x') && low.contains('y'))
    }

    /** 轴标签文字：f(x) → f，其余取原样。 */
    private fun axisName(left: String): String =
        CALL_NAME.matchEntire(left)?.groupValues?.get(1) ?: left

    private fun addParametric(out: MutableList<PlotCurve>, xTerm: String, yTerm: String) {
        val fx = Formula.compileWith(withT(xTerm), VAR_T) ?: return
        val fy = Formula.compileWith(withT(yTerm), VAR_T) ?: return
        val xs = FloatArray(PARAM_SAMPLES + 1)
        val ys = FloatArray(PARAM_SAMPLES + 1)
        for (k in 0..PARAM_SAMPLES) {
            val t = TAU * k / PARAM_SAMPLES
            xs[k] = fx(t)
            ys[k] = fy(t)
        }
        out.add(PlotCurve.Polyline(xs, ys))
    }

    private fun addPolar(out: MutableList<PlotCurve>, radiusTerm: String) {
        val fr = Formula.compileWith(withT(radiusTerm), VAR_T) ?: return
        val xs = FloatArray(POLAR_SAMPLES + 1)
        val ys = FloatArray(POLAR_SAMPLES + 1)
        for (k in 0..POLAR_SAMPLES) {
            val t = TAU * k / POLAR_SAMPLES
            val r = fr(t)
            xs[k] = r * cos(t)
            ys[k] = r * sin(t)
        }
        out.add(PlotCurve.Polyline(xs, ys))
    }

    private fun addImplicit(out: MutableList<PlotCurve>, equation: String) {
        val leftText = equation.substringBefore('=').trim()
        val rightText = equation.substringAfter('=', "").trim()
        if (leftText.isEmpty() || rightText.isEmpty()) return
        val left = Formula.compilePair(leftText, "x", "y")
        val right = Formula.compilePair(rightText, "x", "y")
        if (left == null && right == null) {
            DebugLog.log("PLOT", "隐函数解析失败: " + equation)
            return
        }
        val field: (Float, Float) -> Float = { x, y ->
            (left?.invoke(x, y) ?: 0f) - (right?.invoke(x, y) ?: 0f)
        }
        out.add(PlotCurve.Iso(marchingSquares(field)))
    }

    /** 固定网格上的等值线求解：只跑一次，结果按自适应视窗整体缩放。 */
    private fun marchingSquares(field: (Float, Float) -> Float): FloatArray {
        val n = ISO_GRID
        val xs = FloatArray(n + 1) { ISO_X_MIN + (ISO_X_MAX - ISO_X_MIN) * it / n }
        val ys = FloatArray(n + 1) { ISO_Y_MIN + (ISO_Y_MAX - ISO_Y_MIN) * it / n }
        val grid = Array(n + 1) { i -> FloatArray(n + 1) { j -> field(xs[i], ys[j]) } }

        val segments = ArrayList<Float>(2048)
        for (i in 0 until n) {
            for (j in 0 until n) {
                val v00 = grid[i][j]
                val v10 = grid[i + 1][j]
                val v11 = grid[i + 1][j + 1]
                val v01 = grid[i][j + 1]
                if (v00.isNaN() || v10.isNaN() || v11.isNaN() || v01.isNaN()) continue

                val points = FloatArray(8)
                var count = 0
                if (crosses(v00, v10)) {
                    val k = ratio(v00, v10)
                    points[count++] = xs[i] + (xs[i + 1] - xs[i]) * k
                    points[count++] = ys[j]
                }
                if (crosses(v10, v11)) {
                    val k = ratio(v10, v11)
                    points[count++] = xs[i + 1]
                    points[count++] = ys[j] + (ys[j + 1] - ys[j]) * k
                }
                if (crosses(v01, v11)) {
                    val k = ratio(v01, v11)
                    points[count++] = xs[i] + (xs[i + 1] - xs[i]) * k
                    points[count++] = ys[j + 1]
                }
                if (crosses(v00, v01)) {
                    val k = ratio(v00, v01)
                    points[count++] = xs[i]
                    points[count++] = ys[j] + (ys[j + 1] - ys[j]) * k
                }
                // 4 个交点 = 鞍点，取两组配对；2 个交点就是一条线段
                var start = 0
                while (count - start >= 4) {
                    for (k in 0 until 4) segments.add(points[start + k])
                    start += 4
                }
            }
        }
        return segments.toFloatArray()
    }

    private fun crosses(a: Float, b: Float): Boolean =
        (a < 0f && b >= 0f) || (a >= 0f && b < 0f)

    private fun ratio(a: Float, b: Float): Float =
        if (b == a) 0.5f else a / (a - b)

    /** 极坐标/参数方程的变量统一成 t。 */
    private fun withT(term: String): String =
        term.replace("θ", "t").replace("theta", "t").replace("Theta", "t")
}
