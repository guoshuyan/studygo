package ai.shuyan.studygo.feature.history

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ai.shuyan.studygo.core.motion.SgMotion
import ai.shuyan.studygo.data.qa.BoardQa
import ai.shuyan.studygo.data.qa.QaStore
import ai.shuyan.studygo.ui.design.SgCard
import ai.shuyan.studygo.ui.design.SgEnter
import ai.shuyan.studygo.ui.design.SgSpace
import ai.shuyan.studygo.ui.icon.SgGlyph
import ai.shuyan.studygo.ui.icon.SgGlyphIcon
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private const val MAX_ANSWER_LINES = 6
private const val MAX_STAGGER = 6
private const val UNTITLED_LESSON = "未命名课程"

private val qaTimeFormatter: DateTimeFormatter =
    DateTimeFormatter.ofPattern("M月d日 HH:mm", Locale.CHINA)

private fun BoardQa.timeLabel(): String =
    Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).format(qaTimeFormatter)

private fun BoardQa.titleLabel(): String =
    lessonTitle.ifBlank { UNTITLED_LESSON }

/** 课上「举手提问」的历史记录：按时间倒序，可单条删除、可清空、可按课程标题筛选。 */
@Composable
fun QaHistoryScreen(
    qaStore: QaStore,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    val items by qaStore.items.collectAsState()
    var filter by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingDelete by remember { mutableStateOf<BoardQa?>(null) }
    var confirmClear by remember { mutableStateOf(false) }

    val ordered = remember(items) { items.sortedByDescending { it.at } }
    val titles = remember(ordered) { ordered.map { it.titleLabel() }.distinct() }
    val visible = remember(ordered, filter) {
        if (filter == null) ordered else ordered.filter { it.titleLabel() == filter }
    }

    BackHandler { onBack() }

    Column(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(horizontal = SgSpace.page)
            .padding(top = 18.dp)
    ) {
        SgEnter(0) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    onClick = onBack,
                    shape = CircleShape,
                    color = scheme.surfaceContainerHigh,
                    contentColor = scheme.onSurfaceVariant
                ) {
                    SgGlyphIcon(
                        glyph = SgGlyph.ArrowBack,
                        size = 18.dp,
                        tint = scheme.onSurfaceVariant,
                        modifier = Modifier.padding(9.dp)
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "提问记录",
                        style = MaterialTheme.typography.headlineSmall,
                        color = scheme.onSurface
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = if (ordered.isEmpty()) {
                            "课上举手提过的问题都会留在这里"
                        } else {
                            "共 " + ordered.size + " 条 · 按时间倒序"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant
                    )
                }
                if (ordered.isNotEmpty()) {
                    Surface(
                        onClick = { confirmClear = true },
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
            }
        }

        Spacer(Modifier.height(16.dp))

        if (ordered.isEmpty()) {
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
                                            scheme.primaryContainer.copy(alpha = 0.85f),
                                            scheme.primaryContainer.copy(alpha = 0f)
                                        )
                                    ),
                                    CircleShape
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            SgGlyphIcon(
                                glyph = SgGlyph.Quote,
                                size = 34.dp,
                                tint = scheme.onSurfaceVariant.copy(alpha = 0.55f)
                            )
                        }
                        Spacer(Modifier.height(14.dp))
                        Text(
                            text = "还没有举手提问记录，上课时点右下角「举手」就能提问",
                            style = MaterialTheme.typography.bodyMedium,
                            color = scheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 24.dp)
                        )
                    }
                }
            }
        } else {
            if (titles.size > 1) {
                SgEnter(1) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item {
                            FilterPill(
                                text = "全部",
                                glyph = SgGlyph.List,
                                selected = filter == null,
                                onClick = { filter = null }
                            )
                        }
                        items(titles) { title ->
                            FilterPill(
                                text = title,
                                glyph = SgGlyph.Book,
                                selected = filter == title,
                                onClick = { filter = if (filter == title) null else title }
                            )
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
            }

            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 28.dp),
                modifier = Modifier.weight(1f)
            ) {
                itemsIndexed(visible, key = { _, record -> record.id }) { index, record ->
                    SgEnter(index.coerceAtMost(MAX_STAGGER)) {
                        QaCard(record = record, onDelete = { pendingDelete = record })
                    }
                }
            }
        }
    }

    val target = pendingDelete
    if (target != null) {
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("删除这条提问？") },
            text = {
                Text(
                    text = "「" + target.question.replace("\n", " ").take(40) + "」会从提问记录里移除，删了就找不回来了。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        qaStore.remove(target.id)
                        pendingDelete = null
                    }
                ) { Text("删除") }
            },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("取消") } }
        )
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("清空提问记录？") },
            text = {
                Text(
                    text = "共 " + ordered.size + " 条记录会全部删除，删了就找不回来了。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        qaStore.clear()
                        confirmClear = false
                        filter = null
                    }
                ) { Text("清空") }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("取消") } }
        )
    }
}

