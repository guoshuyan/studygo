package ai.shuyan.studygo.feature.debug

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import ai.shuyan.studygo.core.debug.DebugLog
import ai.shuyan.studygo.data.lesson.BoardOp
import ai.shuyan.studygo.feature.board.BoardOpView
import ai.shuyan.studygo.feature.board.BoardVisual
import ai.shuyan.studygo.feature.board.OpReveal
import ai.shuyan.studygo.ui.render.SgBlockView
import ai.shuyan.studygo.ui.theme.LocalBoardColors

/** 渲染自检：每种块给一个最小样例，能不能看见一目了然。 */
@Composable
fun RenderLabSheet(onDismiss: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val logs by DebugLog.entries.collectAsState()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = scheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp)
                .padding(bottom = 28.dp)
        ) {
            Text(
                text = "渲染自检",
                style = MaterialTheme.typography.titleLarge,
                color = scheme.onSurface
            )
            Text(
                text = "下面六块学科渲染 + 一张板书动作，都能看见就是通的",
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant
            )
            Spacer(Modifier.height(14.dp))

            SampleBlock(title = "公式 KaTeX") {
                SgBlockView(
                    kind = "formula",
                    payload = "F_{\\text{合}} = ma,\\quad a = \\frac{F}{m}",
                    darkTheme = false,
                    textColor = scheme.onSurface,
                    backgroundColor = scheme.surfaceContainerLowest
                )
            }
            SampleBlock(title = "分子式 SMILES") {
                SgBlockView(
                    kind = "mol",
                    payload = "CCO",
                    darkTheme = false,
                    textColor = scheme.onSurface,
                    backgroundColor = scheme.surfaceContainerLowest
                )
            }
            SampleBlock(title = "函数图像") {
                SgBlockView(
                    kind = "plot",
                    payload = "x^2-2",
                    darkTheme = false,
                    textColor = scheme.onSurface,
                    backgroundColor = scheme.surfaceContainerLowest
                )
            }
            SampleBlock(title = "受力示意图") {
                SgBlockView(
                    kind = "fbd",
                    payload = "incline",
                    darkTheme = false,
                    textColor = scheme.onSurface,
                    backgroundColor = scheme.surfaceContainerLowest
                )
            }
            // 带分支的真图：能看到分层布局和条件连线（|标签| 是边上的文字）
            SampleBlock(title = "流程图 Mermaid（真分层）") {
                SgBlockView(
                    kind = "mermaid",
                    payload = "graph TD; A[受力] --> B[合外力]; B -->|不为零| C[加速度]",
                    darkTheme = false,
                    textColor = scheme.onSurface,
                    backgroundColor = scheme.surfaceContainerLowest
                )
            }
            SampleBlock(title = "原生动画块 Anim") {
                SgBlockView(
                    kind = "anim",
                    payload = "parabola",
                    darkTheme = false,
                    textColor = scheme.onSurface,
                    backgroundColor = scheme.surfaceContainerLowest
                )
            }
            // 板书动作：直接复用黑板里的 BoardOpView，看到的样式就是上课时的样式
            SampleBlock(title = "板书动作 wave / circle / highlight / underline") {
                val board = LocalBoardColors.current
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = board.surface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        val darkBoard = board.surface.luminance() < 0.5f
                        BoardOpSample(BoardOp.TYPE_TITLE, "title：标题的荧光笔跟着字一起长", darkBoard)
                        BoardOpSample(BoardOp.TYPE_WAVE, "wave：波浪下划线，写完字才画线", darkBoard)
                        BoardOpSample(BoardOp.TYPE_CIRCLE, "circle：手绘圈（这里是画到一半）", darkBoard, stroke = 0.55f)
                        BoardOpSample(BoardOp.TYPE_HIGHLIGHT, "highlight：荧光笔只压文字下半截", darkBoard, stroke = 0.7f)
                        BoardOpSample(BoardOp.TYPE_UNDERLINE, "underline：直线下划线", darkBoard)
                        BoardOpSample(BoardOp.TYPE_PARAGRAPH, "光标：写到一半的样子", darkBoard, typing = true)
                        Text(
                            text = "节奏：55ms/字 · 标点 ×3.5 · 段末 450ms · 强调笔画 260~600ms",
                            style = BoardVisual.chalkStyle(BoardVisual.caption, board.chalkDim),
                            color = board.chalkDim
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            Text(
                text = "最近渲染日志",
                style = MaterialTheme.typography.labelLarge,
                color = scheme.onSurfaceVariant
            )
            Spacer(Modifier.height(6.dp))
            logs.filter { it.tag.startsWith("RENDER") }.takeLast(12).forEach { entry ->
                Text(
                    text = entry.line(),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant
                )
            }
        }
    }
}

/**
 * 板书动作预览的一行。[stroke] 是强调笔画的进度：1 是写完的样子，0.55 是笔画画到一半；
 * [typing] 传 true 则停在「字写到一半 + 光标」的状态。
 */
@Composable
private fun BoardOpSample(type: String, text: String, darkBoard: Boolean, stroke: Float = 1f, typing: Boolean = false) {
    BoardOpView(
        op = BoardOp("lab-" + type, type, text),
        reveal = OpReveal(
            chars = if (typing) text.length / 2 else text.length,
            stroke = if (typing) 0f else stroke,
            cursor = typing
        ),
        darkTheme = darkBoard
    )
}

@Composable
private fun SampleBlock(title: String, content: @Composable () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium,
            color = scheme.onSurfaceVariant
        )
        Spacer(Modifier.height(4.dp))
        Row(horizontalArrangement = Arrangement.Start) {
            Column(modifier = Modifier.fillMaxWidth()) {
                content()
            }
        }
    }
}
