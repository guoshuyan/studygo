package ai.shuyan.studygo.data.qa

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** 课上「举手提问」的一问一答：讲课语境 + 问题 + 老师回答。 */
@Serializable
data class BoardQa(
    val id: String,
    val lessonTitle: String,
    val stepIndex: Int = 0,
    /** 提问时老师正在讲的那句话，作为语境一起存，历史里能看懂当时在讲什么。 */
    val stepSay: String = "",
    val question: String,
    val answer: String,
    val at: Long = System.currentTimeMillis()
)

/** 提问记录存储：SharedPreferences 存 JSON（与 MistakeStore 同一套做法），最多留 300 条。 */
class QaStore(context: Context) {

    private val sp = context.getSharedPreferences("studygo_board_qa", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val serializer = ListSerializer(BoardQa.serializer())

    private val _items = MutableStateFlow(read())
    val items: StateFlow<List<BoardQa>> = _items.asStateFlow()

    private fun read(): List<BoardQa> {
        val raw = sp.getString(KEY, null) ?: return emptyList()
        return runCatching { json.decodeFromString(serializer, raw) }.getOrElse { emptyList() }
    }

    private fun write(list: List<BoardQa>) {
        val capped = list.take(MAX_ITEMS)
        _items.value = capped
        sp.edit().putString(KEY, json.encodeToString(serializer, capped)).apply()
    }

    fun add(record: BoardQa) = write(listOf(record) + _items.value.filterNot { it.id == record.id })

    fun remove(id: String) = write(_items.value.filterNot { it.id == id })

    fun clear() = write(emptyList())

    companion object {
        private const val KEY = "board_qa"
        private const val MAX_ITEMS = 300
    }
}
