package ai.shuyan.studygo.feature.chat

import android.content.Context
import ai.shuyan.studygo.core.debug.DebugLog
import ai.shuyan.studygo.core.prompt.SgPrompt
import ai.shuyan.studygo.data.AppPrefs
import ai.shuyan.studygo.data.Persona
import ai.shuyan.studygo.data.chat.ChatSession
import ai.shuyan.studygo.data.chat.ChatSessionStore
import ai.shuyan.studygo.data.chat.StoredMessage
import ai.shuyan.studygo.data.net.ChatClient
import ai.shuyan.studygo.data.net.ChatEvent
import ai.shuyan.studygo.data.net.ChatMessage
import ai.shuyan.studygo.data.net.Price
import ai.shuyan.studygo.data.net.PriceTable
import ai.shuyan.studygo.data.net.Usage
import ai.shuyan.studygo.data.provider.ProviderStore
import ai.shuyan.studygo.data.usage.UsageRecord
import ai.shuyan.studygo.data.usage.UsageStore
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ChatUiState(
    val messages: List<ChatMessage> = emptyList(),
    val streaming: Boolean = false,
    val usage: Usage = Usage(),
    val error: String? = null,
    val ready: Boolean = false,
    val providerName: String = "",
    val modelName: String = "",
    /** 当前服务商 + 模型的单价；null 表示没有价格表，界面就不显示金额。 */
    val price: Price? = null,
    /** 会话列表（只带元信息，正文按需从 ChatSessionStore 取）。 */
    val sessions: List<ChatSession> = emptyList(),
    val sessionId: String = "",
    val sessionTitle: String = "",
    /** 用户手动点了停止。 */
    val stopped: Boolean = false,
    /** 本轮已正常生成完成。 */
    val finished: Boolean = false
)

