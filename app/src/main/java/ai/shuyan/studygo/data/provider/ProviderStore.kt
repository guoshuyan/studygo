package ai.shuyan.studygo.data.provider

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json

/**
 * 服务商配置存储。先用 SharedPreferences 落 JSON，0.2 迁 Room。
 * 公开项目里不含任何内置密钥，全部由用户在设置里填。
 */
class ProviderStore(context: Context) {

    private val sp = context.getSharedPreferences("studygo_providers", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private val _bundle = MutableStateFlow(load())
    val bundle: StateFlow<ProviderBundle> = _bundle.asStateFlow()

    private fun load(): ProviderBundle {
        val raw = sp.getString(KEY_BUNDLE, null)
        if (raw.isNullOrBlank()) {
            val seed = ProviderBundle()
                .upsert(ProviderBundle.PRESETS.first())
            return seed
        }
        return runCatching { json.decodeFromString(ProviderBundle.serializer(), raw) }
            .getOrElse { ProviderBundle().upsert(ProviderBundle.PRESETS.first()) }
    }

    private fun persist(bundle: ProviderBundle) {
        _bundle.value = bundle
        sp.edit().putString(KEY_BUNDLE, json.encodeToString(ProviderBundle.serializer(), bundle)).apply()
    }

    fun upsert(provider: ProviderConfig) = persist(_bundle.value.upsert(provider))

    fun remove(providerId: String) = persist(_bundle.value.remove(providerId))

    fun selectChat(providerId: String, modelId: String) =
        persist(_bundle.value.copy(activeProviderId = providerId, activeModelId = modelId))

    fun selectTts(providerId: String, modelId: String) =
        persist(_bundle.value.copy(ttsProviderId = providerId, ttsModelId = modelId))

    fun selectAsr(providerId: String, modelId: String) =
        persist(_bundle.value.copy(asrProviderId = providerId, asrModelId = modelId))

    fun addPreset(presetId: String): ProviderConfig? {
        val preset = ProviderBundle.PRESETS.firstOrNull { it.id == presetId } ?: return null
        val unique = preset.copy(id = preset.id + "-" + System.currentTimeMillis().toString().takeLast(5))
        upsert(unique)
        return unique
    }

    companion object {
        private const val KEY_BUNDLE = "provider_bundle"
    }
}
