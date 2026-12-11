package ai.shuyan.studygo.data.usage

import android.content.Context
import android.content.SharedPreferences
import ai.shuyan.studygo.data.net.PriceTable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/**
 * 一次模型请求的 token 用量流水（照 RikkaHub 的 UsageRecordEntity，见
 * `data/db/entity/UsageRecordEntity.kt:18-43`）。
 *
 * 和消息分开存：清空会话不影响统计；providerName / modelName 是**当时的快照**，
 * 服务商或模型被删掉之后排行里还认得出是谁。
 */
@Serializable
data class UsageRecord(
    val id: String,
    /** 请求结束时刻（毫秒）。 */
    val at: Long = System.currentTimeMillis(),
    val providerId: String = "",
    val providerName: String = "",
    val modelId: String = "",
    val modelName: String = "",
    val promptTokens: Int = 0,
    val completionTokens: Int = 0,
    val totalTokens: Int = 0,
    /** "chat"（对话）/ "qa"（课上举手提问，留给 BoardTutor 接入）。 */
    val kind: String = KIND_CHAT
) {
    companion object {
        const val KIND_CHAT = "chat"
        const val KIND_QA = "qa"
    }
}

/** 统计范围；[days] 为空表示全部（按自然月分桶，照 RikkaHub StatsVM.kt:37-42 / 140-142）。 */
enum class UsageRange(val days: Int?) {
    WEEK(7),
    MONTH(30),
    ALL(null);

    val label: String
        get() = when (this) {
            WEEK -> "7 天"
            MONTH -> "30 天"
            ALL -> "全部"
        }
}

/** 一段范围的合计（照 RikkaHub 的 UsageTotals，DAO.kt:57-61）。 */
data class UsageTotals(
    val requests: Int = 0,
    val promptTokens: Long = 0,
    val completionTokens: Long = 0
) {
    val totalTokens: Long get() = promptTokens + completionTokens
}

/** 柱状图的一根柱：按天时是当天，按月时是当月 1 号（StatsVM.kt:44-52）。 */
data class UsagePoint(
    val date: LocalDate,
    val promptTokens: Long,
    val completionTokens: Long
) {
    val totalTokens: Long get() = promptTokens + completionTokens
}

/** 趋势图数据：点 + 分桶粒度（真 / 按月），两者必须一起用。 */
data class UsageTrend(
    val points: List<UsagePoint> = emptyList(),
    val byMonth: Boolean = false
)

/** 排行条目：主标题是模型/服务商名，副标题是它的归属。 */
data class UsageRank(
    val key: String,
    val label: String,
    val sublabel: String,
    val tokens: Long
)

/**
 * 用量流水存储：SharedPreferences 存 JSON（与 QaStore / MistakeStore 同一套做法），最多留 5000 条，
 * 超了丢最旧。列表天然倒序（新的加在最前），聚合不用再排序。
 *
 * 多个实例共享同一个进程内 [MutableStateFlow]：ChatViewModel 记完一条，
 * 已经打开的统计页不用重建也能看到。
 */
