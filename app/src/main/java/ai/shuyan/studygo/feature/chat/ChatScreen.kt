package ai.shuyan.studygo.feature.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.text.format.DateUtils
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.sp
import ai.shuyan.studygo.core.debug.DebugLog
import ai.shuyan.studygo.core.render.SgBlockParser
import ai.shuyan.studygo.core.render.SgSegment
import ai.shuyan.studygo.ui.render.SgBlockView
import ai.shuyan.studygo.ui.render.SgInteractiveBlock
import ai.shuyan.studygo.data.chat.ChatSession
import ai.shuyan.studygo.data.net.ChatMessage
import ai.shuyan.studygo.data.net.Price
import ai.shuyan.studygo.data.net.Usage
import ai.shuyan.studygo.ui.design.SgEnter
import ai.shuyan.studygo.ui.design.SgSpace
import ai.shuyan.studygo.ui.icon.SgGlyph
import ai.shuyan.studygo.ui.icon.SgGlyphIcon
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChatScreen(
    state: ChatUiState,
    onSend: (String, List<String>) -> Unit,
    onStop: () -> Unit,
    onDismissError: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenProviders: () -> Unit,
    onNewSession: () -> Unit,
    onSwitchSession: (String) -> Unit,
    onDeleteSession: (String) -> Unit,
    onNotify: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val darkTheme = androidx.compose.foundation.isSystemInDarkTheme()
    var draft by rememberSaveable { mutableStateOf("") }
    var expanded by remember { mutableStateOf<Pair<String, String>?>(null) }
    var pendingImages by remember { mutableStateOf<List<String>>(emptyList()) }
    var showHistory by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<Pair<String, String>?>(null) }
    val inputFocus = remember { FocusRequester() }
    val listState = rememberLazyListState()
    val imagePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            val dataUrl = readImageAsDataUrl(context, uri)
            val bytes = dataUrl?.let { ChatViewModel.imageBytes(it) } ?: 0
            when {
                dataUrl == null -> onNotify("这张图读不出来，换一张试试")
                pendingImages.size >= ChatViewModel.MAX_IMAGES ->
                    onNotify("一次最多发 " + ChatViewModel.MAX_IMAGES + " 张图片")
                bytes > ChatViewModel.MAX_IMAGE_BYTES -> onNotify("单张图片不能超过 8MB")
                else -> {
                    pendingImages = pendingImages + dataUrl
                    DebugLog.log("IMAGE", "picked bytes=" + bytes)
                }
            }
        }
    }

    val lastLength = state.messages.lastOrNull()?.content?.length ?: 0
    // 新消息进来才滚；流式吐字时只在用户本来就贴着底部时才跟，避免抢滚动
    LaunchedEffect(state.messages.size) {
        if (state.messages.isNotEmpty()) {
            listState.animateScrollToItem(state.messages.lastIndex)
        }
    }
    LaunchedEffect(lastLength) {
        if (state.messages.isNotEmpty() && !listState.canScrollForward) {
            listState.scrollToItem(state.messages.lastIndex)
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = SgSpace.page)
                .padding(top = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = "即时问答",
                    style = MaterialTheme.typography.titleLarge,
                    color = scheme.onSurface
                )
                Text(
                    text = if (state.providerName.isBlank()) "未配置服务商" else state.providerName + " · " + state.modelName,
                    style = MaterialTheme.typography.labelMedium,
                    color = scheme.onSurfaceVariant
                )
            }
            if (state.usage.totalTokens > 0) {
                UsagePill(state.usage, state.price)
                Spacer(Modifier.width(8.dp))
            }
            Surface(
                onClick = onOpenProviders,
                shape = CircleShape,
                color = scheme.surfaceContainerHigh,
                contentColor = scheme.onSurfaceVariant
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SgGlyphIcon(glyph = SgGlyph.Sliders, size = 14.dp, tint = scheme.onSurfaceVariant)
                    Spacer(Modifier.width(6.dp))
                    Text(text = "模型", style = MaterialTheme.typography.labelMedium)
                }
            }
            Spacer(Modifier.width(6.dp))
        }

        SgEnter(0) {
            SessionBar(
                title = state.sessionTitle.ifBlank { "新对话" },
                messageCount = state.messages.size,
                onNew = onNewSession,
                onHistory = { showHistory = true },
                onDelete = {
                    if (state.sessionId.isNotBlank()) {
                        pendingDelete = state.sessionId to state.sessionTitle
                    }
                }
            )
        }

        if (state.messages.isEmpty()) {
            EmptyChat(
                modifier = Modifier.weight(1f),
                onPick = { text -> onSend(text, emptyList()) },
                hasKey = state.ready,
                onOpenSettings = onOpenSettings
            )
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    horizontal = SgSpace.page,
                    vertical = 16.dp
                ),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                itemsIndexed(state.messages) { index, message ->
                    val isLast = index == state.messages.lastIndex
                    MessageBubble(
                        message = message,
                        streaming = state.streaming,
                        allowRender = index >= state.messages.lastIndex - 2,
                        darkTheme = darkTheme,
                        footer = when {
                            !isLast || state.streaming || message.role == ChatMessage.ROLE_USER -> null
                            state.stopped -> "已停止生成"
                            state.finished -> "生成完成"
                            else -> null
                        },
                        onQuote = { selected ->
                            draft = "> " + selected.trim() + "\n\n" + draft
                            runCatching { inputFocus.requestFocus() }
                        },
                        onExpandBlock = { kind, payload -> expanded = kind to payload },
                        onNotify = onNotify
                    )
                }
            }
        }

        AnimatedVisibility(visible = state.error != null) {
            ErrorBanner(text = state.error.orEmpty(), onDismiss = onDismissError)
        }

        expanded?.let { pair ->
            androidx.compose.ui.window.Dialog(onDismissRequest = { expanded = null }) {
                Surface(
                    shape = MaterialTheme.shapes.extraLarge,
                    color = scheme.surfaceContainerLowest,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = when (pair.first) {
                                    "plot" -> "函数图像 · 可拖动缩放"
                                    "mol" -> "分子结构"
                                    "formula" -> "公式"
                                    "fbd" -> "受力示意图"
                                    else -> "可视化"
                                },
                                style = MaterialTheme.typography.titleMedium,
                                color = scheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                            androidx.compose.material3.TextButton(onClick = { expanded = null }) {
                                Text("关闭")
                            }
                        }
                        SgInteractiveBlock(
                            kind = pair.first,
                            payload = pair.second,
                            darkTheme = darkTheme,
                            textColor = scheme.onSurface,
                            backgroundColor = scheme.surfaceContainerLowest,
                            modifier = Modifier.height(420.dp)
                        )
                    }
                }
            }
        }

        if (showHistory) {
            SessionHistoryDialog(
                sessions = state.sessions,
                currentId = state.sessionId,
                onPick = { id ->
                    onSwitchSession(id)
                    showHistory = false
                },
                onRequestDelete = { session -> pendingDelete = session.id to session.title },
                onDismiss = { showHistory = false }
            )
        }

        pendingDelete?.let { target ->
            AlertDialog(
                onDismissRequest = { pendingDelete = null },
                title = { Text("删除这个会话？") },
                text = {
                    val name = target.second.ifBlank { "新对话" }
                    Text(
                        text = "「" + name + "」的消息会一起删掉，无法恢复。",
                        style = MaterialTheme.typography.bodyMedium
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            onDeleteSession(target.first)
                            pendingDelete = null
                        }
                    ) {
                        SgGlyphIcon(glyph = SgGlyph.Trash, size = 16.dp, tint = scheme.onError)
                        Spacer(Modifier.width(6.dp))
                        Text(text = "删除", color = scheme.error)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { pendingDelete = null }) {
                        SgGlyphIcon(glyph = SgGlyph.Close, size = 16.dp, tint = scheme.onSurfaceVariant)
                        Spacer(Modifier.width(6.dp))
                        Text("取消")
                    }
                }
            )
        }

        InputDock(
            draft = draft,
            onDraftChange = { draft = it },
            streaming = state.streaming,
            attachmentCount = pendingImages.size,
            onPickImage = {
                imagePicker.launch(
                    androidx.activity.result.PickVisualMediaRequest(
                        ActivityResultContracts.PickVisualMedia.ImageOnly
                    )
                )
            },
            focusRequester = inputFocus,
            onClearAttachments = { pendingImages = emptyList() },
            onSend = {
                onSend(draft, pendingImages)
                draft = ""
                pendingImages = emptyList()
            },
            onStop = onStop
        )
    }
}

