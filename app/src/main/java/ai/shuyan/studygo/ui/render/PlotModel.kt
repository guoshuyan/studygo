package ai.shuyan.studygo.ui.render

import ai.shuyan.studygo.core.debug.DebugLog
import kotlin.math.cos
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

/**
 * plot 块的输入解析：一个 payload 里可以混着写
 *   y = f(x)            例：x^2-2、2x、sin(x)
 *   x=cos(3t), y=sin(2t) 参数方程（t 或 theta，默认 t ∈ [0, 2π]）
 *   r = 1+cos(theta)     极坐标
 *   x^2+y^2 = 4          隐函数（左边减右边 = 0，marching squares 求等值线）
 * 采样与网格求解都在这里一次做完，绘制层只做坐标变换。
 */
internal object PlotModel {

    private const val PARAM_SAMPLES = 640
    private const val POLAR_SAMPLES = 720
    private const val ISO_GRID = 200
    private const val ISO_X_MIN = -6f
    private const val ISO_X_MAX = 6f
    private const val ISO_Y_MIN = -4f
    private const val ISO_Y_MAX = 4f
    private val TAU = (2.0 * Math.PI).toFloat()

    fun parse(payload: String): List<PlotCurve> {
        val terms = payload.replace("；", ";").replace("\r", "")
            .split('\n', ';', ',')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        if (terms.isEmpty()) return emptyList()

        val out = ArrayList<PlotCurve>()
        var i = 0
        while (i < terms.size) {
            val head = terms[i]
            val left = head.substringBefore('=').trim().lowercase()
            val nextLeft = terms.getOrNull(i + 1)?.substringBefore('=')?.trim()?.lowercase()
            when {
                // 参数方程：两段成对出现，必须一起消费
                left == "x" && nextLeft == "y" -> {
                    addParametric(out, head.substringAfter('='), terms[i + 1].substringAfter('='))
                    i += 2
                }

                left == "r" -> {
                    addPolar(out, head.substringAfter('='))
                    i += 1
                }

                left == "y" -> {
                    addFunction(out, head.substringAfter('='))
                    i += 1
                }

                head.contains('=') -> {
                    addImplicit(out, head)
                    i += 1
                }

                else -> {
                    addFunction(out, head)
                    i += 1
                }
            }
        }
        return out
    }

    private fun addFunction(out: MutableList<PlotCurve>, expression: String) {
        val text = expression.trim()
        if (text.isEmpty()) return
        val fn = Formula.compile(text) ?: return
        out.add(PlotCurve.Fn(fn))
    }

    private fun addParametric(out: MutableList<PlotCurve>, xTerm: String, yTerm: String) {
        val fx = Formula.compileWith(withT(xTerm), "t") ?: return
        val fy = Formula.compileWith(withT(yTerm), "t") ?: return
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
        val fr = Formula.compileWith(withT(radiusTerm), "t") ?: return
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

    /** 固定视窗上的等值线求解：只跑一次，结果按当前视窗整体缩放。 */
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
