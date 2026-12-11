package ai.shuyan.studygo.data.net

/** 单位：￥ / 1K token。 */
data class Price(val inputPerK: Double, val outputPerK: Double)

/**
 * 价格表（￥ / 1K token）：providerId + modelId → Price。
 *
 * 只收录能确认的公开价；拿不准的模型不进表，界面就不显示金额（而不是显示 ￥0）。
 * 预设里的新模型名（deepseek-flash / deepseek-v4-*）按同代同档的公开价填，
 * 价格变了或走的是自家协议价，可在 AppPrefs 写
 * price_override_<providerId>_<modelId> = "输入,输出" 覆盖。
 */
object PriceTable {

    private val BUILT_IN: Map<String, Price> = mapOf(
        // DeepSeek 官方对话档：¥2 / ¥8 每百万 tokens
        "preset-deepseek/deepseek-chat" to Price(0.002, 0.008),
        "preset-deepseek/deepseek-flash" to Price(0.002, 0.008),
        "preset-deepseek/deepseek-v4-flash" to Price(0.002, 0.008),
        // DeepSeek 推理档：¥4 / ¥16 每百万 tokens
        "preset-deepseek/deepseek-reasoner" to Price(0.004, 0.016),
        "preset-deepseek/deepseek-v4-pro" to Price(0.004, 0.016),
        // 硅基流动 DeepSeek-V3：¥1 / ¥2 每百万 tokens
        "preset-siliconflow/deepseek-ai/DeepSeek-V3" to Price(0.001, 0.002),
        // 阿里百炼（OpenAI 兼容模式与官方同价）
        "preset-dashscope/qwen-plus" to Price(0.0008, 0.002),
        "preset-dashscope/qwen-max" to Price(0.0024, 0.0096),
        // OpenRouter 以美元标价，这里按 1 USD ≈ 7.1 CNY 折算
        "preset-openrouter/deepseek/deepseek-chat" to Price(0.0019, 0.0078),
        "preset-openrouter/anthropic/claude-sonnet-4" to Price(0.0213, 0.1065)
    )

    /** 只按模型名的兜底表：用户自己新建的服务商（providerId 不是预设）也能查到价。 */
    private val BY_MODEL: Map<String, Price> = buildMap {
        BUILT_IN.forEach { (key, price) ->
            val model = key.substringAfter('/')
            // 同一个模型名在不同服务商下价格不同时，保留先出现的那条（预设优先）
            putIfAbsent(model, price)
            // 硅基流动那种带厂商前缀的 id 也登记一份短名，方便按名字匹配
            if (model.contains('/')) putIfAbsent(model.substringAfterLast('/'), price)
        }
    }

    /** 内置价：先精确匹配 provider + model，再退化到只按模型名匹配（自定义服务商走这条）。 */
    fun priceOf(providerId: String, modelId: String): Price? =
        BUILT_IN[providerId + "/" + modelId]
            ?: BY_MODEL[modelId]
            ?: BY_MODEL[modelId.substringAfterLast('/')]

    /** 先看 AppPrefs 的 override（"2.0,8.0"），再看内置表。 */
    fun priceOf(providerId: String, modelId: String, override: String?): Price? =
        parseOverride(override) ?: priceOf(providerId, modelId)

    private fun parseOverride(raw: String?): Price? {
        if (raw.isNullOrBlank()) return null
        val parts = raw.split(',')
        if (parts.size != 2) return null
        val input = parts[0].trim().toDoubleOrNull() ?: return null
        val output = parts[1].trim().toDoubleOrNull() ?: return null
        if (input < 0 || output < 0) return null
        return Price(input, output)
    }
}