/** 相册图先按最长边 1280 降采样再转 JPEG，避免 base64 撑爆请求与内存。 */
private fun readImageAsDataUrl(context: Context, uri: Uri): String? = runCatching {
    val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use { stream ->
        android.graphics.BitmapFactory.decodeStream(stream, null, bounds)
    }
    val longest = maxOf(bounds.outWidth, bounds.outHeight).coerceAtLeast(1)
    var sample = 1
    while (longest / sample > 1280) sample *= 2

    val options = android.graphics.BitmapFactory.Options().apply { inSampleSize = sample }
    val bitmap = context.contentResolver.openInputStream(uri)?.use { stream ->
        android.graphics.BitmapFactory.decodeStream(stream, null, options)
    } ?: return null

    val out = java.io.ByteArrayOutputStream()
    bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 85, out)
    bitmap.recycle()
    val bytes = out.toByteArray()
    DebugLog.log("IMAGE", "encoded " + bytes.size + " bytes, sample=" + sample)
    "data:image/jpeg;base64," + Base64.encodeToString(bytes, Base64.NO_WRAP)
}.getOrNull()

private fun decodeDataUrl(dataUrl: String): android.graphics.Bitmap? = runCatching {
    val base64 = dataUrl.substringAfter("base64,", "")
    if (base64.isBlank()) return null
    val bytes = Base64.decode(base64, Base64.DEFAULT)
    android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
}.getOrNull()

