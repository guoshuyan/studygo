package ai.shuyan.studygo.ui.render

import ai.shuyan.studygo.core.debug.DebugLog
import org.mariuszgromada.math.mxparser.Argument
import org.mariuszgromada.math.mxparser.Expression
import org.mariuszgromada.math.mxparser.License

/**
 * 函数表达式解析（基于 mXparser 6.2.0）。
 *
 * 能力：隐式乘号（2x / 3sin(x)）、`|x|`、`x^(1/3)`、全部常见函数、
 * 条件式（if(...)）、甚至导数/积分语法 —— 解析交给 mXparser，绘制仍由本地方案负责。
 *
 * ⚠️ 许可：mXparser 双许可，非商用免费、商用需购买。
 *    这里按「非商用开源项目」声明；若将来商用，必须替换为 EvalEx(MIT) 等方案。
 */
object Formula {

    private var licenseConfirmed = false

    private fun ensureLicense() {
        if (licenseConfirmed) return
        runCatching {
            License.iConfirmNonCommercialUse("StudyGo (open-source, non-commercial)")
        }.onFailure { DebugLog.log("FORMULA", "license confirm failed: " + it.message) }
        licenseConfirmed = true
    }

    /** 归一化：全角/数学符号 → 标准符号，去掉 LaTeX 残留。 */
    private fun normalize(raw: String): String = raw
        .replace("×", "*")
        .replace("÷", "/")
        .replace("−", "-")
        .replace("π", "pi")
        .replace("\u0024\u0024", "")
        .replace("\u0024", "")
        .replace("，", ",")
        .trim()

    fun compile(source: String): ((Float) -> Float)? {
        ensureLicense()
        val text = normalize(source)
        if (text.isBlank()) return null

        // 优先按「含 x 的函数」编译
        val arg = Argument("x", 0.0)
        val withX = Expression(text, arg)
        if (withX.checkSyntax()) {
            return { x ->
                arg.argumentValue = x.toDouble()
                val v = runCatching { withX.calculate() }.getOrDefault(Double.NaN)
                if (v.isNaN() || v.isInfinite()) Float.NaN else v.toFloat()
            }
        }

        // 退化成常数（例如 "3"、"pi"）
        val constant = Expression(text)
        if (constant.checkSyntax()) {
            val v = runCatching { constant.calculate() }.getOrDefault(Double.NaN)
            if (!v.isNaN() && !v.isInfinite()) {
                val f = v.toFloat()
                return { _ -> f }
            }
        }

        DebugLog.log("FORMULA", "syntax error: " + text)
        return null
    }

    /** 单变量编译：变量名由调用方指定（参数方程/极坐标用 t）。 */
    fun compileWith(source: String, varName: String): ((Float) -> Float)? {
        ensureLicense()
        val text = normalize(source)
        if (text.isBlank()) return null
        val arg = Argument(varName, 0.0)
        val expr = Expression(text, arg)
        if (!expr.checkSyntax()) {
            DebugLog.log("FORMULA", "syntax error (" + varName + "): " + text)
            return null
        }
        return { v ->
            arg.argumentValue = v.toDouble()
            val r = runCatching { expr.calculate() }.getOrDefault(Double.NaN)
            if (r.isNaN() || r.isInfinite()) Float.NaN else r.toFloat()
        }
    }

    /**
     * 只读：表达式里是否出现某个变量名（用来判断横轴是 x 还是 t）。
     * 后面不能紧跟字母/数字/下划线（theta 不算 t、x1 不算 x），
     * 前面只挡字母和下划线（2t、0.5*t 这种隐式乘号要算命中），
     * 这样 sqrt 里的 t、exp 里的 x 也不会被误判。
     */
    fun mentions(source: String, varName: String): Boolean {
        val text = normalize(source)
        if (text.isEmpty() || varName.isEmpty()) return false
        val name = Regex.escape(varName)
        return Regex("(?<![A-Za-z_])" + name + "(?![A-Za-z0-9_])").containsMatchIn(text)
    }

    /** 双变量编译：隐函数 F(x, y) 用。 */
    fun compilePair(source: String, first: String, second: String): ((Float, Float) -> Float)? {
        ensureLicense()
        val text = normalize(source)
        if (text.isBlank()) return null
        val a = Argument(first, 0.0)
        val b = Argument(second, 0.0)
        val expr = Expression(text, a, b)
        if (!expr.checkSyntax()) {
            DebugLog.log("FORMULA", "syntax error (" + first + "," + second + "): " + text)
            return null
        }
        return { u, v ->
            a.argumentValue = u.toDouble()
            b.argumentValue = v.toDouble()
            val r = runCatching { expr.calculate() }.getOrDefault(Double.NaN)
            if (r.isNaN() || r.isInfinite()) Float.NaN else r.toFloat()
        }
    }

    /** 供 UI 提示用：解析失败时把原始表达式回显出来。 */
    fun describe(source: String): String = if (compile(source) != null) source else source + "（无法解析）"
}