class ChatViewModel(
    private val prefs: AppPrefs,
    private val store: ProviderStore,
    context: Context
) : ViewModel() {

    private val client = ChatClient(store)
    private val sessionStore = ChatSessionStore(context)

    /** 每次请求结束记一条用量流水；与统计页共享同一个进程内状态。 */
    private val usageStore = UsageStore(context)

    private val _state = MutableStateFlow(ChatUiState())
    val state: StateFlow<ChatUiState> = _state.asStateFlow()

    private var job: Job? = null
    private var lastSaveAt = 0L
    private var charsSinceSave = 0

    /** 本轮开始前的 usage 快照：state.usage 是全会话累加值，差值才是本轮增量。 */
    private var turnBase = Usage()

    /** 本轮是否已经落过流水，避免 Done 之后 stop 再记一条。 */
    private var turnRecorded = true

    init {
        refreshConfig()
        restoreLastSession()
    }

    fun refreshConfig() {
        val bundle = store.bundle.value
        val provider = bundle.activeProvider()
        val model = bundle.activeModel()
        val price = if (provider != null && model != null) {
            PriceTable.priceOf(provider.id, model.id, prefs.priceOverride(provider.id, model.id))
        } else {
            null
        }
        _state.update {
            it.copy(
                ready = provider?.hasKey == true && model != null,
                providerName = provider?.name.orEmpty(),
                modelName = model?.label.orEmpty(),
                price = price
            )
        }
    }

    fun dismissError() = _state.update { it.copy(error = null) }

    fun simulateError() {
        DebugLog.log("DEBUG", "inject error")
        _state.update { it.copy(error = "调试：这条错误是我自己注入的") }
    }

    fun clear() {
        job?.cancel()
        job = null
        _state.update {
            it.copy(messages = emptyList(), streaming = false, error = null, stopped = false, finished = false)
        }
        persistCurrent()
    }

    fun stop() {
        job?.cancel()
        job = null
        _state.update { current ->
            // 和 Failed 同一判据：一个字都没吐出来的空气泡不留
            val keep = if (current.messages.lastOrNull()?.content.isNullOrBlank()) {
                current.messages.dropLast(1)
            } else {
                current.messages
            }
            current.copy(messages = keep, streaming = false, stopped = true, finished = false)
        }
        // 手动停止也记一条：已经吐出来的 token 是真的花掉了
        recordTurnUsage()
        persistCurrent()
    }

    fun newSession() {
        job?.cancel()
        job = null
        val now = System.currentTimeMillis()
        val session = ChatSession(id = "s" + now, title = DEFAULT_TITLE, createdAt = now, updatedAt = now)
        sessionStore.save(session)
        _state.update {
            it.copy(
                messages = emptyList(),
                streaming = false,
                error = null,
                stopped = false,
                finished = false,
                sessionId = session.id,
                sessionTitle = session.title,
                sessions = withMeta(it.sessions, session)
            )
        }
    }

    fun switchSession(id: String) {
        if (id == _state.value.sessionId) return
        job?.cancel()
        job = null
        persistCurrent()
        val target = sessionStore.sessions().firstOrNull { it.id == id } ?: return
        sessionStore.markLast(target.id)
        _state.update {
            it.copy(
                messages = target.messages.map { stored -> ChatMessage(stored.role, stored.content, stored.images) },
                streaming = false,
                error = null,
                stopped = false,
                finished = false,
                sessionId = target.id,
                sessionTitle = target.title,
                sessions = withMeta(it.sessions, target)
            )
        }
    }

    fun deleteSession(id: String) {
        sessionStore.delete(id)
        val rest = sessionStore.sessions()
        val metas = rest.map { it.copy(messages = emptyList()) }
        if (rest.any { it.id == _state.value.sessionId }) {
            _state.update { it.copy(sessions = metas) }
            return
        }
        job?.cancel()
        job = null
        val next = rest.firstOrNull()
        if (next != null) sessionStore.markLast(next.id)
        _state.update {
            it.copy(
                sessions = metas,
                sessionId = next?.id.orEmpty(),
                sessionTitle = next?.title.orEmpty(),
                messages = next?.messages
                    ?.map { stored -> ChatMessage(stored.role, stored.content, stored.images) }
                    ?: emptyList(),
                streaming = false,
                error = null,
                stopped = false,
                finished = false
            )
        }
    }

    /** 冷启动恢复「最近一次会话」。 */
    private fun restoreLastSession() {
        val all = sessionStore.sessions()
        val metas = all.map { it.copy(messages = emptyList()) }
        val current = all.firstOrNull { it.id == sessionStore.lastId() } ?: all.firstOrNull()
        if (current == null) {
            _state.update { it.copy(sessions = metas) }
            return
        }
        _state.update {
            it.copy(
                sessions = metas,
                sessionId = current.id,
                sessionTitle = current.title,
                messages = current.messages.map { stored -> ChatMessage(stored.role, stored.content, stored.images) }
            )
        }
        DebugLog.log("CHAT", "restore session=" + current.id + " msgs=" + current.messages.size)
    }

    /** 立即落盘当前会话：发送后、流式节流点、停止/完成/失败、清空时各调一次。 */
    private fun persistCurrent() {
        val current = _state.value
        if (current.sessionId.isBlank()) return
        val now = System.currentTimeMillis()
        val session = ChatSession(
            id = current.sessionId,
            title = current.sessionTitle.ifBlank { DEFAULT_TITLE },
            createdAt = now,
            updatedAt = now,
            messages = current.messages.map { StoredMessage(it.role, it.content, it.images) }
        )
        sessionStore.save(session)
        lastSaveAt = now
        charsSinceSave = 0
        _state.update { it.copy(sessions = withMeta(it.sessions, session)) }
    }

    private fun withMeta(list: List<ChatSession>, session: ChatSession): List<ChatSession> =
        (listOf(session.copy(messages = emptyList())) + list.filterNot { it.id == session.id })
            .sortedByDescending { it.updatedAt }
            .take(ChatSessionStore.MAX_SESSIONS)

    /** 图片上限：单次最多 4 张、单张（base64 解码后）≤8MB。 */
    private fun checkImages(images: List<String>): String? {
        if (images.size > MAX_IMAGES) return "一次最多发 " + MAX_IMAGES + " 张图片"
        if (images.any { imageBytes(it) > MAX_IMAGE_BYTES }) return "单张图片不能超过 8MB"
        return null
    }

    private fun titleOf(text: String): String {
        val one = text.replace('\n', ' ').trim()
        if (one.isEmpty()) return DEFAULT_TITLE
        return if (one.length <= TITLE_CHARS) one else one.take(TITLE_CHARS) + "…"
    }

    fun send(raw: String, images: List<String> = emptyList()) {
        val text = raw.trim()
        if ((text.isEmpty() && images.isEmpty()) || _state.value.streaming) return
        if (!_state.value.ready) {
            _state.update { it.copy(error = "先去「我的 → 服务商」配好 Key 和模型") }
            return
        }
        val limit = checkImages(images)
        if (limit != null) {
            _state.update { it.copy(error = limit) }
            return
        }
        if (_state.value.sessionId.isBlank()) {
            val now = System.currentTimeMillis()
            _state.update { it.copy(sessionId = "s" + now, sessionTitle = DEFAULT_TITLE) }
        }
        // 会话的第一条用户消息决定标题
        val title = if (_state.value.messages.isEmpty()) titleOf(text) else _state.value.sessionTitle

        val history = _state.value.messages +
            ChatMessage(ChatMessage.ROLE_USER, text, images) +
            ChatMessage(ChatMessage.ROLE_ASSISTANT, "")

        _state.update {
            it.copy(
                messages = history,
                streaming = true,
                error = null,
                stopped = false,
                finished = false,
                sessionTitle = title
            )
        }
        persistCurrent()
        DebugLog.log("CHAT", "send chars=" + text.length)
        // 本轮增量 = 请求结束时的 usage - 开跑前的快照
        turnBase = _state.value.usage
        turnRecorded = false

        val persona = prefs.activePersona()

        job = viewModelScope.launch {
            val request = buildList {
                add(ChatMessage(ChatMessage.ROLE_SYSTEM, systemPrompt(persona)))
                addAll(history.dropLast(1))
            }

            client.stream(request).collect { event ->
                when (event) {
                    is ChatEvent.Text -> appendToLast(event.delta)

                    is ChatEvent.Metered -> _state.update { current ->
                        current.copy(
                            usage = Usage(
                                promptTokens = current.usage.promptTokens + event.usage.promptTokens,
                                completionTokens = current.usage.completionTokens + event.usage.completionTokens,
                                totalTokens = current.usage.totalTokens + event.usage.totalTokens
                            )
                        )
                    }

                    ChatEvent.Done -> {
                        DebugLog.log("CHAT", "done tokens=" + _state.value.usage.totalTokens)
                        _state.update { it.copy(streaming = false, finished = true, stopped = false) }
                        recordTurnUsage()
                        persistCurrent()
                    }

                    is ChatEvent.Failed -> {
                        _state.update { current ->
                            val trimmed = if (current.messages.lastOrNull()?.content.isNullOrBlank()) {
                                current.messages.dropLast(1)
                            } else {
                                current.messages
                            }
                            current.copy(
                                messages = trimmed,
                                streaming = false,
                                error = event.message,
                                finished = false
                            )
                        }
                        // 失败前已经计费的 token 也要落账
                        recordTurnUsage()
                        persistCurrent()
                    }
                }
            }
        }
    }

    /**
     * 把本轮 usage 增量写成一条流水（照 RikkaHub UsageRecorder.kt:53-72 / 96-102：
     * 一轮一行、provider/model 取当时的名字做快照、没有 token 就不记）。
     */
    private fun recordTurnUsage(kind: String = UsageRecord.KIND_CHAT) {
        if (turnRecorded) return
        turnRecorded = true
        val current = _state.value.usage
        val prompt = current.promptTokens - turnBase.promptTokens
        val completion = current.completionTokens - turnBase.completionTokens
        val delta = current.totalTokens - turnBase.totalTokens
        val total = if (delta > 0) delta else prompt + completion
        if (prompt <= 0 && completion <= 0 && total <= 0) return

        val bundle = store.bundle.value
        val provider = bundle.activeProvider()
        val model = bundle.activeModel()
        usageStore.add(
            UsageRecord(
                id = java.util.UUID.randomUUID().toString(),
                at = System.currentTimeMillis(),
                providerId = provider?.id.orEmpty(),
                providerName = provider?.name.orEmpty(),
                modelId = model?.id.orEmpty(),
                modelName = model?.label.orEmpty(),
                promptTokens = prompt.coerceAtLeast(0),
                completionTokens = completion.coerceAtLeast(0),
                totalTokens = total.coerceAtLeast(0),
                kind = kind
            )
        )
    }

    private fun appendToLast(delta: String) {
        _state.update { current ->
            val last = current.messages.lastOrNull() ?: return@update current
            val updated = current.messages.dropLast(1) + last.copy(content = last.content + delta)
            current.copy(messages = updated)
        }
        // 流式期间节流落盘：满 200 字或距上次写盘满 600ms 才写一次，避免每帧写盘
        charsSinceSave += delta.length
        if (charsSinceSave >= SAVE_CHARS || System.currentTimeMillis() - lastSaveAt >= SAVE_INTERVAL_MS) {
            persistCurrent()
        }
    }

    /** 提示词只从 SgPrompt 取（与板书侧共用 BASE，别在这里另写一份格式约定）。 */
    private fun systemPrompt(persona: Persona): String =
        SgPrompt.chat(persona.prompt.ifBlank { persona.description })

    companion object {
        const val MAX_IMAGES = 4
        const val MAX_IMAGE_BYTES = 8 * 1024 * 1024

        private const val DEFAULT_TITLE = "新对话"
        private const val TITLE_CHARS = 16
        private const val SAVE_INTERVAL_MS = 600L
        private const val SAVE_CHARS = 200

        /** data URL 里 base64 段的解码长度估算：不真解码，避免几 MB 的临时数组。 */
        fun imageBytes(dataUrl: String): Int {
            val base64 = dataUrl.substringAfter("base64,", "")
            if (base64.isEmpty()) return 0
            val padding = when {
                base64.endsWith("==") -> 2
                base64.endsWith("=") -> 1
                else -> 0
            }
            return base64.length / 4 * 3 - padding
        }

        fun factory(prefs: AppPrefs, store: ProviderStore, context: Context) = viewModelFactory {
            initializer { ChatViewModel(prefs, store, context) }
        }
    }
}
