package ai.shuyan.studygo.data.mistake

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

@Serializable
data class MistakeRecord(
    val id: String,
    val lessonTitle: String,
    val prompt: String,
    val explanation: String,
    val answer: String,
    val subject: String = "未分类",
    val at: Long = System.currentTimeMillis()
)

/** 错题本存储：SharedPreferences 存 JSON，够 0.1 用；后续换 Room 也不影响上层。 */
class MistakeStore(context: Context) {

    private val sp = context.getSharedPreferences("studygo_mistakes", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val serializer = ListSerializer(MistakeRecord.serializer())

    private val _items = MutableStateFlow(read())
    val items: StateFlow<List<MistakeRecord>> = _items.asStateFlow()

    private fun read(): List<MistakeRecord> {
        val raw = sp.getString(KEY, null) ?: return emptyList()
        return runCatching { json.decodeFromString(serializer, raw) }.getOrElse { emptyList() }
    }

    private fun write(list: List<MistakeRecord>) {
        _items.value = list
        sp.edit().putString(KEY, json.encodeToString(serializer, list)).apply()
    }

    fun add(record: MistakeRecord) {
        val list = _items.value
        if (list.any { it.prompt == record.prompt && it.lessonTitle == record.lessonTitle }) return
        write(listOf(record) + list)
    }

    fun remove(id: String) = write(_items.value.filterNot { it.id == id })

    fun clear() = write(emptyList())

    companion object {
        private const val KEY = "mistakes"
    }
}
