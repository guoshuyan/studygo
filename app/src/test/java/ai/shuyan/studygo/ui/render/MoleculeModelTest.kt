package ai.shuyan.studygo.ui.render

import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 分子模型（ui/render/MoleculeModel.kt:62-591）：SMILES 子集 → 原子/键/环 → 2D / 3D / 透视投影。
 * 纯 Kotlin，无 Android 依赖；断言全部用带容差的数值比较。
 */
class MoleculeModelTest {

    private fun bondLength(pos: List<MolPoint>, bond: MolBond): Double {
        val dx = (pos[bond.a].x - pos[bond.b].x).toDouble()
        val dy = (pos[bond.a].y - pos[bond.b].y).toDouble()
        return sqrt(dx * dx + dy * dy)
    }

    private fun angleDegrees(pos: List<MolPoint>, center: Int, a: Int, b: Int): Double {
        val ax = (pos[a].x - pos[center].x).toDouble()
        val ay = (pos[a].y - pos[center].y).toDouble()
        val bx = (pos[b].x - pos[center].x).toDouble()
        val by = (pos[b].y - pos[center].y).toDouble()
        val cos = (ax * bx + ay * by) / (sqrt(ax * ax + ay * ay) * sqrt(bx * bx + by * by))
        return Math.toDegrees(acos(cos.coerceIn(-1.0, 1.0)))
    }

    private fun maxAbsDelta(
        first: List<MolProjected>,
        second: List<MolProjected>,
        pick: (MolProjected) -> Float
    ): Float = first.indices.maxOf { abs(pick(first[it]) - pick(second[it])) }

    @Test
    fun ethanolHasTwoBondsOfUnitLengthAndSixHydrogens() {
        val mol = MoleculeModel.parse("CCO")
        assertTrue(mol.ok)
        assertEquals(3, mol.atoms.size)
        assertEquals(2, mol.bonds.size)
        assertTrue(mol.rings.isEmpty())

        val pos = MoleculeModel.layout2d(mol)
        assertEquals(3, pos.size)
        mol.bonds.forEach { assertEquals(1.0, bondLength(pos, it), 1e-3) }

        // CH3-CH2-OH 的隐式氢是 3+2+1 = 6 个（不是 2+2+1），总共 9 个原子
        val withH = MoleculeModel.withHydrogens(mol)
        assertEquals(9, withH.atoms.size)
        assertEquals(6, withH.atoms.count { it.symbol == "H" })
    }

    @Test
    fun benzeneAndCyclohexaneAreSixMemberedRings() {
        listOf("c1ccccc1" to 12, "C1CCCCC1" to 18).forEach { (smiles, atomWithH) ->
            val mol = MoleculeModel.parse(smiles)
            assertTrue(smiles, mol.ok)
            assertEquals(smiles, 6, mol.atoms.size)
            assertEquals(smiles, 6, mol.bonds.size)
            assertEquals(smiles, 1, mol.rings.size)
            assertEquals(smiles, 6, mol.rings[0].size)

            val pos = MoleculeModel.layout2d(mol)
            mol.bonds.forEach { assertEquals(smiles, 1.0, bondLength(pos, it), 1e-3) }
            assertEquals(smiles, atomWithH, MoleculeModel.withHydrogens(mol).atoms.size)
        }
    }

    @Test
    fun carbonylCarbonKeepsThreeBondsAndRoughly120Degrees() {
        val mol = MoleculeModel.parse("CC(=O)O")
        assertTrue(mol.ok)
        assertEquals(4, mol.atoms.size)
        assertEquals(3, mol.bonds.size)

        // 1 号碳同时连 C0、O2(=)、O3(-)，共 3 条键，其中一条双键
        assertEquals(3, mol.bonds.count { it.a == 1 || it.b == 1 })
        assertEquals(1, mol.bonds.count { it.order == 2 })
        assertTrue(mol.bonds.any { it.order == 2 && (it.a == 1 || it.b == 1) })

        val pos = MoleculeModel.layout2d(mol)
        assertEquals(120.0, angleDegrees(pos, 1, 2, 3), 1.0)
        mol.bonds.forEach { assertEquals(1.0, bondLength(pos, it), 1e-3) }
    }

