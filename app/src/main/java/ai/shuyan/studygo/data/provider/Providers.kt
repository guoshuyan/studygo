package ai.shuyan.studygo.data.provider

import kotlinx.serialization.Serializable

/** 一个可对话的模型条目。kind: chat / vision / tts / asr。 */
@Serializable
data class ModelSpec(
    val id: String,
    val displayName: String = "",
    val kind: String = KIND_CHAT
) {
    val label: String get() = displayName.ifBlank { id }

    companion object {
        const val KIND_CHAT = "chat"
        const val KIND_VISION = "vision"
        const val KIND_TTS = "tts"
        const val KIND_ASR = "asr"
    }
}

/**
 * 服务商配置。0.1 只实现 OpenAI 兼容协议（聚合站 99% 都兼容），
 * 结构与 RikkaHub 的 ProviderSetting.OpenAI 对齐：name / baseUrl / apiKey / models / path。
 */
@Serializable
data class ProviderConfig(
    val id: String,
    val name: String,
    val baseUrl: String,
    val apiKey: String = "",
    val chatPath: String = "/chat/completions",
    val protocol: String = PROTOCOL_OPENAI,
    val models: List<ModelSpec> = emptyList(),
    val enabled: Boolean = true
) {
    val hasKey: Boolean get() = apiKey.isNotBlank()

    fun chatModels(): List<ModelSpec> = models.filter { it.kind == ModelSpec.KIND_CHAT || it.kind == ModelSpec.KIND_VISION }
    fun ttsModels(): List<ModelSpec> = models.filter { it.kind == ModelSpec.KIND_TTS }
    fun asrModels(): List<ModelSpec> = models.filter { it.kind == ModelSpec.KIND_ASR }

    companion object {
        const val PROTOCOL_OPENAI = "openai"
    }
}

/** 全套服务商状态：聊天/TTS/ASR 各自选中哪个。 */
@Serializable
data class ProviderBundle(
    val providers: List<ProviderConfig> = emptyList(),
    val activeProviderId: String = "",
    val activeModelId: String = "",
    val ttsProviderId: String = "",
    val ttsModelId: String = "",
    val asrProviderId: String = "",
    val asrModelId: String = ""
) {
    fun activeProvider(): ProviderConfig? = providers.firstOrNull { it.id == activeProviderId }

    fun activeModel(): ModelSpec? = activeProvider()?.let { provider ->
        provider.chatModels().firstOrNull { it.id == activeModelId } ?: provider.chatModels().firstOrNull()
    }

    fun upsert(provider: ProviderConfig): ProviderBundle {
        val exists = providers.any { it.id == provider.id }
        val list = if (exists) providers.map { if (it.id == provider.id) provider else it } else providers + provider
        val nextActive = if (activeProviderId.isBlank()) provider.id else activeProviderId
        // 只在当前模型不属于这个服务商时才回退到第一个，避免"切开关把模型重置了"
        val stillValid = provider.chatModels().any { it.id == activeModelId }
        val nextModel = when {
            activeModelId.isBlank() -> provider.chatModels().firstOrNull()?.id ?: ""
            activeProviderId == provider.id && !stillValid ->
                provider.chatModels().firstOrNull()?.id ?: activeModelId
            else -> activeModelId
        }
        return copy(providers = list, activeProviderId = nextActive, activeModelId = nextModel)
    }

    fun remove(providerId: String): ProviderBundle {
        val list = providers.filterNot { it.id == providerId }
        val nextActive = if (activeProviderId == providerId) (list.firstOrNull { it.enabled }?.id ?: "") else activeProviderId
        val nextModel = if (activeProviderId == providerId) {
            list.firstOrNull { it.id == nextActive }?.chatModels()?.firstOrNull()?.id ?: ""
        } else {
            activeModelId
        }
        return copy(providers = list, activeProviderId = nextActive, activeModelId = nextModel)
    }

    companion object {
        /** 预设：一键添加聚合站/官方站。用户可自行再加任何 OpenAI 兼容端点。 */
        val PRESETS: List<ProviderConfig> = listOf(
            ProviderConfig(
                id = "preset-deepseek",
                name = "DeepSeek 官方",
                baseUrl = "https://api.deepseek.com",
                models = listOf(
                    ModelSpec("deepseek-flash", "DeepSeek Flash"),
                    ModelSpec("deepseek-v4-flash", "DeepSeek V4 Flash"),
                    ModelSpec("deepseek-v4-pro", "DeepSeek V4 Pro")
                )
            ),
            ProviderConfig(
                id = "preset-siliconflow",
                name = "硅基流动 SiliconFlow",
                baseUrl = "https://api.siliconflow.cn/v1",
                models = listOf(
                    ModelSpec("deepseek-ai/DeepSeek-V3", "DeepSeek V3"),
                    ModelSpec("Qwen/Qwen2.5-72B-Instruct", "Qwen2.5 72B")
                )
            ),
            ProviderConfig(
                id = "preset-dashscope",
                name = "阿里百炼 DashScope",
                baseUrl = "https://dashscope.aliyuncs.com/compatible-mode/v1",
                models = listOf(
                    ModelSpec("qwen-plus", "Qwen Plus"),
                    ModelSpec("qwen-max", "Qwen Max")
                )
            ),
            ProviderConfig(
                id = "preset-openrouter",
                name = "OpenRouter",
                baseUrl = "https://openrouter.ai/api/v1",
                models = listOf(
                    ModelSpec("deepseek/deepseek-chat", "DeepSeek Chat"),
                    ModelSpec("anthropic/claude-sonnet-4", "Claude Sonnet 4")
                )
            ),
            ProviderConfig(
                id = "preset-custom",
                name = "自建 / 其他兼容站",
                baseUrl = "https://example.com/v1",
                models = listOf(ModelSpec("model-id", "自定义模型"))
            )
        )
    }
}
