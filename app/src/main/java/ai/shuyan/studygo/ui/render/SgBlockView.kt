package ai.shuyan.studygo.ui.render

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp

/**
 * 学科渲染块统一入口：全部原生 Compose/Canvas 绘制。
 * WebView 方案在这台机器上被证伪（JS 执行成功但内容从不合成），已整体移除，见 HANDOFF 第 4 节。
 *
 * kind 由 SgBlockParser 的围栏指令或 BoardOp.t 给出：
 * formula / plot / fbd / mol / mermaid / flow / mindmap / anim
 *
 * darkTheme、backgroundColor、allowLive 保留是为了不改动调用方签名：原生绘制不看背景色，
 * 也不再需要「先给快照、点开再看」的延后策略，所以这里一律直接画。
 */
@Composable
fun SgBlockView(
    kind: String,
    payload: String,
    darkTheme: Boolean,
    modifier: Modifier = Modifier,
    textColor: Color = MaterialTheme.colorScheme.onSurface,
    backgroundColor: Color = Color.Transparent,
    allowLive: Boolean = true,
    onExpand: (() -> Unit)? = null
) {
    when (kind) {
        "formula" -> NativeFormula(latex = payload, color = textColor, modifier = modifier)
        "plot" -> NativePlot(payload = payload, color = textColor, modifier = modifier)
        "fbd" -> NativeForceDiagram(color = textColor, modifier = modifier)
        "mol" -> NativeMolecule(smiles = payload, color = textColor, modifier = modifier)
        "mermaid", "flow", "mindmap" -> NativeFlow(source = payload, color = textColor, modifier = modifier)
        "anim" -> SgAnimView(payload = payload, color = textColor, modifier = modifier)
        else -> UnknownBlock(
            kind = kind,
            payload = payload,
            textColor = textColor,
            modifier = modifier,
            onExpand = onExpand
        )
    }
}

/**
 * 交互版（聊天里点开可视化块）：原生块本身就能拖动缩放，这里只是换个大尺寸容器。
 * 保留独立入口，方便以后给展开态加额外的操作条。
 */
@Composable
fun SgInteractiveBlock(
    kind: String,
    payload: String,
    darkTheme: Boolean,
    textColor: Color,
    backgroundColor: Color,
    modifier: Modifier = Modifier
) {
    SgBlockView(
        kind = kind,
        payload = payload,
        darkTheme = darkTheme,
        modifier = modifier,
        textColor = textColor,
        backgroundColor = backgroundColor
    )
}

/** 不认识的 kind：把内容原样显示出来，至少不丢信息，也不会炸。 */
@Composable
private fun UnknownBlock(
    kind: String,
    payload: String,
    textColor: Color,
    modifier: Modifier,
    onExpand: (() -> Unit)?
) {
    val boxModifier = if (onExpand != null) {
        modifier.fillMaxWidth().clickable { onExpand() }
    } else {
        modifier.fillMaxWidth()
    }
    Box(modifier = boxModifier) {
        Text(
            text = payload.ifBlank { "（空块：" + kind + "）" },
            style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
            color = textColor,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
        )
    }
}