    @Test
    fun ionicPairKeepsTwoFragmentsApart() {
        val mol = MoleculeModel.parse("[Na+].[Cl-]")
        assertTrue(mol.ok)
        assertEquals(2, mol.atoms.size)
        assertTrue(mol.bonds.isEmpty())
        assertEquals("Na", mol.atoms[0].symbol)
        assertEquals(1, mol.atoms[0].charge)
        assertEquals("Cl", mol.atoms[1].symbol)
        assertEquals(-1, mol.atoms[1].charge)

        val pos = MoleculeModel.layout2d(mol)
        val dx = pos[1].x - pos[0].x
        val dy = pos[1].y - pos[0].y
        assertTrue("碎片之间应留出间距（实际 1.6 键长）", sqrt((dx * dx + dy * dy).toDouble()) > 1.0)
        assertEquals(0.0, dy.toDouble(), 1e-3)
    }

    @Test
    fun projectionRespondsToBothDragAxes() {
        val points = MoleculeModel.build3d(MoleculeModel.parse("CCO"))
        assertEquals(3, points.size)

        val pitchNegative = MoleculeModel.project3d(points, 0f, -0.18f)
        val pitchPositive = MoleculeModel.project3d(points, 0f, 0.9f)
        assertTrue(
            "pitch 拖动必须改变投影 y",
            maxAbsDelta(pitchNegative, pitchPositive) { it.y } > 0.05f
        )

        val yawZero = MoleculeModel.project3d(points, 0f, 0f)
        val yawPositive = MoleculeModel.project3d(points, 0.9f, 0f)
        assertTrue(
            "yaw 拖动必须改变投影 x",
            maxAbsDelta(yawZero, yawPositive) { it.x } > 0.05f
        )

        listOf(pitchNegative, pitchPositive, yawZero, yawPositive).forEach { projected ->
            assertEquals(3, projected.size)
            projected.forEach { p ->
                assertTrue("depth 越界: " + p.depth, p.depth >= 0f && p.depth <= 1f)
                assertTrue("出现 NaN/Inf", p.x.isFinite() && p.y.isFinite() && p.depth.isFinite())
            }
        }
    }

    @Test
    fun invalidInputDegradesWithoutThrowing() {
        assertEquals("空 SMILES", MoleculeModel.parse("").error)
        assertEquals("空 SMILES", MoleculeModel.parse("   ").error)
        assertEquals("方括号未闭合", MoleculeModel.parse("[Na+").error)
        assertEquals("未识别到原子", MoleculeModel.parse("1").error)
        assertFalse(MoleculeModel.parse("").ok)

        val bad = MoleculeModel.parse("")
        assertTrue(MoleculeModel.layout2d(bad).isEmpty())
        assertTrue(MoleculeModel.build3d(bad).isEmpty())
        assertTrue(MoleculeModel.project3d(emptyList(), 0f, 0f).isEmpty())
        assertEquals(bad, MoleculeModel.withHydrogens(bad))

        // 单个原子也不算错
        val single = MoleculeModel.parse("C")
        assertTrue(single.ok)
        assertEquals(1, single.atoms.size)
        assertTrue(single.bonds.isEmpty())
    }

    @Test
    fun fusedRingsLayoutHasNoBondCrossings() {
        // 雌二醇：稠环（1 个五元 + 3 个六元）。旧布局是「大圈套小圈」，现在要求零交叉。
        val estradiol = MoleculeModel.parse("CC12CCC3C(C1CCC20)CCC4=CC(=CC=C34)O")
        assertTrue(estradiol.ok)
        assertEquals(4, estradiol.rings.size)
        assertEquals(listOf(5, 6, 6, 6), estradiol.rings.map { it.size }.sorted())

        val layout = MoleculeModel.layout2d(estradiol)
        assertEquals(estradiol.atoms.size, layout.size)
        assertEquals(0, MoleculeModel.countBondCrossings(layout, estradiol))
        estradiol.bonds.forEach { assertEquals(1.0, bondLength(layout, it), 1e-3) }

        // 双环（萘）与单环（苯）同样不许交叉
        listOf("c1ccc2ccccc2c1", "c1ccccc1").forEach { smiles ->
            val mol = MoleculeModel.parse(smiles)
            assertEquals(
                smiles,
                0,
                MoleculeModel.countBondCrossings(MoleculeModel.layout2d(mol), mol)
            )
        }
    }
}