@Composable
private fun FilterPill(text: String, glyph: SgGlyph, selected: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val contentColor = if (selected) scheme.onPrimaryContainer else scheme.onSurfaceVariant
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = if (selected) scheme.primaryContainer else scheme.surfaceContainerHigh,
        contentColor = contentColor
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SgGlyphIcon(glyph = glyph, size = 12.dp, tint = contentColor)
            Spacer(Modifier.width(5.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun QaCard(record: BoardQa, onDelete: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    var expanded by rememberSaveable(record.id) { mutableStateOf(false) }
    var hasOverflow by remember(record.id) { mutableStateOf(false) }
    val arrowAngle by animateFloatAsState(
        targetValue = if (expanded) 90f else 0f,
        animationSpec = tween(durationMillis = SgMotion.STANDARD, easing = SgMotion.Enter),
        label = "qa-answer-arrow"
    )

    SgCard(contentPadding = 16.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = record.titleLabel(),
                        style = MaterialTheme.typography.labelMedium,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Spacer(Modifier.width(6.dp))
                    Surface(shape = CircleShape, color = scheme.surfaceContainerHigh) {
                        Text(
                            text = "第 " + (record.stepIndex + 1) + " 段",
                            style = MaterialTheme.typography.labelSmall,
                            color = scheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                }
                Spacer(Modifier.height(3.dp))
                Text(
                    text = record.timeLabel(),
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant.copy(alpha = 0.75f)
                )
            }
            Surface(
                onClick = onDelete,
                shape = CircleShape,
                color = scheme.surfaceContainerHigh,
                contentColor = scheme.onSurfaceVariant
            ) {
                SgGlyphIcon(
                    glyph = SgGlyph.Trash,
                    size = 14.dp,
                    tint = scheme.onSurfaceVariant,
                    modifier = Modifier.padding(7.dp)
                )
            }
        }

        if (record.stepSay.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = record.stepSay,
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant.copy(alpha = 0.8f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(Modifier.height(10.dp))
        Text(
            text = record.question,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            color = scheme.onSurface
        )

        if (record.answer.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = record.answer,
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
                maxLines = if (expanded) Int.MAX_VALUE else MAX_ANSWER_LINES,
                overflow = TextOverflow.Ellipsis,
                onTextLayout = { layout -> if (!expanded) hasOverflow = layout.hasVisualOverflow },
                modifier = Modifier.animateContentSize(animationSpec = SgMotion.settleSnappy())
            )
            if (hasOverflow || expanded) {
                Spacer(Modifier.height(8.dp))
                Surface(
                    onClick = { expanded = !expanded },
                    shape = CircleShape,
                    color = scheme.surfaceContainerHigh,
                    contentColor = scheme.onSurfaceVariant
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SgGlyphIcon(
                            glyph = SgGlyph.ChevronRight,
                            size = 13.dp,
                            tint = scheme.onSurfaceVariant,
                            modifier = Modifier.rotate(arrowAngle)
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = if (expanded) "收起" else "展开",
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }
            }
        }
    }
}
