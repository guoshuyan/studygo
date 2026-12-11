package ai.shuyan.studygo.feature.settings

import android.content.Context
import android.speech.tts.TextToSpeech
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import ai.shuyan.studygo.core.voice.VoiceRecorder
import ai.shuyan.studygo.data.net.SpeechClient
import ai.shuyan.studygo.data.provider.ModelSpec
import ai.shuyan.studygo.data.provider.ProviderBundle
import ai.shuyan.studygo.data.provider.ProviderConfig
import ai.shuyan.studygo.data.provider.ProviderStore
import ai.shuyan.studygo.ui.icon.SgGlyph
import ai.shuyan.studygo.ui.icon.SgGlyphIcon
import ai.shuyan.studygo.ui.provider.ProviderLogo
import java.util.Locale
import kotlinx.coroutines.launch

/**
 * 服务商设置页 —— 布局对齐 RikkaHub 的 SettingProviderPage：
 * 顶部可滚动 TopAppBar + 服务商卡片列表（图标 / 名称 / 类型 · 模型数 / 启用开关 / 箭头）
 * + 右下「添加服务商」扩展 FAB；点进详情页改名称、Base URL、Key、模型。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProvidersScreen(
    store: ProviderStore,
    onBack: () -> Unit,
    onChanged: () -> Unit,
    onToast: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    val bundle by store.bundle.collectAsState()
    var detail by remember { mutableStateOf<ProviderConfig?>(null) }
    var showAdd by remember { mutableStateOf(false) }
    var pickingChat by remember { mutableStateOf(false) }
    var pickingVoice by remember { mutableStateOf("") }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val speech = remember { SpeechClient() }
    val voice = remember { VoiceRecorder(context) }
    val speaker = rememberSystemSpeaker()
    var recording by remember { mutableStateOf(false) }

    DisposableEffect(Unit) { onDispose { voice.release() } }

    val micPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted && voice.start()) {
            recording = true
            onToast("录音中…再点一次结束")
        } else {
            onToast("麦克风不可用")
        }
    }

    BackHandler(enabled = true) {
        when {
            showAdd -> showAdd = false
            pickingChat -> pickingChat = false
            pickingVoice.isNotEmpty() -> pickingVoice = ""
            detail != null -> detail = null
            else -> onBack()
        }
    }

    if (detail != null) {
        ProviderDetailPage(
            provider = detail!!,
            onBack = { detail = null },
            onSave = { updated ->
                store.upsert(updated)
                detail = null
                onChanged()
            },
            onDelete = {
                store.remove(detail!!.id)
                detail = null
                onChanged()
            }
        )
        return
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = androidx.compose.ui.graphics.Color.Transparent,
        topBar = {
            TopAppBar(
                title = { Text("服务商") },
                navigationIcon = {
                    androidx.compose.material3.IconButton(onClick = onBack) {
                        SgGlyphIcon(glyph = SgGlyph.ChevronLeft, size = 20.dp, tint = scheme.onSurface)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = androidx.compose.ui.graphics.Color.Transparent
                )
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showAdd = true },
                containerColor = scheme.primaryContainer,
                contentColor = scheme.onPrimaryContainer,
                icon = { SgGlyphIcon(glyph = SgGlyph.Plus, size = 18.dp, tint = scheme.onPrimaryContainer) },
                text = { Text("添加服务商") }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .statusBarsPadding(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                CurrentModelCard(
                    bundle = bundle,
                    onClick = { pickingChat = true }
                )
            }

            items(bundle.providers, key = { it.id }) { provider ->
                ProviderItemRow(
                    provider = provider,
                    selected = provider.id == bundle.activeProviderId,
                    onToggle = { enabled ->
                        store.upsert(provider.copy(enabled = enabled))
                        onChanged()
                    },
                    onClick = { detail = provider }
                )
            }

            item {
                VoiceSection(
                    bundle = bundle,
                    recording = recording,
                    onPickTts = { pickingVoice = ModelSpec.KIND_TTS },
                    onPickAsr = { pickingVoice = ModelSpec.KIND_ASR },
                    onTestTts = {
                        val ttsProvider = bundle.providers.firstOrNull { it.id == bundle.ttsProviderId }
                        val sample = "你好，我是大肥鱼老师，我们开始上课吧。"
                        if (ttsProvider != null && ttsProvider.hasKey) {
                            scope.launch {
                                onToast("正在合成…")
                                speech.synthesize(ttsProvider, bundle.ttsModelId.ifBlank { "stella" }, sample)
                                    .onSuccess { voice.playWav(it); onToast("播放中") }
                                    .onFailure { speaker.speak(sample) }
                            }
                        } else {
                            speaker.speak(sample)
                        }
                    },
                    onRecord = {
                        if (recording) {
                            recording = false
                            val bytes = voice.stop()
                            val asrProvider = bundle.providers.firstOrNull { it.id == bundle.asrProviderId }
                            if (bytes == null || bytes.isEmpty()) {
                                onToast("没录到声音")
                            } else if (asrProvider == null || !asrProvider.hasKey) {
                                onToast("先选一个 ASR 服务商并填 Key")
                            } else {
                                scope.launch {
                                    onToast("识别中…")
                                    speech.transcribe(asrProvider, bytes, "speech.ogg")
                                        .onSuccess { onToast("识别：" + it.take(80)) }
                                        .onFailure { onToast(it.message ?: "识别失败") }
                                }
                            }
                        } else {
                            micPermission.launch(android.Manifest.permission.RECORD_AUDIO)
                        }
                    }
                )
            }
        }
    }

    if (showAdd) {
        AddProviderDialog(
            onDismiss = { showAdd = false },
            onPick = { presetId ->
                val created = store.addPreset(presetId)
                showAdd = false
                onChanged()
                if (created != null) detail = created
            }
        )
    }

    if (pickingChat) {
        ModelPickerDialog(
            bundle = bundle,
            onDismiss = { pickingChat = false },
            onPick = { providerId, modelId ->
                store.selectChat(providerId, modelId)
                pickingChat = false
                onChanged()
            }
        )
    }

    if (pickingVoice.isNotEmpty()) {
        VoicePickerDialog(
            bundle = bundle,
            kind = pickingVoice,
            onDismiss = { pickingVoice = "" },
            onPick = { providerId, modelId ->
                if (pickingVoice == ModelSpec.KIND_TTS) {
                    store.selectTts(providerId, modelId)
                } else {
                    store.selectAsr(providerId, modelId)
                }
                pickingVoice = ""
                onChanged()
            }
        )
    }
}

@Composable
private fun CurrentModelCard(bundle: ProviderBundle, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        color = scheme.secondaryContainer,
        contentColor = scheme.onSecondaryContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SgGlyphIcon(glyph = SgGlyph.Chat, size = 20.dp, tint = scheme.onSecondaryContainer)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = bundle.activeModel()?.label ?: "未选择模型",
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    text = bundle.activeProvider()?.name ?: "先去添加服务商",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSecondaryContainer.copy(alpha = 0.75f)
                )
            }
            SgGlyphIcon(glyph = SgGlyph.ChevronRight, size = 18.dp, tint = scheme.onSecondaryContainer)
        }
    }
}

@Composable
private fun ProviderItemRow(
    provider: ProviderConfig,
    selected: Boolean,
    onToggle: (Boolean) -> Unit,
    onClick: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        color = scheme.surfaceContainerLow,
        contentColor = scheme.onSurface,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ProviderLogo(provider = provider, size = 38.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(text = provider.name, style = MaterialTheme.typography.titleMedium)
                Text(
                    text = provider.chatModels().size.toString() + " 个模型 · " +
                        if (provider.hasKey) "已配 Key" else "缺 Key",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant
                )
            }
            Switch(checked = provider.enabled, onCheckedChange = onToggle)
            SgGlyphIcon(glyph = SgGlyph.ChevronRight, size = 18.dp, tint = scheme.onSurfaceVariant)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProviderDetailPage(
    provider: ProviderConfig,
    onBack: () -> Unit,
    onSave: (ProviderConfig) -> Unit,
    onDelete: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    var name by remember { mutableStateOf(provider.name) }
    var baseUrl by remember { mutableStateOf(provider.baseUrl) }
    var apiKey by remember { mutableStateOf(provider.apiKey) }
    var models by remember { mutableStateOf(provider.models) }
    var addingModel by remember { mutableStateOf(false) }

    BackHandler { onBack() }

    if (addingModel) {
        AddModelDialog(
            onDismiss = { addingModel = false },
            onAdd = { spec ->
                models = models + spec
                addingModel = false
            }
        )
    }

    Scaffold(
        containerColor = androidx.compose.ui.graphics.Color.Transparent,
        topBar = {
            TopAppBar(
                title = { Text(provider.name, maxLines = 1) },
                navigationIcon = {
                    androidx.compose.material3.IconButton(onClick = onBack) {
                        SgGlyphIcon(glyph = SgGlyph.ChevronLeft, size = 20.dp, tint = scheme.onSurface)
                    }
                },
                actions = {
                    TextButton(onClick = {
                        onSave(
                            provider.copy(
                                name = name.ifBlank { provider.name },
                                baseUrl = baseUrl.trim(),
                                apiKey = apiKey.trim(),
                                models = models
                            )
                        )
                    }) { Text("保存") }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = androidx.compose.ui.graphics.Color.Transparent
                )
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
        ) {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("名称") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = baseUrl,
                onValueChange = { baseUrl = it },
                label = { Text("Base URL（OpenAI 兼容）") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = apiKey,
                onValueChange = { apiKey = it },
                label = { Text("API Key") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "模型",
                    style = MaterialTheme.typography.titleMedium,
                    color = scheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                Surface(
                    onClick = { addingModel = true },
                    shape = CircleShape,
                    color = scheme.primaryContainer,
                    contentColor = scheme.onPrimaryContainer
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SgGlyphIcon(glyph = SgGlyph.Plus, size = 14.dp, tint = scheme.onPrimaryContainer)
                        Spacer(Modifier.width(6.dp))
                        Text("添加模型", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            models.forEachIndexed { index, model ->
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = scheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SgGlyphIcon(
                            glyph = when (model.kind) {
                                ModelSpec.KIND_TTS -> SgGlyph.Speaker
                                ModelSpec.KIND_ASR -> SgGlyph.Mic
                                ModelSpec.KIND_VISION -> SgGlyph.Image
                                else -> SgGlyph.Chat
                            },
                            size = 16.dp,
                            tint = scheme.onSurfaceVariant
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = model.id,
                                style = MaterialTheme.typography.bodyLarge,
                                color = scheme.onSurface
                            )
                            Text(
                                text = kindLabel(model.kind),
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSurfaceVariant
                            )
                        }
                        androidx.compose.material3.IconButton(
                            onClick = { models = models.filterIndexed { i, _ -> i != index } }
                        ) {
                            SgGlyphIcon(glyph = SgGlyph.Trash, size = 16.dp, tint = scheme.onSurfaceVariant)
                        }
                    }
                }
            }
            Spacer(Modifier.height(18.dp))
            Surface(
                onClick = onDelete,
                shape = MaterialTheme.shapes.large,
                color = scheme.errorContainer,
                contentColor = scheme.onErrorContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SgGlyphIcon(glyph = SgGlyph.Trash, size = 18.dp, tint = scheme.onErrorContainer)
                    Spacer(Modifier.width(10.dp))
                    Text("删除这个服务商", style = MaterialTheme.typography.bodyLarge)
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun VoiceSection(
    bundle: ProviderBundle,
    recording: Boolean,
    onPickTts: () -> Unit,
    onPickAsr: () -> Unit,
    onTestTts: () -> Unit,
    onRecord: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Column {
        Text(
            text = "语音",
            style = MaterialTheme.typography.titleMedium,
            color = scheme.onSurface,
            modifier = Modifier.padding(vertical = 6.dp)
        )
        VoiceRow(
            glyph = SgGlyph.Speaker,
            title = "TTS 语音合成",
            value = voiceLabel(bundle, ModelSpec.KIND_TTS),
            action = "试听",
            onAction = onTestTts,
            onClick = onPickTts
        )
        Spacer(Modifier.height(8.dp))
        VoiceRow(
            glyph = SgGlyph.Mic,
            title = "ASR 语音识别",
            value = voiceLabel(bundle, ModelSpec.KIND_ASR),
            action = if (recording) "停止" else "录音",
            onAction = onRecord,
            onClick = onPickAsr
        )
    }
}

private fun voiceLabel(bundle: ProviderBundle, kind: String): String {
    val providerId = if (kind == ModelSpec.KIND_TTS) bundle.ttsProviderId else bundle.asrProviderId
    val modelId = if (kind == ModelSpec.KIND_TTS) bundle.ttsModelId else bundle.asrModelId
    val provider = bundle.providers.firstOrNull { it.id == providerId } ?: return "未选择"
    val models = if (kind == ModelSpec.KIND_TTS) provider.ttsModels() else provider.asrModels()
    val model = models.firstOrNull { it.id == modelId }
    return provider.name + " · " + (model?.label ?: "默认")
}

@Composable
private fun VoiceRow(
    glyph: SgGlyph,
    title: String,
    value: String,
    action: String,
    onAction: () -> Unit,
    onClick: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = scheme.surfaceContainerLow,
        contentColor = scheme.onSurface
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SgGlyphIcon(glyph = glyph, size = 18.dp, tint = scheme.onSurfaceVariant)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(text = title, style = MaterialTheme.typography.bodyLarge)
                Text(text = value, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
            }
            Surface(
                onClick = onAction,
                shape = CircleShape,
                color = scheme.secondaryContainer,
                contentColor = scheme.onSecondaryContainer
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SgGlyphIcon(glyph = SgGlyph.Play2, size = 12.dp, tint = scheme.onSecondaryContainer)
                    Spacer(Modifier.width(4.dp))
                    Text(text = action, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

@Composable
private fun AddProviderDialog(onDismiss: () -> Unit, onPick: (String) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("添加服务商") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    text = "先选一个预设，进去再填 Key。任何 OpenAI 兼容端点都能用。",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                ProviderBundle.PRESETS.forEach { preset ->
                    Surface(
                        onClick = { onPick(preset.id) },
                        shape = MaterialTheme.shapes.medium,
                        color = scheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            SgGlyphIcon(glyph = SgGlyph.Cloud, size = 16.dp, tint = scheme.onSurfaceVariant)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(text = preset.name, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = preset.baseUrl,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = scheme.onSurfaceVariant
                                )
                            }
                            SgGlyphIcon(glyph = SgGlyph.Plus, size = 16.dp, tint = scheme.onSurfaceVariant)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("关闭") } }
    )
}

@Composable
private fun ModelPickerDialog(
    bundle: ProviderBundle,
    onDismiss: () -> Unit,
    onPick: (String, String) -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("选择对话模型") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                bundle.providers.filter { it.enabled }.forEach { provider ->
                    Text(
                        text = provider.name,
                        style = MaterialTheme.typography.labelLarge,
                        color = scheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(6.dp))
                    provider.chatModels().forEach { model ->
                        val selected = provider.id == bundle.activeProviderId && model.id == bundle.activeModelId
                        Surface(
                            onClick = { onPick(provider.id, model.id) },
                            shape = MaterialTheme.shapes.medium,
                            color = if (selected) scheme.secondaryContainer else scheme.surfaceContainerHigh,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)
                        ) {
                            Text(
                                text = model.label,
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (selected) scheme.onSecondaryContainer else scheme.onSurface,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("关闭") } }
    )
}

@Composable
private fun VoicePickerDialog(
    bundle: ProviderBundle,
    kind: String,
    onDismiss: () -> Unit,
    onPick: (String, String) -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (kind == ModelSpec.KIND_TTS) "选择语音合成模型" else "选择语音识别模型") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                val candidates = bundle.providers.filter {
                    if (kind == ModelSpec.KIND_TTS) it.ttsModels().isNotEmpty() else it.asrModels().isNotEmpty()
                }
                if (candidates.isEmpty()) {
                    Text(
                        text = "还没有语音模型。进服务商详情，在模型里加 tts:stella 或 asr:xxx。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurfaceVariant
                    )
                } else {
                    candidates.forEach { provider ->
                        Text(
                            text = provider.name,
                            style = MaterialTheme.typography.labelLarge,
                            color = scheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(6.dp))
                        val models = if (kind == ModelSpec.KIND_TTS) provider.ttsModels() else provider.asrModels()
                        models.forEach { model ->
                            Surface(
                                onClick = { onPick(provider.id, model.id) },
                                shape = MaterialTheme.shapes.medium,
                                color = scheme.surfaceContainerHigh,
                                modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)
                            ) {
                                Text(
                                    text = model.label,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = scheme.onSurface,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                                )
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("关闭") } }
    )
}

internal fun kindLabel(kind: String): String = when (kind) {
    ModelSpec.KIND_TTS -> "语音合成 TTS"
    ModelSpec.KIND_ASR -> "语音识别 ASR"
    ModelSpec.KIND_VISION -> "视觉（可看图）"
    else -> "对话模型"
}

@Composable
private fun AddModelDialog(onDismiss: () -> Unit, onAdd: (ModelSpec) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    var id by remember { mutableStateOf("") }
    var kind by remember { mutableStateOf(ModelSpec.KIND_CHAT) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("添加模型") },
        text = {
            Column {
                OutlinedTextField(
                    value = id,
                    onValueChange = { id = it },
                    label = { Text("模型 ID（例如 deepseek-flash / stella）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(12.dp))
                listOf(
                    ModelSpec.KIND_CHAT to "对话",
                    ModelSpec.KIND_VISION to "视觉",
                    ModelSpec.KIND_TTS to "TTS 语音合成",
                    ModelSpec.KIND_ASR to "ASR 语音识别"
                ).forEach { (value, label) ->
                    Surface(
                        onClick = { kind = value },
                        shape = MaterialTheme.shapes.medium,
                        color = if (kind == value) scheme.secondaryContainer else scheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (kind == value) scheme.onSecondaryContainer else scheme.onSurface,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (id.isNotBlank()) onAdd(ModelSpec(id.trim(), id.trim(), kind))
            }) { Text("添加") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}

@Composable
private fun rememberSystemSpeaker(): Speaker {
    val context = LocalContext.current
    val speaker = remember { Speaker(context) }
    DisposableEffect(Unit) { onDispose { speaker.shutdown() } }
    return speaker
}

class Speaker(context: Context) {
    private val tts: TextToSpeech = TextToSpeech(context.applicationContext) { }

    fun speak(text: String) {
        tts.language = Locale.SIMPLIFIED_CHINESE
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "sg-demo")
    }

    fun shutdown() {
        runCatching { tts.stop() }
        runCatching { tts.shutdown() }
    }
}
