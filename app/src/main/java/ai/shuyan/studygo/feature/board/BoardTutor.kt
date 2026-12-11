package ai.shuyan.studygo.feature.board

import ai.shuyan.studygo.core.prompt.SgPrompt
import ai.shuyan.studygo.data.Persona
import ai.shuyan.studygo.data.net.ChatClient
import ai.shuyan.studygo.data.net.ChatEvent
import ai.shuyan.studygo.data.net.ChatMessage
import ai.shuyan.studygo.data.provider.ProviderStore
import kotlinx.coroutines.CancellationException

/**
 * 课上「举手提问」：学生打断老师问一句话，拿一段当场回答。
 *
 * 和聊天走同一条 ChatClient 流式链路，提示词只从 [SgPrompt.BASE] 起头，
 * 另外叠一层「你正在讲第几段、刚才念的是哪句」的课堂语境 —— 没有这层语境，
 * 模型只能看到一句孤立的问题，回答会和板书对不上。
 */
internal object BoardTutor {

    /** 美元符单独提出来，免得字符串模板把 `$$` 当成模板起始。 */
    private const val D: String = "\u0024"

    /** 一次提问的结果：[text] 是最终整段（失败时是中文错误文案），[ok] 说明是不是真答出来的。 */
    data class Reply(val text: String, val ok: Boolean)

    /**
     * 提问用的系统提示词：BASE + 人格 + 课堂语境 + 回答要求。
     * 3~6 句、不复述板书、最后固定问一句「要不要重讲」，都是为了让回答接得住讲课节奏。
     */
    fun prompt(persona: Persona, lessonTitle: String, stepIndex: Int, stepSay: String): String = buildString {
        append(SgPrompt.BASE)
        append("\n说话方式补充：")
        append(persona.prompt.ifBlank { persona.description })
        append("\n\n此刻的场景：你正在黑板上给这位学生上课，这节课叫《")
        append(lessonTitle)
        append("》。讲到第 ")
        append(stepIndex + 1)
        append(" 段，你正在讲的是：「")
        append(stepSay)
        append("」。他举手提问了，你要当场回答他。\n")
        append("回答要求：\n")
        append("- 开门见山直接回答，不要复述板书，不要重念刚才那一段，不要反问他「你觉得呢」。\n")
        append("- 用 3~6 句话讲完，必要时举一个具体例子；只讲高一已经学过的内容。\n")
        append("- 不要 Markdown 标题、列表、表格、代码块，也不要样式标签；就当老师开口说话。\n")
        append("- 需要式子时单独成行用 ")
        append(D).append(D).append("...").append(D).append(D)
        append(" 包起来；客户端不渲染行内公式，不要把公式写成单个 ").append(D).append("。\n")
        append("- 最后一句固定问：「要不要我把这一步重讲一遍？」")
    }

    /**
     * 提问 → 回答。收到增量就通过 [onDelta] 交出去（面板边收边显示），
     * 返回值是最终整段：失败时 text 是错误文案、ok=false，调用方照样把它落库。
     */
    suspend fun ask(
        store: ProviderStore,
        persona: Persona,
        lessonTitle: String,
        stepIndex: Int,
        stepSay: String,
        question: String,
        onDelta: (String) -> Unit = {}
    ): Reply {
        val messages = listOf(
            ChatMessage(ChatMessage.ROLE_SYSTEM, prompt(persona, lessonTitle, stepIndex, stepSay)),
            ChatMessage(ChatMessage.ROLE_USER, question.trim())
        )
        val answer = StringBuilder()
        var failure: String? = null
        try {
            ChatClient(store).stream(messages).collect { event ->
                when (event) {
                    is ChatEvent.Text -> {
                        answer.append(event.delta)
                        onDelta(event.delta)
                    }

                    is ChatEvent.Failed -> failure = event.message

                    ChatEvent.Done, is ChatEvent.Metered -> Unit
                }
            }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (error: Exception) {
            val detail = error.message ?: "请稍后再试"
            failure = "问老师失败了：" + detail
        }

        val error = failure
        if (error != null) return Reply(error, false)
        val text = answer.toString().trim()
        return if (text.isEmpty()) Reply("老师这一下没答上来，换个问法再试试。", false) else Reply(text, true)
    }
}
