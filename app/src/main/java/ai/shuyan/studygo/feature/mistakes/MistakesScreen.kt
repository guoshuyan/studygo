package ai.shuyan.studygo.feature.mistakes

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import ai.shuyan.studygo.data.mistake.MistakeRecord
import ai.shuyan.studygo.ui.design.SgEnter
import ai.shuyan.studygo.ui.design.SgScreenHeader
import ai.shuyan.studygo.ui.design.SgSpace
import ai.shuyan.studygo.ui.icon.SgGlyph
import ai.shuyan.studygo.ui.icon.SgGlyphIcon

@Composable
fun MistakesScreen(
    items: List<MistakeRecord>,
    onRemove: (String) -> Unit,
    onClearAll: () -> Unit,
    onRetryLesson: (MistakeRecord) -> Unit,
    onGoAsk: () -> Unit,
    onComingSoon: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme

    Column(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(horizontal = SgSpace.page)
            .padding(top = 18.dp)
    ) {
        SgEnter(0) {
            SgScreenHeader(
                title = "错题本",
                subtitle = if (items.isEmpty()) "错过的题，换个讲法再来一遍" else "共 " + items.size + " 道，答错自动收进来"
            )
        }

        Spacer(Modifier.height(16.dp))

        if (items.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                SgEnter(1) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(
                            modifier = Modifier
                                .size(108.dp)
                                .background(
                                    Brush.radialGradient(
                                        listOf(
                                            scheme.primaryContainer.copy(alpha = 0.9f),
                                            scheme.primaryContainer.copy(alpha = 0f)
                                        )
                                    ),
                                    CircleShape
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            SgGlyphIcon(glyph = SgGlyph.Book, size = 36.dp, tint = scheme.onSurfaceVariant)
                        }
                        Spacer(Modifier.height(14.dp))
                        Text(
                            text = "这里还空着",
                            style = MaterialTheme.typography.titleLarge,
                            color = scheme.onSurface
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "去上一节课，答错的选择题会自动收进来",
                            style = MaterialTheme.typography.bodyMedium,
                            color = scheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(20.dp))
                        Surface(
                            onClick = onGoAsk,
                            shape = CircleShape,
                            color = scheme.primary,
                            contentColor = scheme.onPrimary
                        ) {
                            Text(
                                text = "去问一题",
                                style = MaterialTheme.typography.labelLarge,
                                modifier = Modifier.padding(horizontal = 22.dp, vertical = 12.dp)
                            )
                        }
                    }
                }
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.weight(1f))
                Surface(
                    onClick = onClearAll,
                    shape = CircleShape,
                    color = scheme.surfaceContainerHigh,
                    contentColor = scheme.onSurfaceVariant
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SgGlyphIcon(glyph = SgGlyph.Trash, size = 13.dp, tint = scheme.onSurfaceVariant)
                        Spacer(Modifier.width(6.dp))
                        Text("清空", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                items(items, key = { it.id }) { record ->
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = scheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(16.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = record.lessonTitle,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = scheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f)
                                )
                                Surface(
                                    onClick = { onRemove(record.id) },
                                    shape = CircleShape,
                                    color = scheme.surfaceContainerHigh
                                ) {
                                    SgGlyphIcon(
                                        glyph = SgGlyph.Check,
                                        size = 13.dp,
                                        tint = scheme.onSurfaceVariant,
                                        modifier = Modifier.padding(7.dp)
                                    )
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = record.prompt,
                                style = MaterialTheme.typography.titleMedium,
                                color = scheme.onSurface
                            )
                            if (record.explanation.isNotBlank()) {
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    text = record.explanation,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = scheme.onSurfaceVariant
                                )
                            }
                            Spacer(Modifier.height(10.dp))
                            Surface(
                                onClick = { onRetryLesson(record) },
                                shape = CircleShape,
                                color = scheme.primaryContainer,
                                contentColor = scheme.onPrimaryContainer
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    SgGlyphIcon(
                                        glyph = SgGlyph.Play2,
                                        size = 13.dp,
                                        tint = scheme.onPrimaryContainer
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text("重练这道题", style = MaterialTheme.typography.labelLarge)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
