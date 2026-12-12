package ai.shuyan.studygo.feature.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import ai.shuyan.studygo.BuildConfig
import ai.shuyan.studygo.data.AppPrefs
import ai.shuyan.studygo.data.Persona
import ai.shuyan.studygo.ui.design.SgCard
import ai.shuyan.studygo.ui.design.SgEnter
import ai.shuyan.studygo.ui.design.SgScreenHeader
import ai.shuyan.studygo.ui.design.SgSectionLabel
import ai.shuyan.studygo.ui.design.SgSpace
import ai.shuyan.studygo.ui.icon.SgGlyph
import ai.shuyan.studygo.ui.icon.SgGlyphIcon
import ai.shuyan.studygo.ui.theme.SgBoardPaletteId
import ai.shuyan.studygo.ui.theme.SgThemeId
import ai.shuyan.studygo.ui.theme.boardSwatches
import ai.shuyan.studygo.ui.theme.previewSwatches

@Composable
fun ProfileScreen(
    appTheme: SgThemeId,
    boardPalette: SgBoardPaletteId,
    nickname: String,
    personaId: String,
    personas: List<Persona>,
    providerLabel: String,
    devMode: Boolean,
    onAppThemeSelected: (SgThemeId) -> Unit,
    onBoardPaletteSelected: (SgBoardPaletteId) -> Unit,
    onNicknameChanged: (String) -> Unit,
    onPersonaSelected: (String) -> Unit,
    onSavePersona: (Persona) -> Unit,
    onDeletePersona: (String) -> Unit,
    onOpenProviders: () -> Unit,
    onToggleDevMode: () -> Unit,
    onOpenDebug: () -> Unit,
    onOpenQaHistory: () -> Unit,
    onOpenStats: () -> Unit,
    qaCount: Int = 0,
    // 全部流水里的总 token（「用量统计」行的副标题）；0 表示还没记过账
    usageTotalTokens: Long = 0,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    var showNickname by remember { mutableStateOf(false) }
    var showPersona by remember { mutableStateOf(false) }
    val appThemes = SgThemeId.entries
    val boardThemes = SgBoardPaletteId.entries
    val persona = personas.firstOrNull { it.id == personaId } ?: personas.first()

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .padding(horizontal = SgSpace.page)
            .padding(top = 18.dp)
    ) {
        SgEnter(0) { SgScreenHeader(title = "我的", subtitle = "配色、服务商与偏好") }

        Spacer(Modifier.height(18.dp))

        SgEnter(1) {
            SgCard(onClick = { showNickname = true }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(shape = CircleShape, color = scheme.primaryContainer, modifier = Modifier.size(46.dp)) {
                        Box(contentAlignment = Alignment.Center) {
                            SgGlyphIcon(glyph = SgGlyph.Person, size = 21.dp, tint = scheme.onPrimaryContainer)
                        }
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = nickname.ifBlank { "本地学习者" },
                            style = MaterialTheme.typography.titleMedium,
                            color = scheme.onSurface
                        )
                        Text(
                            text = "数据只存在这台手机",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant
                        )
                    }
                    SgGlyphIcon(glyph = SgGlyph.ChevronRight, size = 16.dp, tint = scheme.onSurfaceVariant)
                }
            }
        }

        Spacer(Modifier.height(SgSpace.section))
        SgEnter(2) {
            Column {
                SgSectionLabel(text = "学习记录")
                Spacer(Modifier.height(12.dp))
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SettingRow(
                        glyph = SgGlyph.Quote,
                        title = "提问记录",
                        value = if (qaCount > 0) qaCount.toString() + " 条" else "暂无",
                        onClick = onOpenQaHistory
                    )
                    SettingRow(
                        glyph = SgGlyph.Price,
                        title = "用量统计",
                        value = if (usageTotalTokens > 0) {
                            formatUsageTokens(usageTotalTokens) + " tokens"
                        } else {
                            "暂无"
                        },
                        onClick = onOpenStats
                    )
                }
            }
        }

        Spacer(Modifier.height(SgSpace.section))
        SgEnter(2) {
            Column {
                SgSectionLabel(text = "界面配色", trailingText = "动效与卡片风格")
                Spacer(Modifier.height(12.dp))
                SwatchGrid(
                    items = appThemes.map { theme ->
                        SwatchItem(
                            key = theme.name,
                            title = theme.label,
                            subtitle = theme.subtitle,
                            swatches = previewSwatches(theme),
                            selected = theme == appTheme
                        )
                    },
                    onSelect = { key -> onAppThemeSelected(appThemes.first { it.name == key }) }
                )
            }
        }

        Spacer(Modifier.height(SgSpace.section))
        SgEnter(3) {
            Column {
                SgSectionLabel(text = "黑板配色", trailingText = "与界面配色独立")
                Spacer(Modifier.height(12.dp))
                SwatchGrid(
                    items = boardThemes.map { palette ->
                        SwatchItem(
                            key = palette.name,
                            title = palette.label,
                            subtitle = palette.subtitle,
                            swatches = boardSwatches(palette),
                            selected = palette == boardPalette
                        )
                    },
                    onSelect = { key -> onBoardPaletteSelected(boardThemes.first { it.name == key }) }
                )
            }
        }

        Spacer(Modifier.height(SgSpace.section))
        SgEnter(4) {
            Column {
                SgSectionLabel(text = "模型与服务商")
                Spacer(Modifier.height(12.dp))
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SettingRow(
                        glyph = SgGlyph.Sliders,
                        title = "服务商与模型",
                        value = providerLabel,
                        onClick = onOpenProviders
                    )
                    SettingRow(
                        glyph = SgGlyph.Sparkle,
                        title = "人格预设",
                        value = persona.name,
                        onClick = { showPersona = true }
                    )
                }
            }
        }

        if (devMode) {
            Spacer(Modifier.height(SgSpace.section))
            SgEnter(5) {
                Column {
                    SgSectionLabel(text = "开发者", trailingText = "临时调试")
                    Spacer(Modifier.height(12.dp))
                    SettingRow(
                        glyph = SgGlyph.Sparkle,
                        title = "开发者面板",
                        value = "日志 / 可视化自检",
                        onClick = onOpenDebug
                    )
                }
            }
        }

        Spacer(Modifier.height(SgSpace.section))
        SgEnter(6) {
            Column {
                SgSectionLabel(text = "关于")
                Spacer(Modifier.height(12.dp))
                SgCard(
                    modifier = Modifier.combinedClickable(onClick = {}, onLongClick = onToggleDevMode),
                    color = scheme.surfaceContainerLow
                ) {
                    Text(
                        text = "StudyGo · 会写黑板的教学 AI",
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurface
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "v" + BuildConfig.VERSION_NAME + " (" + BuildConfig.VERSION_CODE +
                            ") · 长按这行卡片开关开发者面板",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant
                    )
                }
            }
        }

        Spacer(Modifier.height(28.dp))
    }

    if (showNickname) {
        NicknameDialog(
            current = nickname,
            onDismiss = { showNickname = false },
            onConfirm = {
                onNicknameChanged(it)
                showNickname = false
            }
        )
    }

    if (showPersona) {
        PersonaDialog(
            personas = personas,
            current = personaId,
            onDismiss = { showPersona = false },
            onPick = {
                onPersonaSelected(it)
                showPersona = false
            },
            onSavePersona = onSavePersona,
            onDeletePersona = onDeletePersona
        )
    }
}

