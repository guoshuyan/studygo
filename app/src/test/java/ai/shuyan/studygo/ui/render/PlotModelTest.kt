package ai.shuyan.studygo.ui.render

import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * plot 块解析分派与采样（ui/render/PlotModel.kt:38-129）：
 * 显式函数 / 参数方程 / 极坐标 / 隐函数。
 */
class PlotModelTest {

    @Test
    fun explicitFunctionBecomesFnCurve() {
        val curves = PlotModel.parse("y = 2x")
        assertEquals(1, curves.size)
        val fn = curves[0] as PlotCurve.Fn
        assertEquals(4.0, fn.fn(2f).toDouble(), 1e-4)
    }

    @Test
    fun bareExpressionIsTreatedAsFunction() {
        val curves = PlotModel.parse("x^2-2")
        assertEquals(1, curves.size)
        val fn = curves[0] as PlotCurve.Fn
        assertEquals(2.0, fn.fn(2f).toDouble(), 1e-4)
    }

    @Test
    fun parametricPairIsConsumedAsOneCurve() {
        val curves = PlotModel.parse("x=cos(3t), y=sin(2t)")
        assertEquals(1, curves.size)
        val poly = curves[0] as PlotCurve.Polyline
        assertEquals(641, poly.xs.size)
        assertEquals(641, poly.ys.size)
        assertEquals(1.0, poly.xs[0].toDouble(), 1e-4)
        assertEquals(0.0, poly.ys[0].toDouble(), 1e-4)
        assertTrue(poly.xs.all { it.isFinite() })
        assertTrue(poly.ys.all { it.isFinite() })
    }

    @Test
    fun polarCurveAcceptsThetaAlias() {
        val curves = PlotModel.parse("r = 1 + cos(theta)")
        assertEquals(1, curves.size)
        val poly = curves[0] as PlotCurve.Polyline
        assertEquals(721, poly.xs.size)
        assertEquals(2.0, poly.xs[0].toDouble(), 1e-4)
        assertEquals(0.0, poly.ys[0].toDouble(), 1e-4)
    }

    @Test
    fun implicitEquationProducesIsoSegments() {
        val curves = PlotModel.parse("x^2+y^2 = 4")
        assertEquals(1, curves.size)
        val iso = curves[0] as PlotCurve.Iso
        assertTrue("no contour segments found", iso.segments.isNotEmpty())
        assertEquals(0, iso.segments.size % 4)
        assertTrue(iso.segments.all { it.isFinite() && abs(it) <= 6.0001f })
    }

    @Test
    fun multipleTermsGiveMultipleCurves() {
        val curves = PlotModel.parse("y=2x\ny=sin(x)")
        assertEquals(2, curves.size)
        assertTrue(curves[0] is PlotCurve.Fn)
        assertTrue(curves[1] is PlotCurve.Fn)
    }

    @Test
    fun blankPayloadGivesNoCurve() {
        assertTrue(PlotModel.parse("").isEmpty())
        assertTrue(PlotModel.parse(" , ; ").isEmpty())
    }
}
