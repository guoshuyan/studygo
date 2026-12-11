package ai.shuyan.studygo.data.net

import ai.shuyan.studygo.core.debug.DebugLog
import ai.shuyan.studygo.data.provider.ProviderStore
import android.os.SystemClock
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.sse.EventSource
import okhttp3.sse.EventSourceListener
import okhttp3.sse.EventSources

/**
 * OpenAI 兼容协议的流式聊天客户端。服务商/模型都从 ProviderStore 取，
 * 所以 DeepSeek、硅基流动、OpenRouter、自建站走同一套代码。
 */
class ChatClient(private val store: ProviderStore) {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }

    private val http = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    fun stream(messages: List<ChatMessage>): Flow<ChatEvent> = callbackFlow {
        val bundle = store.bundle.value
        val provider = bundle.activeProvider()
        val model = bundle.activeModel()

        if (provider == null) {
            trySend(ChatEvent.Failed("还没有服务商，去「我的 → 服务商」加一个"))
            close()
            return@callbackFlow
        }
        if (!provider.hasKey) {
            trySend(ChatEvent.Failed("「" + provider.name + "」还没填 API Key"))
            close()
            return@callbackFlow
        }
        if (model == null) {
            trySend(ChatEvent.Failed("「" + provider.name + "」下还没有可用模型"))
            close()
            return@callbackFlow
        }

        val url = provider.baseUrl.trimEnd('/') + provider.chatPath
        val payload = buildChatRequestJson(model = model.id, messages = messages)
        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer " + provider.apiKey)
            .header("Accept", "text/event-stream")
            .post(payload.toRequestBody("application/json".toMediaType()))
            .build()

        val startedAt = SystemClock.elapsedRealtime()
        var firstDelta = true
        var chunkCount = 0
        DebugLog.log("SSE", "open " + provider.name + " / " + model.id)

        val listener = object : EventSourceListener() {
            override fun onEvent(eventSource: EventSource, id: String?, type: String?, data: String) {
                if (data == "[DONE]") {
                    DebugLog.log("SSE", "done chunks=" + chunkCount)
                    trySend(ChatEvent.Done)
                    close()
                    return
                }
                chunkCount++
                val chunk = runCatching { json.decodeFromString(StreamChunk.serializer(), data) }.getOrNull() ?: return
                chunk.choices.firstOrNull()?.delta?.content?.takeIf { it.isNotEmpty() }?.let {
                    if (firstDelta) {
                        firstDelta = false
                        DebugLog.ttft(SystemClock.elapsedRealtime() - startedAt)
                    }
                    trySend(ChatEvent.Text(it))
                }
                chunk.usage?.let { trySend(ChatEvent.Metered(it)) }
            }

            override fun onFailure(eventSource: EventSource, t: Throwable?, response: Response?) {
                val detail = when {
                    response?.code == 401 -> "API Key 不对（401）"
                    response?.code == 402 -> "余额不足（402）"
                    response?.code == 403 -> "没有权限（403）"
                    response?.code == 404 -> "端点不对（404），检查 Base URL"
                    response?.code == 429 -> "请求太频繁（429）"
                    response != null -> "服务返回 " + response.code
                    else -> t?.message ?: "网络异常"
                }
                DebugLog.log("SSE", "fail " + detail)
                trySend(ChatEvent.Failed(detail))
                close()
            }

            override fun onClosed(eventSource: EventSource) {
                close()
            }
        }

        val source = EventSources.createFactory(http).newEventSource(request, listener)
        awaitClose { source.cancel() }
    }
}
