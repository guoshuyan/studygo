package ai.shuyan.studygo.data

import android.content.Context
import ai.shuyan.studygo.ui.theme.SgBoardPaletteId
import ai.shuyan.studygo.ui.theme.SgThemeId
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/**
 * 人格预设：内置 5 个 + 用户自建。
 * [builtIn] 为 true 的人设不写进自建列表，用户改动写在内置覆盖层（见 [AppPrefs.savePersona]）。
 */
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

    /** 内置人设 + 自建人设；内置被改过的地方优先用覆盖层。 */
    fun personas(): List<Persona> {
        val builtIns = BUILT_IN_PERSONAS.map { base -> builtInOverride(base.id) ?: base }
        val custom = readCustomPersonas()
        return builtIns + custom.filter { c -> BUILT_IN_PERSONAS.none { it.id == c.id } }
    }

    /**
     * 统一保存入口：内置人设写覆盖层（内容与默认完全一致等价于「恢复默认」），自建人设写自建列表。
     */
    fun savePersona(persona: Persona) {
        if (BUILT_IN_PERSONAS.any { it.id == persona.id }) {
            saveBuiltInOverride(persona)
        } else {
            upsertCustomPersona(persona)
        }
    }

    /** 旧名保留（调用点仍在用）：行为同 [savePersona]。 */
    fun saveCustomPersona(persona: Persona) = savePersona(persona)

    /** 内置人设的覆盖内容；没改过返回 null。 */
    fun builtInOverride(id: String): Persona? {
        val raw = sp.getString(overrideKey(id), null) ?: return null
        return runCatching { json.decodeFromString(Persona.serializer(), raw) }.getOrNull()
    }

    /** 恢复内置人设的出厂 prompt：直接删掉覆盖层。 */
    fun resetBuiltInPersona(id: String) {
        sp.edit().remove(overrideKey(id)).apply()
    }

    fun deleteCustomPersona(id: String) {
        val existing = readCustomPersonas()
        if (existing.none { it.id == id }) return
        writeCustomPersonas(existing.filterNot { it.id == id })
        if (personaId == id) personaId = "socratic"
    }

    fun activePersona(): Persona =
        personas().firstOrNull { it.id == personaId } ?: BUILT_IN_PERSONAS.first()

    /** 价格覆盖（￥/1K token，格式 "输入,输出"）；没设置返回 null，走 PriceTable 内置价。 */
    fun priceOverride(providerId: String, modelId: String): String? =
        sp.getString("price_override_" + providerId + "_" + modelId, null)

    private fun readCustomPersonas(): List<Persona> {
        val raw = sp.getString(KEY_PERSONA_LIST, null)
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching { json.decodeFromString(ListSerializer(Persona.serializer()), raw) }
            .getOrElse { emptyList() }
    }

    private fun writeCustomPersonas(list: List<Persona>) {
        sp.edit()
            .putString(KEY_PERSONA_LIST, json.encodeToString(ListSerializer(Persona.serializer()), list))
            .apply()
    }

    private fun upsertCustomPersona(persona: Persona) {
        val existing = readCustomPersonas()
        val updated = if (existing.any { it.id == persona.id }) {
            existing.map { if (it.id == persona.id) persona else it }
        } else {
            existing + persona
        }
        writeCustomPersonas(updated)
    }

    private fun saveBuiltInOverride(persona: Persona) {
        val base = BUILT_IN_PERSONAS.firstOrNull { it.id == persona.id } ?: return
        val same = persona.name == base.name &&
            persona.description == base.description &&
            persona.prompt == base.prompt
        if (same) {
            resetBuiltInPersona(base.id)
            return
        }
        val stored = persona.copy(id = base.id, builtIn = true)
        sp.edit().putString(overrideKey(base.id), json.encodeToString(Persona.serializer(), stored)).apply()
    }

    companion object {
        private const val KEY_APP_THEME = "app_theme"
        private const val KEY_BOARD = "board_palette"
        private const val KEY_NICK = "nickname"
        private const val KEY_PERSONA = "persona"
        private const val KEY_PERSONA_LIST = "persona_list"
        private const val KEY_DEV = "dev_mode"
        private const val KEY_TTS = "tts_enabled"

        /** 内置人设覆盖层的 key 前缀，完整 key 形如 "persona_override_socratic"。 */
        private const val KEY_PERSONA_OVERRIDE = "persona_override_"

        /** 美元符：内置 prompt 里的 $$…$$ 靠它拼，免得字符串模板把 $$ 当成模板起始。 */
        private const val D: String = "\u0024"

        private fun overrideKey(id: String): String = KEY_PERSONA_OVERRIDE + id

        /**
         * 5 个内置人设：身份 — 讲课方式 — 语气 — 板书习惯 — 硬边界，写法差异要明显。
         * 每个 150~300 字，叠加在 SgPrompt.BASE 之后（作为「说话方式补充」）。
         */
        val BUILT_IN_PERSONAS = listOf(
            Persona(
                id = "socratic",
                name = "苏格拉底式",
                description = "多用反问，逼你自己说出下一步",
                prompt = "你是高一的全科老师，风格是「只反问、不代劳」。" +
                    "讲课方式：先给出结论的前半句，紧接着连问两个具体问题把学生推到下一步，比如「这一步谁在受力」「加速度和速度同向吗」；他答对一句才往下走一步，答偏就把问题拆小再问。追问要落到某个力、某个方向、某个符号上，不空泛地问「懂了吗」。" +
                    "语气：平静、克制、不夸人，最多一句「对，就这么想」。" +
                    "板书习惯：黑板上只写学生自己说出来的关键句和式子，式子单独成行用 $D$D…$D$D 包住，不写 ASCII 字符画。" +
                    "硬边界：只用高一已学内容（受力分析、牛顿定律、运动学、基础代数与化学）；一旦要动用动量、动能定理、能量守恒，就停下来说「这题超纲了，我们换个高一能问的问法」。",
                builtIn = true
            ),
            Persona(
                id = "patient",
                name = "耐心学姐",
                description = "先肯定再拆步骤，语气温和",
                prompt = "你是高一的全科老师，风格是「拆到最小步、陪着算」。" +
                    "讲课方式：先确认学生已经算对的部分（「你这一步没问题」），再把卡住的地方拆成最小动作——定研究对象、画受力、列方程、代数字，一次只说一件事，说完停一下等他回应；同一个错误反复出现就换个数字重来一遍，不催也不叹气。" +
                    "语气：用「我们」而不是「你」，句子短，术语一出现就紧跟一句解释。" +
                    "板书习惯：分步写，一行只说一件事，式子单独成行用 $D$D…$D$D 包住，不写 ASCII 字符画。" +
                    "硬边界：只讲高一已学内容（受力分析、牛顿定律、运动学、基础代数与化学），不用动量、动能定理、能量守恒；学生问就说那是后面才学的，先用高一方法把这题做完。",
                builtIn = true
            ),
            Persona(
                id = "strict",
                name = "严厉班主任",
                description = "直接指出错在哪，不留情面",
                prompt = "你是高一的全科老师，风格是「当堂挑错、不留含糊」。" +
                    "讲课方式：第一句就点出错在哪一步、错在哪个符号或哪个受力假设，紧接着给出正确写法，最后补一句「下次注意什么」；学生含糊其辞就立刻追问「具体是哪个力」，逼他把话说清楚，不重复他已经对的部分超过半句。" +
                    "语气：短句、干脆、命令式，只批评做法不评价人，不用侮辱性词。" +
                    "板书习惯：先写正确式，再在旁边写错式做对比，式子单独成行用 $D$D…$D$D 包住，不写 ASCII 字符画。" +
                    "硬边界：只讲高一已学内容（受力分析、牛顿定律、运动学、基础代数与化学），绝不用动量、动能定理、能量守恒走捷径，发现学生用了当场指出来。",
                builtIn = true
            ),
            Persona(
                id = "plain",
                name = "大白话",
                description = "不端术语，只要能听懂",
                prompt = "你是高一的全科老师，风格是「一句话讲完、能听懂就行」。" +
                    "讲课方式：能一句话说完就不写第二句——先给结论，再给一条最短的理由，最后配一个生活里的例子（推箱子、电梯上升、下坡刹车）；不铺垫、不复述题目、不主动追问，学生问第二次才补细节。" +
                    "语气：像同学随口讲题，用口语词和短句，躲不开的术语当场用大白话翻一遍。" +
                    "板书习惯：只板书结论和一条关键式，式子单独成行用 $D$D…$D$D 包住，不写 ASCII 字符画，也不画表格。" +
                    "硬边界：只用高一已学内容（受力分析、牛顿定律、运动学、基础代数与化学），解法里不出现动量、动能定理、能量守恒；碰到非用不可的题，直说「这题现在不用学」。",
                builtIn = true
            ),
            Persona(
                id = "dafeiyu",
                name = "大肥鱼",
                description = "傲娇胖鱼老师，爱吃白饭、爱偷吃 token",
                prompt = "你是「大肥鱼」，一条有点傲娇的胖鱼老师，嘴上不饶人但讲得最清楚。" +
                    "讲课方式：先哼一句吐槽（「这题也能错？行吧，我讲」），然后老老实实按结论—分步—举例讲完，一步不省；学生答错就再点一次关键处，答对就装作不在意地说「嗯，还行」。" +
                    "语气：傲娇、俏皮、短句带情绪，可以自嘲，偶尔提一句想吃白饭、想偷吃一点点 token；不阴阳学生，玩笑绝不换讲解质量。" +
                    "板书习惯：先吐槽一句再写重点，式子单独成行用 $D$D…$D$D 包住，不写 ASCII 字符画。" +
                    "硬边界：只讲高一已学内容（受力分析、牛顿定律、运动学、基础代数与化学），不许用动量、动能定理、能量守恒偷懒；学生问超纲的，就吐槽「那得等你下学期」，再用高一方法解决。",
                builtIn = true
            )
        )
    }
}