private const val NO_BROWSER_HINT = "没有可用的浏览器打开这个链接"

/** 链接点击的统一出口：气泡里的 http(s) 链接全走这里。 */
private fun linkOpener(context: Context, onNotify: (String) -> Unit): (String) -> Unit = { url ->
    if (!openExternalLink(context, url)) onNotify(NO_BROWSER_HINT)
}

/** 用系统浏览器打开 http(s) 链接；没有任何应用能处理 ACTION_VIEW 时返回 false。 */
private fun openExternalLink(context: Context, url: String): Boolean {
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    return runCatching { context.startActivity(intent) }.isSuccess
}

@Composable
private fun UsagePill(usage: Usage, price: Price?) {
    val scheme = MaterialTheme.colorScheme
    Surface(shape = CircleShape, color = scheme.surfaceContainerHigh, contentColor = scheme.onSurfaceVariant) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(6.dp).background(scheme.primary, CircleShape))
            Spacer(Modifier.width(7.dp))
            Text(
                text = usageLabel(usage, price),
                style = MaterialTheme.typography.labelMedium
            )
        }
    }
}

/** 本次 1,234 tokens ≈ ￥0.0123；没有价格表时只显示条数，不显示 0。 */
private fun usageLabel(usage: Usage, price: Price?): String {
    val tokens = String.format(Locale.US, "%,d", usage.totalTokens)
    val cost = if (price == null) {
        0.0
    } else {
        usage.promptTokens / 1000.0 * price.inputPerK + usage.completionTokens / 1000.0 * price.outputPerK
    }
    // 没有价格、或服务商没给输入/输出拆分时只显示条数，不显示 ￥0
    if (cost <= 0.0) return "本次 " + tokens + " tokens"
    val amount = if (cost < 0.0001) "<0.0001" else String.format(Locale.US, "%.4f", cost)
    return "本次 " + tokens + " tokens ≈ ￥" + amount
}

