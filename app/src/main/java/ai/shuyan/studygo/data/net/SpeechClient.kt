package ai.shuyan.studygo.data.net

import ai.shuyan.studygo.core.debug.DebugLog
import ai.shuyan.studygo.data.provider.ProviderConfig
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * DeepSeek 语音接口（官方 2026-11 起开放）：
 *  - TTS: POST {base}/v1/tools/tts  body {text, voice_id: stella|tide, format: wav}
 *  - ASR: POST {base}/v1/tools/asr  multipart file（16bit PCM WAV 或 Ogg Opus）
 * 其他服务商若兼容同一路径也能直接用。
 */
class SpeechClient {

    private val http = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .build()

    private val json = Json { ignoreUnknownKeys = true }

    suspend fun synthesize(
        provider: ProviderConfig,
        voiceId: String,
        text: String
    ): Result<ByteArray> = withContext(Dispatchers.IO) {
        runCatching {
            val body = buildJsonObject {
                put("text", JsonPrimitive(text))
                put("voice_id", JsonPrimitive(voiceId.ifBlank { "stella" }))
                put("format", JsonPrimitive("wav"))
                put("filter_markdown", JsonPrimitive(true))
            }.toString()

            val request = Request.Builder()
                .url(toolsUrl(provider, "tts"))
                .header("Authorization", "Bearer " + provider.apiKey)
                .post(body.toRequestBody("application/json".toMediaType()))
                .build()

            http.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    error("TTS 失败：" + response.code + " " + (response.body?.string()?.take(120) ?: ""))
                }
                val bytes = response.body?.bytes() ?: error("TTS 没有返回音频")
                DebugLog.log("TTS", "wav bytes=" + bytes.size)
                bytes
            }
        }
    }

    suspend fun transcribe(
        provider: ProviderConfig,
        audio: ByteArray,
        fileName: String,
        mime: String = "audio/ogg"
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val part = MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("file", fileName, audio.toRequestBody(mime.toMediaType()))
                .build()

            val request = Request.Builder()
                .url(toolsUrl(provider, "asr"))
                .header("Authorization", "Bearer " + provider.apiKey)
                .post(part)
                .build()

            http.newCall(request).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (!response.isSuccessful) error("ASR 失败：" + response.code + " " + raw.take(120))
                val text = runCatching {
                    json.parseToJsonElement(raw).jsonObject["text"]?.toString()?.trim('"')
                }.getOrNull()
                DebugLog.log("ASR", "text=" + (text ?: "").take(40))
                text ?: error("ASR 返回格式无法解析")
            }
        }
    }

    private fun toolsUrl(provider: ProviderConfig, tool: String): String {
        val base = provider.baseUrl.trimEnd('/')
        return if (base.endsWith("/v1")) base + "/tools/" + tool else base + "/v1/tools/" + tool
    }
}
