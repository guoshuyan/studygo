package ai.shuyan.studygo.core.debug

import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * 开发者临时调试通道：内存环形日志 + logcat 双写。
 * 只用于自测，正式版用 BuildConfig.DEBUG 开关关掉。
 */
object DebugLog {

    data class Entry(val timeMillis: Long, val tag: String, val message: String) {
        fun line(): String = timeText(timeMillis) + " [" + tag + "] " + message
    }

    private const val MAX = 300

    private val _entries = MutableStateFlow<List<Entry>>(emptyList())
    val entries: StateFlow<List<Entry>> = _entries.asStateFlow()

    private val _lastTtftMs = MutableStateFlow(-1L)
    val lastTtftMs: StateFlow<Long> = _lastTtftMs.asStateFlow()

    fun log(tag: String, message: String) {
        Log.d("SgDebug", "[" + tag + "] " + message)
        _entries.update { current -> (current + Entry(System.currentTimeMillis(), tag, message)).takeLast(MAX) }
    }

    fun ttft(millis: Long) {
        _lastTtftMs.value = millis
        log("TTFT", millis.toString() + " ms")
    }

    fun clear() {
        _entries.value = emptyList()
        _lastTtftMs.value = -1
    }

    private fun timeText(millis: Long): String {
        val totalSeconds = millis / 1000
        val h = (totalSeconds / 3600 + 8) % 24
        val m = (totalSeconds / 60) % 60
        val s = totalSeconds % 60
        return pad(h) + ":" + pad(m) + ":" + pad(s)
    }

    private fun pad(value: Long): String = if (value < 10) "0" + value else value.toString()
}
