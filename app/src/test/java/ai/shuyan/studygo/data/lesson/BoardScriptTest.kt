package ai.shuyan.studygo.data.lesson

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * BoardScript / BoardStep / BoardOp / PracticeSet 的 kotlinx JSON 契约，
 * 加上内置 demo 数据的自洽性。被测类型：data/lesson/BoardScript.kt:10-221。
 */
class BoardScriptTest {

    private val json = Json

    private val minimalScript = """
        {
          "title": "受力分析",
          "steps": [
            {"id": "s1", "say": "先找施力物体", "ops": [{"id": "o1", "t": "p", "text": "物体受两个力"}]}
          ]
        }
    """.trimIndent()

    @Test
    fun decodesMinimalScript() {
        val script = json.decodeFromString(BoardScript.serializer(), minimalScript)
        assertEquals("受力分析", script.title)
        assertEquals(1, script.steps.size)
        assertEquals("s1", script.steps[0].id)
        assertEquals("先找施力物体", script.steps[0].say)
        assertEquals(1, script.steps[0].ops.size)
        assertEquals(BoardOp("o1", "p", "物体受两个力"), script.steps[0].ops[0])
    }

    @Test
    fun practiceItemDefaultsApply() {
        val raw = """
            {"lessonId": "demo-x", "items": [{"id": "i1", "kind": "choice", "prompt": "1+1=?"}]}
        """.trimIndent()
        val set = json.decodeFromString(PracticeSet.serializer(), raw)
        val item = set.items[0]
        assertEquals("demo-x", set.lessonId)
        assertEquals(PracticeItem.KIND_CHOICE, item.kind)
        assertEquals("", item.explanation)
        assertTrue(item.hints.isEmpty())
        assertTrue(item.options.isEmpty())
        assertEquals("", item.answer)
        assertEquals(0.0, item.tolerance, 0.0)
        assertEquals(1, item.difficulty)
    }

    @Test
    fun demoScriptsSurviveJsonRoundTrip() {
        listOf(DemoLessons.freeBody, DemoLessons.chemistry).forEach { script ->
            val text = json.encodeToString(BoardScript.serializer(), script)
            assertEquals(script, json.decodeFromString(BoardScript.serializer(), text))
        }
    }

    @Test
    fun demoOpTypesAreKnownAndTextNotBlank() {
        val known = setOf(
            BoardOp.TYPE_TITLE, BoardOp.TYPE_HEADING, BoardOp.TYPE_PARAGRAPH,
            BoardOp.TYPE_FORMULA, BoardOp.TYPE_HIGHLIGHT, BoardOp.TYPE_UNDERLINE,
            BoardOp.TYPE_WAVE, BoardOp.TYPE_CIRCLE, BoardOp.TYPE_BULLET,
            BoardOp.TYPE_MOL, BoardOp.TYPE_PLOT, BoardOp.TYPE_FBD,
            BoardOp.TYPE_ANIM, BoardOp.TYPE_MERMAID, BoardOp.TYPE_FLOW
        )
        listOf(DemoLessons.freeBody, DemoLessons.chemistry).forEach { script ->
            assertTrue(script.title.isNotBlank())
            assertTrue(script.steps.isNotEmpty())
            script.steps.forEach { step ->
                assertTrue(step.say.isNotBlank())
                assertTrue(step.ops.isNotEmpty())
                step.ops.forEach { op ->
                    assertTrue("unknown op type: " + op.t, op.t in known)
                    assertTrue("blank op text: " + op.id, op.text.isNotBlank())
                }
            }
        }
    }

    @Test
    fun demoIdsAreUnique() {
        listOf(DemoLessons.freeBody, DemoLessons.chemistry).forEach { script ->
            val stepIds = script.steps.map { it.id }
            assertEquals(stepIds.size, stepIds.toSet().size)
            val opIds = script.steps.flatMap { it.ops }.map { it.id }
            assertEquals(opIds.size, opIds.toSet().size)
        }
    }

    @Test
    fun practiceItemsAreSelfConsistent() {
        listOf(DemoLessons.practice, DemoLessons.chemistryPractice).forEach { set ->
            assertTrue(set.lessonId.isNotBlank())
            assertTrue(set.items.isNotEmpty())
            set.items.forEach { item ->
                assertTrue(item.id, item.prompt.isNotBlank())
                assertTrue(item.tolerance >= 0.0)
                when (item.kind) {
                    PracticeItem.KIND_CHOICE -> assertTrue(
                        "choice answer must be one of the option ids: " + item.id,
                        item.options.any { it.id == item.answer }
                    )
                    PracticeItem.KIND_NUMBER -> assertNotNull(
                        "number answer must parse: " + item.id,
                        item.answer.toDoubleOrNull()
                    )
                    else -> assertTrue("unexpected item kind: " + item.kind, false)
                }
            }
        }
        val numeric = DemoLessons.practice.items.first { it.id == "i2" }
        assertEquals(3.0, numeric.answer.toDouble(), 1e-9)
        assertEquals(0.1, numeric.tolerance, 1e-9)
    }
}