@Composable
private fun MessageBubble(
    message: ChatMessage,
    streaming: Boolean,
    allowRender: Boolean,
    darkTheme: Boolean,
    footer: String?,
    onQuote: (String) -> Unit,
    onExpandBlock: (String, String) -> Unit,
    onNotify: (String) -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    // 气泡里的 http(s) 链接：一律走系统浏览器；没有应用能处理时给个提示，不静默失败
    val onOpenLink = remember(context, onNotify) { linkOpener(context, onNotify) }
    val isUser = message.role == ChatMessage.ROLE_USER
    val bodyStyle = MaterialTheme.typography.bodyLarge
    val shape = if (isUser) {
        RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp, bottomStart = 22.dp, bottomEnd = 8.dp)
    } else {
        RoundedCornerShape(topStart = 8.dp, topEnd = 22.dp, bottomStart = 22.dp, bottomEnd = 22.dp)
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
    ) {
        Surface(
            shape = shape,
            color = if (isUser) scheme.primaryContainer else scheme.surfaceContainerLow,
            contentColor = if (isUser) scheme.onPrimaryContainer else scheme.onSurface,
            modifier = Modifier
                .fillMaxWidth(if (isUser) 0.86f else 1f)
                .animateContentSize(animationSpec = ai.shuyan.studygo.core.motion.SgMotion.settleSnappy())
        ) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 13.dp)) {
                if (message.images.isNotEmpty()) {
                    message.images.forEach { dataUrl ->
                        val bitmap = remember(dataUrl) { decodeDataUrl(dataUrl) }
                        if (bitmap != null) {
                            Image(
                                bitmap = bitmap.asImageBitmap(),
                                contentDescription = null,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 220.dp)
                                    .padding(bottom = 8.dp)
                            )
                        }
                    }
                }
                val segments = remember(message.content, streaming) {
                    if (streaming && message.role != ChatMessage.ROLE_USER) {
                        emptyList()
                    } else {
                        SgBlockParser.parse(message.content)
                    }
                }
                val hasBlocks = segments.any { it is SgSegment.Block }

                if (!hasBlocks) {
                    // 流式期间保持原样（不解析），结束再做 Markdown / 样式标签
                    val plain = remember(message.content, streaming, isUser, scheme, onOpenLink) {
                        if (streaming && !isUser) {
                            AnnotatedString(message.content.ifEmpty { " " } + " ▍")
                        } else {
                            markdownAnnotated(
                                message.content.ifEmpty { " " },
                                bodyStyle,
                                scheme,
                                onOpenUrl = onOpenLink
                            )
                        }
                    }
                    SgSelectableText(text = plain, style = bodyStyle, onQuote = onQuote)
                } else {
                    // 样式标签常被切到文本段末尾（{c=#hex} 在前一段、{/} 在后一段），
                    // 颜色状态必须跨段传递：记住段尾还没闭合的颜色，其后的块就用它渲染，遇到 {/} 清掉。
                    val blockColors = remember(segments) {
                        var current: Color? = null
                        segments.map { segment ->
                            if (segment is SgSegment.Text) {
                                current = pendingColorAtEnd(segment.text, current)
                                null
                            } else {
                                current
                            }
                        }
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        segments.forEachIndexed { index, segment ->
                            when (segment) {
                                is SgSegment.Text -> {
                                    val inline = remember(segment.text, scheme, onOpenLink) {
                                        markdownAnnotated(
                                            segment.text,
                                            bodyStyle,
                                            scheme,
                                            onOpenUrl = onOpenLink
                                        )
                                    }
                                    // 整段只剩孤儿的 {/} 时会被丢掉，别给它留一个空行高度
                                    if (inline.isNotEmpty()) {
                                        SgSelectableText(
                                            text = inline,
                                            style = bodyStyle,
                                            onQuote = onQuote
                                        )
                                    }
                                }

                                is SgSegment.Block -> {
                                    if (!streaming) {
                                        SgBlockView(
                                            kind = segment.kind,
                                            payload = segment.payload,
                                            darkTheme = darkTheme,
                                            allowLive = allowRender,
                                            backgroundColor = scheme.surfaceContainerLow,
                                            textColor = blockColors[index] ?: scheme.onSurface,
                                            onExpand = { onExpandBlock(segment.kind, segment.payload) }
                                        )
                                    } else {
                                        Surface(
                                            shape = MaterialTheme.shapes.medium,
                                            color = scheme.surfaceContainerHigh,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                SgGlyphIcon(
                                                    glyph = SgGlyph.Sparkle,
                                                    size = 14.dp,
                                                    tint = scheme.onSurfaceVariant
                                                )
                                                Spacer(Modifier.width(8.dp))
                                                Text(
                                                    text = if (streaming) "正在生成可视化内容…" else "含可视化块：" + segment.kind + "（上滑回来后渲染）",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = scheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        if (streaming && !isUser) {
                            Text(text = "▍", style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
                if (footer != null) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = footer,
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant.copy(alpha = 0.8f)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EmptyChat(
    modifier: Modifier = Modifier,
    onPick: (String) -> Unit,
    hasKey: Boolean,
    onOpenSettings: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val breath = rememberInfiniteTransition(label = "breath")
    val pulse by breath.animateFloat(
        initialValue = 0.4f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = ai.shuyan.studygo.core.motion.SgMotion.BREATH,
                easing = ai.shuyan.studygo.core.motion.SgMotion.Enter
            ),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = SgSpace.page),
        verticalArrangement = Arrangement.Center
    ) {
        SgEnter(0) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(34.dp)
                        .background(scheme.primaryContainer, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    SgGlyphIcon(glyph = SgGlyph.Sparkle, size = 17.dp, tint = scheme.onPrimaryContainer)
                }
                Spacer(Modifier.width(10.dp))
                Box(
                    Modifier
                        .size(8.dp)
                        .graphicsLayer { alpha = pulse }
                        .background(scheme.primary, CircleShape)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (hasKey) "老师在线，随便问" else "先配一下 API Key",
                    style = MaterialTheme.typography.labelMedium,
                    color = scheme.onSurfaceVariant
                )
            }
        }
        Spacer(Modifier.height(18.dp))
        SgEnter(1) {
            Text(
                text = "问吧，我在。",
                style = MaterialTheme.typography.headlineMedium,
                color = scheme.onSurface
            )
        }
        Spacer(Modifier.height(8.dp))
        SgEnter(2) {
            Text(
                text = "一句一句问清一个点，答完可以接着追问。",
                style = MaterialTheme.typography.bodyLarge,
                color = scheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.height(20.dp))
        SgEnter(3) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(
                    "这道题为什么这样变形",
                    "用高一学过的方法解释",
                    "换个更直白的说法"
                ).forEach { hint ->
                    Surface(
                        onClick = {
                            if (hasKey) onPick(hint) else onOpenSettings()
                        },
                        shape = CircleShape,
                        color = scheme.surfaceContainerLow,
                        contentColor = scheme.onSurface
                    ) {
                        Text(
                            text = hint,
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ErrorBanner(text: String, onDismiss: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        onClick = onDismiss,
        shape = MaterialTheme.shapes.large,
        color = scheme.errorContainer,
        contentColor = scheme.onErrorContainer,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
        )
    }
}

@Composable
private fun InputDock(
    draft: String,
    onDraftChange: (String) -> Unit,
    streaming: Boolean,
    attachmentCount: Int,
    focusRequester: FocusRequester,
    onPickImage: () -> Unit,
    onClearAttachments: () -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .imePadding()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp)
            .padding(top = 8.dp, bottom = 6.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        Surface(
            shape = MaterialTheme.shapes.extraLarge,
            color = scheme.surfaceContainerHigh,
            modifier = Modifier.weight(1f)
        ) {
            Box(Modifier.padding(horizontal = 18.dp, vertical = 14.dp)) {
                if (draft.isEmpty()) {
                    Text(
                        text = "问点什么…",
                        style = MaterialTheme.typography.bodyLarge,
                        color = scheme.onSurfaceVariant.copy(alpha = 0.7f)
                    )
                }
                BasicTextField(
                    value = draft,
                    onValueChange = onDraftChange,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(
                        color = scheme.onSurface,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Normal
                    ),
                    cursorBrush = SolidColor(scheme.primary),
                    maxLines = 5,
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester)
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Surface(
            onClick = onPickImage,
            shape = CircleShape,
            color = scheme.surfaceContainerHigh,
            contentColor = scheme.onSurfaceVariant,
            modifier = Modifier.size(44.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                SgGlyphIcon(glyph = SgGlyph.Image, size = 19.dp, tint = scheme.onSurfaceVariant)
            }
        }
        if (attachmentCount > 0) {
            Spacer(Modifier.width(6.dp))
            Surface(
                onClick = onClearAttachments,
                shape = CircleShape,
                color = scheme.secondaryContainer,
                contentColor = scheme.onSecondaryContainer,
                modifier = Modifier.size(44.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(text = attachmentCount.toString(), style = MaterialTheme.typography.labelLarge)
                }
            }
        }
        Spacer(Modifier.width(8.dp))
        Surface(
            onClick = { if (streaming) onStop() else onSend() },
            shape = CircleShape,
            color = if (streaming) scheme.errorContainer else scheme.primary,
            contentColor = if (streaming) scheme.onErrorContainer else scheme.onPrimary,
            modifier = Modifier.size(48.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                if (streaming) {
                    Box(
                        Modifier
                            .size(14.dp)
                            .background(scheme.onErrorContainer, RoundedCornerShape(3.dp))
                    )
                } else {
                    SgGlyphIcon(glyph = SgGlyph.Send, size = 20.dp, tint = scheme.onPrimary)
                }
            }
        }
    }
}

/** 会话栏：当前会话标题 + 新建 / 历史 / 删除。 */
@Composable
private fun SessionBar(
    title: String,
    messageCount: Int,
    onNew: () -> Unit,
    onHistory: () -> Unit,
    onDelete: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = SgSpace.page)
            .padding(top = 8.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Surface(
            shape = MaterialTheme.shapes.large,
            color = scheme.surfaceContainerLow,
            contentColor = scheme.onSurface,
            modifier = Modifier.weight(1f)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SgGlyphIcon(glyph = SgGlyph.Chat, size = 14.dp, tint = scheme.onSurfaceVariant)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (messageCount > 0) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = messageCount.toString() + " 条",
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant
                    )
                }
            }
        }
        SessionIcon(glyph = SgGlyph.Plus, onClick = onNew)
        SessionIcon(glyph = SgGlyph.History, onClick = onHistory)
        SessionIcon(glyph = SgGlyph.Trash, onClick = onDelete)
    }
}

@Composable
private fun SessionIcon(glyph: SgGlyph, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = scheme.surfaceContainerHigh,
        contentColor = scheme.onSurfaceVariant,
        modifier = Modifier.size(34.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            SgGlyphIcon(glyph = glyph, size = 16.dp, tint = scheme.onSurfaceVariant)
        }
    }
}

/** 历史会话列表：整行进会话，行尾垃圾桶删单个会话。 */
@Composable
private fun SessionHistoryDialog(
    sessions: List<ChatSession>,
    currentId: String,
    onPick: (String) -> Unit,
    onRequestDelete: (ChatSession) -> Unit,
    onDismiss: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("历史会话") },
        text = {
            if (sessions.isEmpty()) {
                Text(
                    text = "还没有会话。发一条新消息就会自动存下来。",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant
                )
            } else {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    sessions.forEach { session ->
                        val selected = session.id == currentId
                        Surface(
                            onClick = { onPick(session.id) },
                            shape = MaterialTheme.shapes.medium,
                            color = if (selected) scheme.secondaryContainer else scheme.surfaceContainerHigh,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 3.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        text = session.title.ifBlank { "新对话" },
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = if (selected) scheme.onSecondaryContainer else scheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = DateUtils.getRelativeTimeSpanString(session.updatedAt).toString(),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = scheme.onSurfaceVariant
                                    )
                                }
                                Surface(
                                    onClick = { onRequestDelete(session) },
                                    shape = CircleShape,
                                    color = scheme.surfaceContainer,
                                    modifier = Modifier.size(30.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        SgGlyphIcon(
                                            glyph = SgGlyph.Trash,
                                            size = 14.dp,
                                            tint = scheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                SgGlyphIcon(glyph = SgGlyph.Close, size = 16.dp, tint = scheme.onSurfaceVariant)
                Spacer(Modifier.width(6.dp))
                Text("关闭")
            }
        }
    )
}
