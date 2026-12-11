package ai.shuyan.studygo.data.lesson

import ai.shuyan.studygo.core.debug.DebugLog
import ai.shuyan.studygo.core.prompt.SgPrompt
import ai.shuyan.studygo.data.net.ChatClient
import ai.shuyan.studygo.data.net.ChatEvent
import ai.shuyan.studygo.data.net.ChatMessage
import ai.shuyan.studygo.data.provider.ProviderStore
import kotlinx.coroutines.flow.toList
import kotlinx.serialization.json.Json

/**
 * 让模型现场「备课」：输出严格 JSON 的板书脚本 + 练习题，App 解析后直接进黑板。
 * 模型只写内容，渲染由本地引擎负责（公式走 KaTeX、分子式走 smiles-drawer、函数图走 function-plot）。
 */
class LessonGenerator(private val store: ProviderStore) {

    private val client = ChatClient(store)
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    suspend fun generate(topic: String): Result<LessonPack> = runCatching {
        val messages = listOf(
            ChatMessage(ChatMessage.ROLE_SYSTEM, SYSTEM_PROMPT),
            ChatMessage(ChatMessage.ROLE_USER, "课题：" + topic)
        )
        val buffer = StringBuilder()
        client.stream(messages).toList().forEach { event ->
            when (event) {
                is ChatEvent.Text -> buffer.append(event.delta)
                is ChatEvent.Failed -> error(event.message)
                else -> Unit
            }
        }
        val raw = buffer.toString()
        DebugLog.log("LESSON", "raw chars=" + raw.length)
        val payload = extractJson(raw) ?: error("模型没按要求返回 JSON")
        val parsed = json.decodeFromString(BoardBundle.serializer(), payload)
        LessonPack(
            script = BoardScript(title = parsed.title, steps = parsed.steps),
            practice = PracticeSet(
                lessonId = parsed.title,
                items = parsed.practice.map { item ->
                    PracticeItem(
                        id = item.id,
                        kind = item.kind,
                        prompt = item.prompt,
                        explanation = item.explanation,
                        hints = item.hints,
                        options = item.options.map { PracticeOption(it.id, it.text) },
                        answer = item.answer,
                        tolerance = item.tolerance
                    )
                }
            )
        )
    }

    private fun extractJson(raw: String): String? {
        val start = raw.indexOf('{')
        val end = raw.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        return raw.substring(start, end + 1)
    }

    companion object {
        /** 板书专属的 JSON schema：字段、t 取值范围、每段 op 数、练习题要求。 */
        private val BOARD_SCHEMA = """
只输出 JSON，不要解释、不要代码围栏。

JSON 结构：
{"title":"课程标题","steps":[{"id":"s1","say":"这一段要念的一句话（口语，40字内）","ops":[{"id":"o1","t":"title|h|p|bullet|formula|highlight|underline|wave|circle|mol|plot|fbd|anim","text":"内容"}]}],"practice":[{"id":"i1","kind":"choice|number","prompt":"题干","explanation":"解析","hints":[],"options":[{"id":"a","text":"选项"}],"answer":"b 或 数值字符串","tolerance":0.1}]}

规则：
- 4 到 6 个 steps，每段 ops 2 到 4 个；先给直观现象，再给结论，最后给公式。
- t=formula 的 text 必须是纯 LaTeX，不要美元符；公式里出现中文要包进 \text{}（例如 "F_{\text{合}} = ma"）。
- t=mol 的 text 是 SMILES 字符串（化学课用）。
- t=plot 的 text 是函数表达式（例如 "2x" 或 "x^2-2"），物理课画速度-时间或位移-时间图。
- t=fbd 的 text 固定写 "incline"，会渲染成斜面受力示意图。
- t=wave 的 text 是一句话，会被画上波浪下划线，用来强调这一节最该记住的那句。
- t=circle 的 text 是一句结论，会被手绘圈圈出来，一段里最多用一个。
- t=anim 的 text 写模板名，会播放一段会动的演示：parabola（平抛）、shm（简谐振动）、decompose（斜面上的力分解），一段最多一个。
- practice 出 2 题（1 道选择 + 1 道数值），answer 与 options.id 对应。
""".trimIndent()

        /** 共同底线（身份/教学范围/语气/禁止项）与写法约定统一来自 SgPrompt，这里不复制。 */
        private val SYSTEM_PROMPT: String = SgPrompt.board(BOARD_SCHEMA)
    }
}

data class LessonPack(val script: BoardScript, val practice: PracticeSet)

@kotlinx.serialization.Serializable
internal data class BoardBundle(
    val title: String = "这节课",
    val steps: List<BoardStep> = emptyList(),
    val practice: List<PracticeBundle> = emptyList()
)

@kotlinx.serialization.Serializable
internal data class PracticeBundle(
    val id: String = "i1",
    val kind: String = "choice",
    val prompt: String = "",
    val explanation: String = "",
    val hints: List<String> = emptyList(),
    val options: List<OptionBundle> = emptyList(),
    val answer: String = "",
    val tolerance: Double = 0.1
)

@kotlinx.serialization.Serializable
internal data class OptionBundle(val id: String = "a", val text: String = "")
