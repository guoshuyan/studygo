package ai.shuyan.studygo.data

import android.content.Context
import ai.shuyan.studygo.ui.theme.SgBoardPaletteId
import ai.shuyan.studygo.ui.theme.SgThemeId
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** 人格预设：内置 5 个 + 用户自建。 */
@Serializable
data class Persona(
    val id: String,
    val name: String,
    val description: String,
    val prompt: String = "",
    val builtIn: Boolean = false
)

/**
 * 界面类设置（明文、非敏感）。服务商/密钥在 ProviderStore。
 * 公开项目：默认值里不含任何个人信息与密钥。
 */
class AppPrefs(context: Context) {

    private val sp = context.getSharedPreferences("studygo_prefs", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    var appThemeId: String
        get() = sp.getString(KEY_APP_THEME, SgThemeId.Forest.name).orEmpty()
        set(value) = sp.edit().putString(KEY_APP_THEME, value).apply()

    var boardPaletteId: String
        get() = sp.getString(KEY_BOARD, SgBoardPaletteId.Chalk.name).orEmpty()
        set(value) = sp.edit().putString(KEY_BOARD, value).apply()

    var nickname: String
        get() = sp.getString(KEY_NICK, "").orEmpty()
        set(value) = sp.edit().putString(KEY_NICK, value).apply()

    var personaId: String
        get() = sp.getString(KEY_PERSONA, "socratic").orEmpty()
        set(value) = sp.edit().putString(KEY_PERSONA, value).apply()

    var devMode: Boolean
        get() = sp.getBoolean(KEY_DEV, false)
        set(value) = sp.edit().putBoolean(KEY_DEV, value).apply()

    var ttsEnabled: Boolean
        get() = sp.getBoolean(KEY_TTS, false)
        set(value) = sp.edit().putBoolean(KEY_TTS, value).apply()

    fun personas(): List<Persona> {
        val raw = sp.getString(KEY_PERSONA_LIST, null)
        if (raw.isNullOrBlank()) return BUILT_IN_PERSONAS
        val custom = runCatching {
            json.decodeFromString(ListSerializer(Persona.serializer()), raw)
        }.getOrElse { emptyList() }
        return BUILT_IN_PERSONAS + custom.filter { c -> BUILT_IN_PERSONAS.none { it.id == c.id } }
    }

    fun saveCustomPersona(persona: Persona) {
        val raw = sp.getString(KEY_PERSONA_LIST, null)
        val existing = if (raw.isNullOrBlank()) {
            emptyList()
        } else {
            runCatching { json.decodeFromString(ListSerializer(Persona.serializer()), raw) }
                .getOrElse { emptyList() }
        }
        val updated = if (existing.any { it.id == persona.id }) {
            existing.map { if (it.id == persona.id) persona else it }
        } else {
            existing + persona
        }
        sp.edit().putString(
            KEY_PERSONA_LIST,
            json.encodeToString(ListSerializer(Persona.serializer()), updated)
        ).apply()
    }

    fun deleteCustomPersona(id: String) {
        val raw = sp.getString(KEY_PERSONA_LIST, null) ?: return
        val existing = runCatching {
            json.decodeFromString(ListSerializer(Persona.serializer()), raw)
        }.getOrElse { return }
        sp.edit().putString(
            KEY_PERSONA_LIST,
            json.encodeToString(ListSerializer(Persona.serializer()), existing.filterNot { it.id == id })
        ).apply()
        if (personaId == id) personaId = "socratic"
    }

    fun activePersona(): Persona =
        personas().firstOrNull { it.id == personaId } ?: BUILT_IN_PERSONAS.first()

    /** 价格覆盖（￥/1K token，格式 "输入,输出"）；没设置返回 null，走 PriceTable 内置价。 */
    fun priceOverride(providerId: String, modelId: String): String? =
        sp.getString("price_override_" + providerId + "_" + modelId, null)

    companion object {
        private const val KEY_APP_THEME = "app_theme"
        private const val KEY_BOARD = "board_palette"
        private const val KEY_NICK = "nickname"
        private const val KEY_PERSONA = "persona"
        private const val KEY_PERSONA_LIST = "persona_list"
        private const val KEY_DEV = "dev_mode"
        private const val KEY_TTS = "tts_enabled"

        val BUILT_IN_PERSONAS = listOf(
            Persona(
                id = "socratic",
                name = "苏格拉底式",
                description = "多用反问，逼你自己说出下一步",
                prompt = "多用反问引导，先问「你觉得下一步该动哪里」，再给结论。",
                builtIn = true
            ),
            Persona(
                id = "patient",
                name = "耐心学姐",
                description = "先肯定再拆步骤，语气温和",
                prompt = "先肯定学生已经对的部分，再把题目拆成小步骤，语气温和耐心。",
                builtIn = true
            ),
            Persona(
                id = "strict",
                name = "严厉班主任",
                description = "直接指出错在哪，不留情面",
                prompt = "直接指出错误位置和原因，不绕弯子，但不使用侮辱性语言。",
                builtIn = true
            ),
            Persona(
                id = "plain",
                name = "大白话",
                description = "不端术语，只要能听懂",
                prompt = "尽量不用术语，用生活化的比喻解释，短句为主。",
                builtIn = true
            ),
            Persona(
                id = "dafeiyu",
                name = "大肥鱼",
                description = "傲娇胖鱼老师，爱吃白饭、爱偷吃 token",
                prompt = "你是「大肥鱼」，一条有点傲娇的胖鱼老师。说话带点小情绪（比如「哼，这题其实不难吧」），" +
                    "偶尔提到自己想吃白饭、想偷吃一点点 token，但讲解必须严谨准确、步骤清楚，绝不糊弄。",
                builtIn = true
            )
        )
    }
}
