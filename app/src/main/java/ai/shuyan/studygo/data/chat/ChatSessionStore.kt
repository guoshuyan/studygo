package ai.shuyan.studygo.data.chat

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

/** 落盘的一条消息（图片按 data URL 原样存，和输入框里拿到的格式一致）。 */
@Serializable
data class StoredMessage(
    val role: String,
    val content: String,
    val images: List<String> = emptyList()
)

/** 一个会话；标题自动取首条用户消息前 16 个字。 */
@Serializable
data class ChatSession(
    val id: String,
    val title: String,
    val createdAt: Long,
    val updatedAt: Long,
    val messages: List<StoredMessage> = emptyList()
)

/**
 * 会话持久化：SharedPreferences("studygo_chats") + kotlinx JSON。
 *
 * key 约定：
 *   session_<id>  → 单个会话的 JSON（流式期间的节流落盘只重写这一个 key）
 *   session_ids   → 会话 id 索引（按最近写入排序）
 *   last_session  → 最近一次会话 id，冷启动时用它恢复
 *
 * 上限：最多 20 个会话（超出丢最旧的）、单会话最多 200 条消息。
 */
class ChatSessionStore(context: Context) {

    private val sp = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val strings = ListSerializer(String.serializer())

    /** 全部会话，最新的在前。 */
    fun sessions(): List<ChatSession> =
        ids().mapNotNull { read(it) }.sortedByDescending { it.updatedAt }

    fun lastId(): String? = sp.getString(KEY_LAST, null)

    fun markLast(id: String) {
        sp.edit().putString(KEY_LAST, id).apply()
    }

    fun save(session: ChatSession) {
        val old = read(session.id)
        val merged = session.copy(
            createdAt = old?.createdAt ?: session.createdAt,
            messages = session.messages.takeLast(MAX_MESSAGES)
        )
        val order = listOf(merged.id) + ids().filterNot { it == merged.id }
        val kept = order.take(MAX_SESSIONS)
        val dropped = order.drop(MAX_SESSIONS)
        val editor = sp.edit()
            .putString(KEY_PREFIX + merged.id, json.encodeToString(ChatSession.serializer(), merged))
            .putString(KEY_IDS, json.encodeToString(strings, kept))
            .putString(KEY_LAST, merged.id)
        dropped.forEach { editor.remove(KEY_PREFIX + it) }
        editor.apply()
    }

    fun delete(id: String) {
        val rest = ids().filterNot { it == id }
        sp.edit()
            .remove(KEY_PREFIX + id)
            .putString(KEY_IDS, json.encodeToString(strings, rest))
            .apply()
        if (lastId() == id) {
            val next = rest.firstOrNull()
            if (next == null) sp.edit().remove(KEY_LAST).apply() else markLast(next)
        }
    }

    private fun ids(): List<String> {
        val raw = sp.getString(KEY_IDS, null) ?: return emptyList()
        return runCatching { json.decodeFromString(strings, raw) }.getOrElse { emptyList() }
    }

    private fun read(id: String): ChatSession? {
        val raw = sp.getString(KEY_PREFIX + id, null) ?: return null
        return runCatching { json.decodeFromString(ChatSession.serializer(), raw) }.getOrNull()
    }

    companion object {
        const val MAX_SESSIONS = 20
        const val MAX_MESSAGES = 200

        private const val FILE = "studygo_chats"
        private const val KEY_IDS = "session_ids"
        private const val KEY_LAST = "last_session"
        private const val KEY_PREFIX = "session_"
    }
}
