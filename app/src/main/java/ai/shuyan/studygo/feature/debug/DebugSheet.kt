package ai.shuyan.studygo.feature.debug

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.shuyan.studygo.core.debug.DebugLog
import ai.shuyan.studygo.ui.icon.SgGlyph
import ai.shuyan.studygo.ui.icon.SgGlyphIcon

data class DebugSnapshot(
    val model: String,
    val baseUrl: String,
    val hasKey: Boolean,
    val totalTokens: Int,
    val messageCount: Int,
    val streaming: Boolean
)

/**
 * 开发者面板：连接状态、性能指标、SSE 日志、应急开关。
 * 入口在「我的 → 关于」长按打开。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DebugSheet(
    snapshot: DebugSnapshot,
    onClearLog: () -> Unit,
    onClearChat: () -> Unit,
    onSimulateError: () -> Unit,
    onVisualTest: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val entries by DebugLog.entries.collectAsState()
    val ttft by DebugLog.lastTtftMs.collectAsState()
    val clipboard = LocalClipboardManager.current
    val listState = rememberLazyListState()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = scheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).background(scheme.error, CircleShape))
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "开发者面板",
                    style = MaterialTheme.typography.titleLarge,
                    color = scheme.onSurface
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = "临时调试用，正式版会关掉",
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant
            )

            Spacer(Modifier.height(14.dp))
            MetricGrid(snapshot = snapshot, ttftMs = ttft)

            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ActionChip("清空日志", SgGlyph.Trash, Modifier.weight(1f), onClearLog)
                ActionChip("清空对话", SgGlyph.Chat, Modifier.weight(1f), onClearChat)
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ActionChip("注入错误", SgGlyph.Bug, Modifier.weight(1f), onSimulateError)
                ActionChip(
                    "复制日志",
                    SgGlyph.Copy,
                    Modifier.weight(1f),
                    { clipboard.setText(AnnotatedString(entries.joinToString("\n") { it.line() })) }
                )
            }

            Spacer(Modifier.height(16.dp))
            Text(
                text = "可视化自检（点一下就发一条渲染请求）",
                style = MaterialTheme.typography.labelLarge,
                color = scheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))
            val tests = listOf(
                "行内公式",
                "独立公式",
                "函数图像",
                "分子式 2D",
                "分子式 3D",
                "流程图",
                "HTML 动效",
                "测验卡片",
                "板书动作"
            )
            tests.chunked(3).forEachIndexed { rowIndex, rowItems ->
                if (rowIndex > 0) Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    rowItems.forEach { label ->
                        ActionChip(label, SgGlyph.Play2, Modifier.weight(1f)) { onVisualTest(label) }
                    }
                    repeat(3 - rowItems.size) { Spacer(Modifier.weight(1f)) }
                }
            }

            Spacer(Modifier.height(16.dp))
            Text(
                text = "SSE 日志（" + entries.size + "）",
                style = MaterialTheme.typography.labelLarge,
                color = scheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))

            Surface(
                shape = MaterialTheme.shapes.medium,
                color = scheme.surfaceContainerHighest,
                modifier = Modifier.fillMaxWidth()
            ) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(150.dp)
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    items(entries) { entry ->
                        Text(
                            text = entry.line(),
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp
                            ),
                            color = scheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MetricGrid(snapshot: DebugSnapshot, ttftMs: Long) {
    val scheme = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        MetricRow("模型", snapshot.model)
        MetricRow("端点", snapshot.baseUrl)
        MetricRow("API Key", if (snapshot.hasKey) "已配置" else "未配置")
        MetricRow("本次 tokens", snapshot.totalTokens.toString())
        MetricRow("消息数", snapshot.messageCount.toString())
        MetricRow("流式状态", if (snapshot.streaming) "生成中" else "空闲")
        MetricRow("首字延迟 TTFT", if (ttftMs < 0) "—" else ttftMs.toString() + " ms")
        MetricRow("主题色（primary）", scheme.primary.value.toString(16).take(8))
    }
}

@Composable
private fun MetricRow(label: String, value: String) {
    val scheme = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = scheme.onSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
            color = scheme.onSurface
        )
    }
}

@Composable
private fun ActionChip(
    label: String,
    glyph: SgGlyph,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        color = scheme.surfaceContainerHigh,
        contentColor = scheme.onSurface
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            SgGlyphIcon(glyph = glyph, size = 14.dp, tint = scheme.onSurfaceVariant)
            Spacer(Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1
            )
        }
    }
}