/** 入口行副标题用的紧凑数字：1.2K / 3.40M。 */
private fun formatUsageTokens(count: Long): String = when {
    count >= 1_000_000_000 -> String.format(java.util.Locale.US, "%.2fB", count / 1_000_000_000.0)
    count >= 1_000_000 -> String.format(java.util.Locale.US, "%.2fM", count / 1_000_000.0)
    count >= 1_000 -> String.format(java.util.Locale.US, "%.1fK", count / 1_000.0)
    else -> count.toString()
}

private data class SwatchItem(
    val key: String,
    val title: String,
    val subtitle: String,
    val swatches: List<Color>,
    val selected: Boolean
)

@Composable
private fun SwatchGrid(items: List<SwatchItem>, onSelect: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        items.chunked(2).forEach { rowItems ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                rowItems.forEach { item ->
                    SwatchCard(item = item, modifier = Modifier.weight(1f), onClick = { onSelect(item.key) })
                }
                if (rowItems.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun SwatchCard(item: SwatchItem, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = MaterialTheme.shapes.extraLarge,
        color = if (item.selected) scheme.secondaryContainer else scheme.surfaceContainerLow,
        contentColor = if (item.selected) scheme.onSecondaryContainer else scheme.onSurface
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                item.swatches.forEach { color ->
                    Box(Modifier.size(17.dp).background(color, CircleShape))
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f)
                )
                if (item.selected) SgGlyphIcon(glyph = SgGlyph.Check, size = 15.dp)
            }
            Spacer(Modifier.height(2.dp))
            Text(
                text = item.subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = if (item.selected) {
                    scheme.onSecondaryContainer.copy(alpha = 0.75f)
                } else {
                    scheme.onSurfaceVariant
                }
            )
        }
    }
}

