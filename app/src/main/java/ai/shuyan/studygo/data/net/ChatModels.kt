package ai.shuyan.studygo.data.net

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject

@Serializable
data class ChatMessage(
    val role: String,
    val content: String,
    val images: List<String> = emptyList()
) {
    companion object {
        const val ROLE_SYSTEM = "system"
        const val ROLE_USER = "user"
        const val ROLE_ASSISTANT = "assistant"
    }
}

@Serializable
data class Usage(
    @SerialName("prompt_tokens") val promptTokens: Int = 0,
    @SerialName("completion_tokens") val completionTokens: Int = 0,
    @SerialName("total_tokens") val totalTokens: Int = 0
)

@Serializable
internal data class Delta(
    val content: String? = null,
    @SerialName("reasoning_content") val reasoningContent: String? = null
)

@Serializable
internal data class Choice(
    val delta: Delta = Delta(),
    @SerialName("finish_reason") val finishReason: String? = null
)

@Serializable
internal data class StreamChunk(
    val choices: List<Choice> = emptyList(),
    val usage: Usage? = null
)

sealed interface ChatEvent {
    data class Text(val delta: String) : ChatEvent
    data class Metered(val usage: Usage) : ChatEvent
    data object Done : ChatEvent
    data class Failed(val message: String) : ChatEvent
}

/** 组装 OpenAI 兼容的请求体；有图片时按多模态数组格式发。 */
internal fun buildChatRequestJson(model: String, messages: List<ChatMessage>): String {
    val payload = buildJsonObject {
        put("model", JsonPrimitive(model))
        put("stream", JsonPrimitive(true))
        put("temperature", JsonPrimitive(0.6))
        put(
            "stream_options",
            buildJsonObject { put("include_usage", JsonPrimitive(true)) }
        )
        put("messages", buildJsonArray {
            messages.forEach { message ->
                add(
                    buildJsonObject {
                        put("role", JsonPrimitive(message.role))
                        if (message.images.isEmpty()) {
                            put("content", JsonPrimitive(message.content))
                        } else {
                            put("content", buildJsonArray {
                                add(
                                    buildJsonObject {
                                        put("type", JsonPrimitive("text"))
                                        put("text", JsonPrimitive(message.content))
                                    }
                                )
                                message.images.forEach { dataUrl ->
                                    add(
                                        buildJsonObject {
                                            put("type", JsonPrimitive("image_url"))
                                            put(
                                                "image_url",
                                                buildJsonObject { put("url", JsonPrimitive(dataUrl)) }
                                            )
                                        }
                                    )
                                }
                            })
                        }
                    }
                )
            }
        })
    }
    return payload.toString()
}

internal fun JsonArray.unused() = Unit
