package ai.shuyan.studygo.feature.chat

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalTextToolbar
import androidx.compose.ui.platform.TextToolbar
import androidx.compose.ui.platform.TextToolbarStatus
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import ai.shuyan.studygo.core.motion.SgMotion
import ai.shuyan.studygo.ui.icon.SgGlyph
import ai.shuyan.studygo.ui.icon.SgGlyphIcon
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.net.URLEncoder

/**
 * 可选中富文本：长按选中后不弹系统菜单，而是自己那条「追问 / 复制 / 搜索」浮条（⑦-ix）。
 *
 * 做法：给 SelectionContainer 换一版 LocalTextToolbar，showMenu 的回调驱动浮条开关；
 * 浮条直接排在气泡内（不另开窗口），所以不会打断流式、也不会抢列表滚动。
 */
@Composable
fun SgSelectableText(
    text: AnnotatedString,
    style: TextStyle,
    onQuote: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var visible by remember { mutableStateOf(false) }
    var copyAction by remember { mutableStateOf<(() -> Unit)?>(null) }

    val toolbar = remember {
        SgTextToolbar(
            onShow = { copy ->
                copyAction = copy
                visible = true
            },
            onHide = { visible = false }
        )
    }

    // 选中文本只有 copy 回调能拿到：先记下旧剪贴板内容，复制后等它变，再读回来
    fun copySelection(action: (String) -> Unit) {
        val copy = copyAction ?: return
        val previous = clipboardText(context)
        copy()
        visible = false
        scope.launch {
            val picked = awaitClipboard(context, previous)
            if (picked.isNotBlank()) action(picked)
        }
    }

    Column {
        CompositionLocalProvider(LocalTextToolbar provides toolbar) {
            SelectionContainer {
                Text(text = text, style = style, modifier = modifier)
            }
        }
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(tween(SgMotion.FAST)),
            exit = fadeOut(tween(SgMotion.FAST))
        ) {
            Row(
                modifier = Modifier.padding(top = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "已选中",
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant
                )
                SgSelectChip(glyph = SgGlyph.Quote, label = "追问") {
                    copySelection { picked -> onQuote(picked) }
                }
                SgSelectChip(glyph = SgGlyph.Copy, label = "复制") {
                    copyAction?.invoke()
                    visible = false
                }
                SgSelectChip(glyph = SgGlyph.Search, label = "搜索") {
                    copySelection { picked -> searchInBrowser(context, picked) }
                }
            }
        }
    }
}

@Composable
private fun SgSelectChip(glyph: SgGlyph, label: String, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = scheme.surfaceContainerHigh,
        contentColor = scheme.onSurface
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SgGlyphIcon(glyph = glyph, size = 13.dp, tint = scheme.onSurfaceVariant)
            Spacer(Modifier.width(4.dp))
            Text(text = label, style = MaterialTheme.typography.labelSmall)
        }
    }
}

/**
 * 只保留「有选中文字时才出现」这一件事：其余回调（粘贴/剪切/全选）都不暴露，
 * 浮条里只放我们自己那三个带图标的动作。
 */
private class SgTextToolbar(
    private val onShow: ((() -> Unit)?) -> Unit,
    private val onHide: () -> Unit
) : TextToolbar {

    private var shown = false

    override val status: TextToolbarStatus
        get() = if (shown) TextToolbarStatus.Shown else TextToolbarStatus.Hidden

    override fun hide() {
        shown = false
        onHide()
    }

    override fun showMenu(
        rect: Rect,
        onCopyRequested: (() -> Unit)?,
        onPasteRequested: (() -> Unit)?,
        onCutRequested: (() -> Unit)?,
        onSelectAllRequested: (() -> Unit)?
    ) {
        shown = true
        onShow(onCopyRequested)
    }
}

private fun clipboardText(context: Context): String {
    val manager = context.getSystemService(ClipboardManager::class.java) ?: return ""
    val clip = runCatching { manager.primaryClip }.getOrNull() ?: return ""
    if (clip.itemCount == 0) return ""
    return runCatching { clip.getItemAt(0)?.coerceToText(context)?.toString() }.getOrNull().orEmpty()
}

/**
 * SelectionContainer 的复制可能走协程，写剪贴板不是同步的；
 * 这里轮询到「内容变了且非空」为止，避免把上一次剪贴板的旧内容当成选中文字。
 */
private suspend fun awaitClipboard(context: Context, previous: String): String {
    repeat(6) { attempt ->
        val text = clipboardText(context)
        if (text.isNotBlank() && text != previous) return text
        delay(20L * (attempt + 1))
    }
    return clipboardText(context)
}

private fun searchInBrowser(context: Context, query: String) {
    runCatching {
        val url = "https://www.bing.com/search?q=" + URLEncoder.encode(query, "UTF-8")
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}