@Composable
private fun SettingRow(glyph: SgGlyph, title: String, value: String, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = scheme.surfaceContainerLow,
        contentColor = scheme.onSurface
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 15.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SgGlyphIcon(glyph = glyph, size = 19.dp, tint = scheme.onSurfaceVariant)
            Spacer(Modifier.width(12.dp))
            Text(text = title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Text(text = value, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
            Spacer(Modifier.width(6.dp))
            SgGlyphIcon(glyph = SgGlyph.ChevronRight, size = 15.dp, tint = scheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun NicknameDialog(current: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var text by remember { mutableStateOf(current) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("怎么称呼你") },
        text = {
            Column {
                Text(
                    text = "只用于问候语，随时可改，不会上传。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    label = { Text("昵称（可留空）") },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(text.trim()) }) { Text("保存") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}

@Composable
private fun PersonaDialog(
    personas: List<Persona>,
    current: String,
    onDismiss: () -> Unit,
    onPick: (String) -> Unit,
    onSavePersona: (Persona) -> Unit,
    onDeletePersona: (String) -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    var editing by remember { mutableStateOf<Persona?>(null) }
    var creating by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("人格预设") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    text = "点一下切换；右侧铅笔能改名字、说明和 prompt，内置的也能改。",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                personas.forEach { item ->
                    val selected = item.id == current
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 3.dp),
                        shape = MaterialTheme.shapes.medium,
                        color = if (selected) scheme.secondaryContainer else scheme.surfaceContainerHigh
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 12.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable { onPick(item.id) }
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = item.name,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = if (selected) scheme.onSecondaryContainer else scheme.onSurface
                                    )
                                    if (!item.builtIn) {
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            text = "自建",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = scheme.onSurfaceVariant
                                        )
                                    } else if (isPersonaOverridden(item)) {
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            text = "已改",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = scheme.primary
                                        )
                                    }
                                }
                                Text(
                                    text = item.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = scheme.onSurfaceVariant
                                )
                            }
                            if (selected) SgGlyphIcon(glyph = SgGlyph.Check, size = 16.dp)
                            Spacer(Modifier.width(6.dp))
                            Surface(
                                onClick = { editing = item },
                                shape = CircleShape,
                                color = scheme.surfaceContainer,
                                modifier = Modifier.size(28.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    SgGlyphIcon(glyph = SgGlyph.Edit, size = 14.dp, tint = scheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Surface(
                    onClick = { creating = true },
                    shape = CircleShape,
                    color = scheme.primaryContainer,
                    contentColor = scheme.onPrimaryContainer
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SgGlyphIcon(glyph = SgGlyph.Plus, size = 14.dp, tint = scheme.onPrimaryContainer)
                        Spacer(Modifier.width(6.dp))
                        Text(text = "新建人格", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("关闭") } }
    )

    if (creating || editing != null) {
        PersonaEditorDialog(
            initial = editing,
            base = editing?.let { builtInPersonaDefault(it.id) },
            onDismiss = {
                creating = false
                editing = null
            },
            onDelete = { target ->
                onDeletePersona(target.id)
                creating = false
                editing = null
            },
            // 写回内置默认内容：AppPrefs 认出「与默认完全一致」就清掉覆盖层
            onReset = { basePersona ->
                onSavePersona(basePersona)
                creating = false
                editing = null
            },
            onSave = { saved ->
                onSavePersona(saved)
                creating = false
                editing = null
            }
        )
    }
}

/** 内置人设的出厂默认；自建人设返回 null。 */
private fun builtInPersonaDefault(id: String): Persona? =
    AppPrefs.BUILT_IN_PERSONAS.firstOrNull { it.id == id }

/** 内置人设被改过没有（名字/说明/prompt 任一与出厂不同）。 */
private fun isPersonaOverridden(item: Persona): Boolean {
    val base = builtInPersonaDefault(item.id) ?: return false
    return item.name != base.name ||
        item.description != base.description ||
        item.prompt != base.prompt
}

@Composable
private fun PersonaEditorDialog(
    initial: Persona?,
    base: Persona?,
    onDismiss: () -> Unit,
    onDelete: (Persona) -> Unit,
    onReset: (Persona) -> Unit,
    onSave: (Persona) -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    var name by remember { mutableStateOf(initial?.name.orEmpty()) }
    var description by remember { mutableStateOf(initial?.description.orEmpty()) }
    var prompt by remember { mutableStateOf(initial?.prompt.orEmpty()) }
    // 只有改过（内容与出厂不同）才允许「恢复默认」
    val canReset = base != null &&
        (name != base.name || description != base.description || prompt != base.prompt)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                when {
                    initial == null -> "新建人格"
                    base != null -> "编辑内置人格"
                    else -> "编辑人格"
                }
            )
        },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                if (base != null) {
                    Text(
                        text = "内置人格也能改，改动只存在这台手机。",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("名字") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("一句话说明") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = prompt,
                    onValueChange = { prompt = it },
                    label = { Text("prompt（给 AI 的说话方式要求）") },
                    minLines = 6,
                    maxLines = 10,
                    modifier = Modifier.fillMaxWidth(),
                    supportingText = {
                        Text(
                            text = prompt.length.toString() + " 字 · 建议 150~300 字",
                            style = MaterialTheme.typography.labelSmall,
                            color = scheme.onSurfaceVariant
                        )
                    }
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (name.isNotBlank()) {
                        onSave(
                            Persona(
                                id = initial?.id ?: ("custom-" + System.currentTimeMillis()),
                                name = name.trim(),
                                description = description.trim().ifBlank { "自定义人格" },
                                prompt = prompt.trim(),
                                builtIn = initial?.builtIn ?: false
                            )
                        )
                    }
                }
            ) { Text("保存") }
        },
        dismissButton = {
            Row {
                if (base != null) {
                    TextButton(onClick = { onReset(base) }, enabled = canReset) {
                        SgGlyphIcon(
                            glyph = SgGlyph.Refresh,
                            size = 15.dp,
                            tint = if (canReset) scheme.primary else scheme.onSurfaceVariant
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("恢复默认")
                    }
                } else if (initial != null) {
                    TextButton(onClick = { onDelete(initial) }) { Text("删除") }
                }
                TextButton(onClick = onDismiss) { Text("取消") }
            }
        }
    )
}
