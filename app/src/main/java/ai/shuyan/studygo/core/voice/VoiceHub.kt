package ai.shuyan.studygo.core.voice

import android.content.Context
import android.speech.tts.TextToSpeech
import ai.shuyan.studygo.core.debug.DebugLog
import ai.shuyan.studygo.data.net.SpeechClient
import ai.shuyan.studygo.data.provider.ProviderStore
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 讲课语音中枢：配了 DeepSeek TTS 就用云端音色，否则退回系统 TTS。
 * 同一时刻只念一句，新的请求会打断旧的。
 */
class VoiceHub(context: Context, private val store: ProviderStore) {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val speech = SpeechClient()
    private val player = VoiceRecorder(appContext)
    private var systemTts: TextToSpeech? = null
    private var systemReady = false

    init {
        systemTts = TextToSpeech(appContext) { status ->
            systemReady = status == TextToSpeech.SUCCESS
            if (systemReady) {
                systemTts?.language = Locale.SIMPLIFIED_CHINESE
            }
        }
    }

    fun speak(text: String) {
        if (text.isBlank()) return
        val bundle = store.bundle.value
        val provider = bundle.providers.firstOrNull { it.id == bundle.ttsProviderId }
        if (provider != null && provider.hasKey) {
            scope.launch {
                speech.synthesize(provider, bundle.ttsModelId.ifBlank { "stella" }, text)
                    .onSuccess { bytes ->
                        withContext(Dispatchers.Main) { player.playWav(bytes) }
                        DebugLog.log("TTS", "cloud ok chars=" + text.length)
                    }
                    .onFailure { error ->
                        DebugLog.log("TTS", "cloud fail: " + (error.message ?: ""))
                        systemSpeak(text)
                    }
            }
        } else {
            systemSpeak(text)
        }
    }

    private fun systemSpeak(text: String) {
        if (!systemReady) return
        systemTts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "sg-board")
    }

    fun stop() {
        runCatching { systemTts?.stop() }
    }

    fun release() {
        scope.cancel()
        runCatching { systemTts?.stop() }
        runCatching { systemTts?.shutdown() }
        systemTts = null
        player.release()
    }
}
