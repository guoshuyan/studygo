package ai.shuyan.studygo.ui.design

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.contentColorFor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ai.shuyan.studygo.core.motion.SgMotion
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

object SgSpace {
    val page: Dp = 20.dp
    val section: Dp = 26.dp
    val gap: Dp = 12.dp
    val cardPadding: Dp = 20.dp
}

/** 统一的卡片：大圆角 + 1dp 描边（比阴影更干净，也更像原生 M3）。 */
@Composable
fun SgCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    color: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    contentColor: Color = contentColorFor(color),
    contentPadding: Dp = SgSpace.cardPadding,
    outlined: Boolean = true,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = MaterialTheme.shapes.extraLarge
    val base = modifier
        .fillMaxWidth()
        .then(
            if (outlined) {
                Modifier.border(
                    width = 1.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                    shape = shape
                )
            } else {
                Modifier
            }
        )

    if (onClick != null) {
        Surface(
            onClick = onClick,
            modifier = base,
            shape = shape,
            color = color,
            contentColor = contentColor
        ) {
            Column(Modifier.padding(contentPadding), content = content)
        }
    } else {
        Surface(modifier = base, shape = shape, color = color, contentColor = contentColor) {
            Column(Modifier.padding(contentPadding), content = content)
        }
    }
}

/**
 * 入场动画：淡入 180ms + 上浮自身高度的 1/12（spring，不僵），逐项错位 40ms。
 * 位移量按自身高度算，所以卡片和高个子区块看起来是同一个动作。
 */
@Composable
fun SgEnter(index: Int = 0, content: @Composable () -> Unit) {
    val reduceMotion = sgReduceMotion()
    val alpha = remember { Animatable(if (reduceMotion) 1f else 0f) }
    val slide = remember { Animatable(if (reduceMotion) 1f else 0f) }
    LaunchedEffect(reduceMotion) {
        if (reduceMotion) {
            alpha.snapTo(1f)
            slide.snapTo(1f)
            return@LaunchedEffect
        }
        delay(index * SgMotion.STAGGER.toLong())
        launch { alpha.animateTo(1f, tween(SgMotion.FAST, easing = SgMotion.Enter)) }
        slide.animateTo(1f, SgMotion.settle())
    }
    Box(
        modifier = Modifier.graphicsLayer {
            this.alpha = alpha.value
            translationY = (1f - slide.value) * size.height / 12f
        }
    ) {
        content()
    }
}

@Composable
fun SgScreenHeader(
    title: String,
    subtitle: String,
    trailing: @Composable (() -> Unit)? = null
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (trailing != null) trailing()
    }
}

@Composable
fun SgSectionLabel(text: String, trailingText: String? = null) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(4.dp)
                    .background(MaterialTheme.colorScheme.primary, CircleShape)
            )
            Spacer(Modifier.size(8.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        if (trailingText != null) {
            Text(
                text = trailingText,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** 背景装饰光晕：给页面一点空气感，避免大片纯色。 */
@Composable
fun SgBackdropGlow(modifier: Modifier = Modifier) {
    val primary = MaterialTheme.colorScheme.primary
    val tertiary = MaterialTheme.colorScheme.tertiary
    Canvas(modifier.fillMaxSize()) {
        val r1 = size.width * 0.8f
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(primary.copy(alpha = 0.16f), Color.Transparent),
                center = Offset(size.width * 0.9f, -size.height * 0.02f),
                radius = r1
            ),
            radius = r1,
            center = Offset(size.width * 0.9f, -size.height * 0.02f)
        )
        val r2 = size.width * 0.7f
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(tertiary.copy(alpha = 0.10f), Color.Transparent),
                center = Offset(-size.width * 0.1f, size.height * 0.32f),
                radius = r2
            ),
            radius = r2,
            center = Offset(-size.width * 0.1f, size.height * 0.32f)
        )
    }
}