class UsageStore(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val serializer = ListSerializer(UsageRecord.serializer())
    private val state: MutableStateFlow<List<UsageRecord>> = sharedState(prefs, json, serializer)

    val items: StateFlow<List<UsageRecord>> = state.asStateFlow()

    /** 记一条流水：id 重复的旧记录先去掉，totalTokens 没填就用输入+输出补上。 */
    fun add(record: UsageRecord) {
        val normalized = if (record.totalTokens > 0) {
            record
        } else {
            record.copy(totalTokens = record.promptTokens + record.completionTokens)
        }
        if (normalized.totalTokens <= 0) return
        write((listOf(normalized) + state.value.filterNot { it.id == normalized.id }).take(MAX_RECORDS))
    }

    fun clear() = write(emptyList())

    // ---- 聚合 ----

    /** 全部流水里的总 token（「我的」入口行副标题用）。 */
    fun totalTokens(): Long = state.value.sumOf { it.totalTokens.toLong() }

    fun records(range: UsageRange, now: LocalDate = LocalDate.now()): List<UsageRecord> {
        val days = range.days ?: return state.value
        val start = now.minusDays(days - 1L)
        return state.value.filter { record ->
            val day = dayOf(record.at)
            !day.isBefore(start) && !day.isAfter(now)
        }
    }

    fun totals(range: UsageRange, now: LocalDate = LocalDate.now()): UsageTotals {
        val list = records(range, now)
        var prompt = 0L
        var completion = 0L
        list.forEach { record ->
            prompt += record.promptTokens
            completion += record.completionTokens
        }
        return UsageTotals(requests = list.size, promptTokens = prompt, completionTokens = completion)
    }

    /**
     * 趋势图的点。7 天 / 30 天按**天**补齐（没有用量的日子补 0，柱子才均匀排开，StatsVM.kt:164-171）；
     * 全部范围按**月**（一年以上的天天柱子会细成一条线，且 RikkaHub 同样按月，StatsPage.kt:476-482）。
     */
    fun trend(range: UsageRange, now: LocalDate = LocalDate.now()): UsageTrend {
        val list = records(range, now)
        if (range == UsageRange.ALL) {
            return UsageTrend(monthlyPoints(list, now), byMonth = true)
        }
        val start = now.minusDays((range.days ?: 1) - 1L)
        val prompt = HashMap<LocalDate, Long>()
        val completion = HashMap<LocalDate, Long>()
        list.forEach { record ->
            val day = dayOf(record.at)
            prompt[day] = (prompt[day] ?: 0L) + record.promptTokens
            completion[day] = (completion[day] ?: 0L) + record.completionTokens
        }
        val points = generateSequence(start) { it.plusDays(1) }
            .takeWhile { !it.isAfter(now) }
            .map { day -> UsagePoint(day, prompt[day] ?: 0L, completion[day] ?: 0L) }
            .toList()
        return UsageTrend(points, byMonth = false)
    }

    fun byModel(range: UsageRange, now: LocalDate = LocalDate.now()): List<UsageRank> =
        rank(range, now) { record ->
            val key = record.providerId + "/" + record.modelId
            UsageRank(
                key = key,
                label = record.modelName.ifBlank { record.modelId.ifBlank { UNKNOWN_MODEL } },
                sublabel = record.providerName,
                tokens = 0
            )
        }

    fun byProvider(range: UsageRange, now: LocalDate = LocalDate.now()): List<UsageRank> =
        rank(range, now) { record ->
            UsageRank(
                key = record.providerId,
                label = record.providerName.ifBlank { record.providerId.ifBlank { UNKNOWN_PROVIDER } },
                sublabel = "",
                tokens = 0
            )
        }

    /** 每天请求次数（热力图用，照 DAO.kt:30-35 的 getRequestCountPerDay）。 */
    fun requestsPerDay(): Map<LocalDate, Int> {
        val counts = LinkedHashMap<LocalDate, Int>()
        state.value.forEach { record ->
            val day = dayOf(record.at)
            counts[day] = (counts[day] ?: 0) + 1
        }
        return counts
    }

    /** 金额估算（￥）：只算价格表里查得到的记录；一条都查不到就返回 null，界面不显示金额。 */
    fun estimatedCost(range: UsageRange, now: LocalDate = LocalDate.now()): Double? {
        var cost = 0.0
        var priced = 0
        for (record in records(range, now)) {
            val price = PriceTable.priceOf(record.providerId, record.modelId) ?: continue
            cost += record.promptTokens / 1000.0 * price.inputPerK
            cost += record.completionTokens / 1000.0 * price.outputPerK
            priced++
        }
        return if (priced == 0) null else cost
    }

    private fun rank(
        range: UsageRange,
        now: LocalDate,
        bucketOf: (UsageRecord) -> UsageRank
    ): List<UsageRank> {
        val buckets = LinkedHashMap<String, UsageRank>()
        records(range, now).forEach { record ->
            val item = bucketOf(record)
            val exist = buckets[item.key]
            buckets[item.key] = if (exist == null) {
                item.copy(tokens = record.totalTokens.toLong())
            } else {
                exist.copy(tokens = exist.tokens + record.totalTokens)
            }
        }
        return buckets.values.filter { it.tokens > 0 }.sortedByDescending { it.tokens }
    }

    private fun monthlyPoints(list: List<UsageRecord>, now: LocalDate): List<UsagePoint> {
        if (list.isEmpty()) return emptyList()
        val prompt = HashMap<YearMonth, Long>()
        val completion = HashMap<YearMonth, Long>()
        var first: YearMonth? = null
        list.forEach { record ->
            val month = YearMonth.from(dayOf(record.at))
            val existing = first
            if (existing == null || month.isBefore(existing)) first = month
            prompt[month] = (prompt[month] ?: 0L) + record.promptTokens
            completion[month] = (completion[month] ?: 0L) + record.completionTokens
        }
        val start = first ?: return emptyList()
        val current = YearMonth.from(now)
        return generateSequence(start) { it.plusMonths(1) }
            .takeWhile { !it.isAfter(current) }
            .map { month ->
                UsagePoint(month.atDay(1), prompt[month] ?: 0L, completion[month] ?: 0L)
            }
            .toList()
    }

    private fun write(list: List<UsageRecord>) {
        state.value = list
        prefs.edit().putString(KEY, json.encodeToString(serializer, list)).apply()
    }

    companion object {
        private const val PREF_NAME = "studygo_usage"
        private const val KEY = "usage_records"

        /** 上限 5000 条：按一天 20 次请求算能留 8 个月，足够看趋势又不会把 SharedPreferences 撑爆。 */
        const val MAX_RECORDS = 5000

        private const val UNKNOWN_MODEL = "未知模型"
        private const val UNKNOWN_PROVIDER = "未知服务商"

        @Volatile
        private var shared: MutableStateFlow<List<UsageRecord>>? = null

        fun dayOf(at: Long): LocalDate =
            Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalDate()

        @Synchronized
        private fun sharedState(
            prefs: SharedPreferences,
            json: Json,
            serializer: kotlinx.serialization.KSerializer<List<UsageRecord>>
        ): MutableStateFlow<List<UsageRecord>> {
            shared?.let { return it }
            val raw = prefs.getString(KEY, null)
            val loaded = if (raw.isNullOrBlank()) {
                emptyList()
            } else {
                runCatching { json.decodeFromString(serializer, raw) }.getOrElse { emptyList() }
            }
            return MutableStateFlow(loaded).also { shared = it }
        }
    }
}
