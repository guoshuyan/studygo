package ai.shuyan.studygo.ui.provider

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ai.shuyan.studygo.data.provider.ProviderConfig
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * 服务商原图标：先取站点 favicon / apple-touch-icon（与 RikkaHub 的 AutoAIIcon 思路一致），
 * 取不到就退化成品牌色 + 首字母。
 */
private val logoCache = ConcurrentHashMap<String, Bitmap>()
private val logoHttp = OkHttpClient.Builder()
    .connectTimeout(6, TimeUnit.SECONDS)
    .readTimeout(6, TimeUnit.SECONDS)
    .build()

@Composable
fun ProviderLogo(
    provider: ProviderConfig,
    size: Dp = 38.dp,
    modifier: Modifier = Modifier
) {
    val host = remember(provider.baseUrl) { hostOf(provider.baseUrl) }
    var bitmap by remember(host) { mutableStateOf(logoCache[host]) }

    LaunchedEffect(host) {
        if (bitmap == null && host.isNotEmpty()) {
            val loaded = loadLogo(host)
            if (loaded != null) {
                logoCache[host] = loaded
                bitmap = loaded
            }
        }
    }

    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(brandColor(provider.name), CircleShape),
        contentAlignment = Alignment.Center
    ) {
        val image = bitmap
        if (image != null) {
            Image(
                bitmap = image.asImageBitmap(),
                contentDescription = provider.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Text(
                text = brandLetter(provider.name),
                style = MaterialTheme.typography.titleMedium,
                color = Color.White
            )
        }
    }
}

private fun hostOf(baseUrl: String): String = runCatching {
    val trimmed = baseUrl.trim()
    val withScheme = if (trimmed.startsWith("http")) trimmed else "https://" + trimmed
    java.net.URI(withScheme).host ?: ""
}.getOrDefault("")

private suspend fun loadLogo(host: String): Bitmap? = withContext(Dispatchers.IO) {
    val candidates = listOf(
        "https://" + host + "/apple-touch-icon.png",
        "https://" + host + "/favicon.ico",
        "https://" + host + "/favicon.png"
    )
    for (url in candidates) {
        val result = runCatching {
            val request = Request.Builder().url(url).header("User-Agent", "StudyGo/0.1").build()
            logoHttp.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val bytes = response.body?.bytes() ?: return@use null
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            }
        }.getOrNull()
        if (result != null) return@withContext result
    }
    null
}

private fun brandColor(name: String): Color = when {
    name.contains("DeepSeek", true) -> Color(0xFF4D6BFE)
    name.contains("硅基", true) || name.contains("Silicon", true) -> Color(0xFF6C5CE7)
    name.contains("DashScope", true) || name.contains("百炼", true) -> Color(0xFFFF6A00)
    name.contains("OpenRouter", true) -> Color(0xFF1F2937)
    name.contains("OpenAI", true) -> Color(0xFF10A37F)
    name.contains("Claude", true) || name.contains("Anthropic", true) -> Color(0xFFD97757)
    name.contains("Gemini", true) || name.contains("Google", true) -> Color(0xFF4285F4)
    else -> Color(0xFF2F6F4E)
}

private fun brandLetter(name: String): String =
    name.trim().take(1).ifBlank { "?" }.uppercase()
