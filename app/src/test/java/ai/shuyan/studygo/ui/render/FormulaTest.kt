package ai.shuyan.studygo.ui.render

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * mXparser 封装（ui/render/Formula.kt:40-109）：
 * 归一化 → 单变量编译 → 常数兜底 → 非法输入返回 null。
 * 注意：语法错误分支会走 DebugLog.log → android.util.Log（JVM 单测里是桩，会抛异常），
 * 所以这里只断言“空输入即 null”这条不写日志的失败路径。
 */
class FormulaTest {

    private fun compiled(source: String): (Float) -> Float {
        val fn = Formula.compile(source)
        assertNotNull("compile(\"" + source + "\") returned null", fn)
        return fn!!
    }

    private fun compiledWith(source: String, varName: String): (Float) -> Float {
        val fn = Formula.compileWith(source, varName)
        assertNotNull("compileWith(\"" + source + "\") returned null", fn)
        return fn!!
    }

    private fun compiledPair(source: String): (Float, Float) -> Float {
        val fn = Formula.compilePair(source, "x", "y")
        assertNotNull("compilePair(\"" + source + "\") returned null", fn)
        return fn!!
    }

    @Test
    fun evaluatesLinearExpressionOfX() {
        val fn = compiled("2*x+1")
        assertEquals(7.0, fn(3f).toDouble(), 1e-4)
        assertEquals(1.0, fn(0f).toDouble(), 1e-4)
    }

    @Test
    fun acceptsImplicitMultiplication() {
        val linear = compiled("2x")
        assertEquals(6.0, linear(3f).toDouble(), 1e-4)

        val trig = compiled("3sin(x)")
        assertEquals(3.0 * kotlin.math.sin(3.0), trig(3f).toDouble(), 1e-4)
    }

    @Test
    fun normalizesFullWidthSymbolsAndLatexResidue() {
        val times = compiled("2×3")
        assertEquals(6.0, times(0f).toDouble(), 1e-4)

        val pi = compiled("π")
        assertEquals(Math.PI, pi(0f).toDouble(), 1e-4)

        val latex = compiled("\$\$2x\$\$")
        assertEquals(6.0, latex(3f).toDouble(), 1e-4)
    }

    @Test
    fun constantExpressionIgnoresTheVariable() {
        val fn = compiled("3")
        assertEquals(3.0, fn(7f).toDouble(), 1e-4)
        assertEquals(3.0, fn(0f).toDouble(), 1e-4)
    }

    @Test
    fun singleVariableCompileUsesGivenName() {
        val cosine = compiledWith("cos(3t)", "t")
        assertEquals(1.0, cosine(0f).toDouble(), 1e-4)

        val linear = compiledWith("2t", "t")
        assertEquals(4.0, linear(2f).toDouble(), 1e-4)
    }

    @Test
    fun pairCompileEvaluatesBothArguments() {
        val fn = compiledPair("x^2+y^2")
        assertEquals(5.0, fn(1f, 2f).toDouble(), 1e-4)
        assertEquals(0.0, fn(0f, 0f).toDouble(), 1e-4)
    }

    @Test
    fun outOfDomainResultBecomesNaN() {
        val sqrt = compiled("sqrt(x)")
        assertTrue("expected NaN for sqrt(-1)", sqrt(-1f).isNaN())

        val ln = compiled("ln(x)")
        assertTrue("expected NaN for ln(-1)", ln(-1f).isNaN())
    }

    @Test
    fun negativeOddRootIsReal() {
        // mXparser 负数奇次方走实根：(-8)^(1/3) = -2，不是 NaN（别当 bug 改）
        val fn = compiled("x^(1/3)")
        assertEquals(-2.0, fn(-8f).toDouble(), 1e-4)
    }

    @Test
    fun blankSourceReturnsNull() {
        assertNull(Formula.compile(""))
        assertNull(Formula.compile("   "))
        assertNull(Formula.compileWith("  ", "t"))
        assertNull(Formula.compilePair("", "x", "y"))
        assertEquals("（无法解析）", Formula.describe(""))
    }
}
