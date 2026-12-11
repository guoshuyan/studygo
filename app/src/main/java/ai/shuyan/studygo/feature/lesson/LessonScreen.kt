package ai.shuyan.studygo.feature.lesson

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import ai.shuyan.studygo.core.motion.SgMotion
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import ai.shuyan.studygo.ui.design.SgCard
import ai.shuyan.studygo.ui.design.SgEnter
import ai.shuyan.studygo.ui.design.SgScreenHeader
import ai.shuyan.studygo.ui.design.SgSectionLabel
import ai.shuyan.studygo.ui.design.SgSpace
import ai.shuyan.studygo.ui.icon.SgGlyph
import ai.shuyan.studygo.ui.icon.SgGlyphIcon
import ai.shuyan.studygo.ui.theme.LocalBoardColors
import kotlinx.coroutines.delay
import kotlin.random.Random

@Composable
fun LessonScreen(
    onStartLesson: (String) -> Unit,
    onGenerateLesson: (String) -> Unit,
    generating: Boolean,
    onOpenMistakes: () -> Unit,
    onComingSoon: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var topic by remember { mutableStateOf("") }
    val scheme = MaterialTheme.colorScheme

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .padding(horizontal = SgSpace.page)
            .padding(top = 18.dp)
    ) {
        SgEnter(0) {
            SgScreenHeader(
                title = "授课",
                subtitle = "AI 老师在黑板上边讲边写"
            )
        }

        Spacer(Modifier.height(20.dp))

        SgEnter(1) { BoardPreviewCard(onStart = { onStartLesson("physics") }, onComingSoon = onComingSoon) }

        Spacer(Modifier.height(14.dp))

        SgEnter(2) {
            SgCard(color = scheme.surfaceContainerLow) {
                Text(
                    text = "让 AI 现场备一节课",
                    style = MaterialTheme.typography.titleMedium,
                    color = scheme.onSurface
                )
                Spacer(Modifier.height(8.dp))
                androidx.compose.material3.OutlinedTextField(
                    value = topic,
                    onValueChange = { topic = it },
                    placeholder = { Text("想学什么？例如：匀变速直线运动的图像") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                Surface(
                    onClick = { if (topic.isNotBlank() && !generating) onGenerateLesson(topic.trim()) },
                    shape = CircleShape,
                    color = scheme.primary,
                    contentColor = scheme.onPrimary
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SgGlyphIcon(
                            glyph = if (generating) SgGlyph.Cloud else SgGlyph.Sparkle,
                            size = 15.dp,
                            tint = scheme.onPrimary
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (generating) "备课中…" else "开始备课",
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(SgSpace.section))

        SgEnter(4) {
            Column {
                SgSectionLabel(text = "从这些开始", trailingText = "高一进度")
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    MiniCourseCard(
                        subject = "物理",
                        topic = "受力分析",
                        container = scheme.secondaryContainer,
                        onContainer = scheme.onSecondaryContainer,
                        modifier = Modifier.weight(1f),
                        onClick = { onStartLesson("physics") }
                    )
                    MiniCourseCard(
                        subject = "化学",
                        topic = "乙醇结构",
                        container = scheme.tertiaryContainer,
                        onContainer = scheme.onTertiaryContainer,
                        modifier = Modifier.weight(1f),
                        onClick = { onStartLesson("chemistry") }
                    )
                }
            }
        }

        Spacer(Modifier.height(SgSpace.section))

        SgEnter(5) {
            SgCard(onClick = onOpenMistakes) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .background(scheme.surfaceContainerHighest, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        SgGlyphIcon(glyph = SgGlyph.Book, size = 19.dp, tint = scheme.onSurfaceVariant)
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = "从错题开讲（去错题本）",
                            style = MaterialTheme.typography.titleMedium,
                            color = scheme.onSurface
                        )
                        Text(
                            text = "把错过的一道题，讲成一节课",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant
                        )
                    }
                    SgGlyphIcon(
                        glyph = SgGlyph.ChevronRight,
                        size = 18.dp,
                        tint = scheme.onSurfaceVariant
                    )
                }
            }
        }

        Spacer(Modifier.height(28.dp))
    }
}

@Composable
private fun BoardPreviewCard(onStart: () -> Unit, onComingSoon: (String) -> Unit) {
    val board = LocalBoardColors.current
    val highlight = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        delay(420)
        highlight.animateTo(1f, tween(SgMotion.EMPHASIS, easing = SgMotion.Enter))
    }

    Surface(
        onClick = onStart,
        shape = MaterialTheme.shapes.extraLarge,
        color = board.surface,
        modifier = Modifier.fillMaxWidth()
    ) {
        Box {
            Canvas(Modifier.matchParentSize()) {
                val random = Random(7)
                repeat(90) {
                    val x = random.nextFloat() * size.width
                    val y = random.nextFloat() * size.height
                    drawCircle(
                        color = board.chalk.copy(alpha = 0.045f),
                        radius = 0.7f + random.nextFloat() * 1.4f,
                        center = androidx.compose.ui.geometry.Offset(x, y)
                    )
                }
            }

            Column(Modifier.padding(22.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).background(board.accent, CircleShape))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "黑板预览",
                        style = MaterialTheme.typography.labelMedium,
                        color = board.chalkDim
                    )
                }
                Spacer(Modifier.height(16.dp))
                Text(
                    text = "牛顿第二定律",
                    style = MaterialTheme.typography.displaySmall,
                    color = board.chalk
                )
                Spacer(Modifier.height(10.dp))
                Box(
                    Modifier
                        .height(8.dp)
                        .width(140.dp)
                        .graphicsLayer {
                            scaleX = highlight.value
                            transformOrigin = TransformOrigin(0f, 0.5f)
                        }
                        .background(board.highlight.copy(alpha = 0.6f), RoundedCornerShape(4.dp))
                )
                Spacer(Modifier.height(14.dp))
                Text(
                    text = "F = ma",
                    style = MaterialTheme.typography.headlineSmall,
                    color = board.chalk
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "力不是维持运动的原因，而是改变运动状态的原因。",
                    style = MaterialTheme.typography.bodyLarge,
                    color = board.chalkDim
                )
                Spacer(Modifier.height(20.dp))
                Surface(
                    onClick = onStart,
                    shape = CircleShape,
                    color = board.accent,
                    contentColor = board.surface
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SgGlyphIcon(glyph = SgGlyph.Play, size = 16.dp, tint = board.surface)
                        Spacer(Modifier.width(8.dp))
                        Text(text = "开始上课", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
    }
}

@Composable
private fun MiniCourseCard(
    subject: String,
    topic: String,
    container: Color,
    onContainer: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = MaterialTheme.shapes.extraLarge,
        color = container,
        contentColor = onContainer
    ) {
        Column(
            modifier = Modifier
                .background(Brush.verticalGradient(listOf(container, container.copy(alpha = 0.7f))))
                .padding(16.dp)
        ) {
            Text(
                text = subject,
                style = MaterialTheme.typography.labelMedium,
                color = onContainer.copy(alpha = 0.75f)
            )
            Spacer(Modifier.height(6.dp))
            Text(text = topic, style = MaterialTheme.typography.titleLarge, color = onContainer)
            Spacer(Modifier.height(16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "开讲",
                    style = MaterialTheme.typography.labelMedium,
                    color = onContainer.copy(alpha = 0.8f)
                )
                SgGlyphIcon(
                    glyph = SgGlyph.ChevronRight,
                    size = 14.dp,
                    tint = onContainer.copy(alpha = 0.8f)
                )
            }
        }
    }
}
