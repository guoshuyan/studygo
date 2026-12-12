package ai.shuyan.studygo.ui.design

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.shuyan.studygo.core.motion.SgMotion
import ai.shuyan.studygo.ui.theme.SgBoardPaletteId
import ai.shuyan.studygo.ui.theme.boardPalette

private const val SPLASH_LOGO = "StudyGo"
private const val SPLASH_SUBTITLE = "会写黑板的教学 AI"

/**
 * 开屏：黑板底 + 粉笔字 Logo + 副标题，文案按字显现，随后整层淡出放大揭开主界面。
 *
 * 时间轴（首启，一条协程按帧推进，不逐字起协程）：
 * 0 → 400ms   整体 scale 0.96→1 + 淡入（强调曲线）
 * 0 → 280ms   Logo 7 字 × 40ms
 * 60 → 460ms  副标题 10 字 × 40ms
 * 460 → 910ms 停留 450ms
 * 910 → 1130ms 淡出 220ms + scale 1→1.02（≤1.2s）
 * 二启：180 + 100 + 220 = 500ms，文案直接出齐。
 */
@Composable
fun SgSplashOverlay(
    paletteId: SgBoardPaletteId,
    replay: Boolean,
    onFinished: () -> Unit,
    modifier: Modifier = Modifier
) {
    val board = boardPalette(paletteId)
    val reduceMotion = sgReduceMotion()

    val enterMs = if (replay) SgMotionPlus.SPLASH_REPLAY_ENTER_MS else SgMotionPlus.SPLASH_ENTER_MS
    val holdMs = if (replay) SgMotionPlus.SPLASH_REPLAY_HOLD_MS else SgMotionPlus.SPLASH_HOLD_MS
    val textEndMs = if (replay) {
        0L
    } else {
        maxOf(
            SgMotionPlus.SPLASH_CHAR_MS * SPLASH_LOGO.length,
            SgMotionPlus.SPLASH_SUBTITLE_LEAD_MS + SgMotionPlus.SPLASH_CHAR_MS * SPLASH_SUBTITLE.length
        )
    }
    val fadeStartMs = maxOf(enterMs.toLong(), textEndMs) + holdMs
    val totalMs = fadeStartMs + SgMotionPlus.SPLASH_FADE_OUT_MS

    var elapsed by remember(replay) { mutableStateOf(if (reduceMotion) totalMs else 0L) }

    LaunchedEffect(replay, reduceMotion, totalMs) {
        if (reduceMotion) {
            onFinished()
            return@LaunchedEffect
        }
        val start = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            val ms = (now - start) / 1_000_000L
            elapsed = ms
            if (ms >= totalMs) break
        }
        elapsed = totalMs
        onFinished()
    }

    val enterEase = SgMotion.Emphasized.transform((elapsed.toFloat() / enterMs).coerceIn(0f, 1f))
    val exitEase = SgMotion.Exit.transform(
        ((elapsed - fadeStartMs).toFloat() / SgMotionPlus.SPLASH_FADE_OUT_MS).coerceIn(0f, 1f)
    )
    // 底色首帧就是满的（不许白屏），只有文案做 400ms 淡入；退出时整层一起淡掉
    val containerAlpha = (1f - exitEase).coerceIn(0f, 1f)
    val contentAlpha = (enterEase * (1f - exitEase)).coerceIn(0f, 1f)
    val scale = (SgMotionPlus.SPLASH_SCALE_FROM +
        (1f - SgMotionPlus.SPLASH_SCALE_FROM) * enterEase) *
        (1f + (SgMotionPlus.SPLASH_SCALE_EXIT - 1f) * exitEase)

    val logoChars = if (replay) {
        SPLASH_LOGO.length
    } else {
        ((elapsed / SgMotionPlus.SPLASH_CHAR_MS).toInt() + 1).coerceIn(0, SPLASH_LOGO.length)
    }
    val subtitleChars = if (replay) {
        SPLASH_SUBTITLE.length
    } else {
        (((elapsed - SgMotionPlus.SPLASH_SUBTITLE_LEAD_MS) / SgMotionPlus.SPLASH_CHAR_MS).toInt() + 1)
            .coerceIn(0, SPLASH_SUBTITLE.length)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer { this.alpha = containerAlpha }
            .sgBlockInput()
    ) {
        // 黑板底色不参与缩放，避免 0.96 时露出下层
        Box(Modifier.fillMaxSize().background(board.surface))
        Column(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    this.alpha = contentAlpha
                    scaleX = scale
                    scaleY = scale
                }
                .padding(horizontal = 28.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            SplashLine(
                text = SPLASH_LOGO,
                visible = logoChars,
                style = MaterialTheme.typography.displayMedium.copy(
                    fontFamily = FontFamily.Serif,
                    letterSpacing = 1.5.sp
                ),
                color = board.chalk
            )
            Spacer(Modifier.height(14.dp))
            SplashLine(
                text = SPLASH_SUBTITLE,
                visible = subtitleChars,
                style = MaterialTheme.typography.titleMedium.copy(letterSpacing = 1.sp),
                color = board.chalkDim
            )
        }
    }
}

/** 一行按字显现的粉笔字；只在「显现到第几个字」变化时才重排文本。 */
@Composable
private fun SplashLine(
    text: String,
    visible: Int,
    style: androidx.compose.ui.text.TextStyle,
    color: Color
) {
    val annotated = remember(text, visible) { revealText(text, visible) }
    Text(text = annotated, style = style, color = color)
}

/** 未显现的字用全透明占位：布局宽度从一开始就稳定，字不会跳。 */
private fun revealText(text: String, visible: Int): AnnotatedString = buildAnnotatedString {
    append(text)
    if (visible < text.length) {
        addStyle(
            style = SpanStyle(color = Color.Transparent),
            start = visible.coerceIn(0, text.length),
            end = text.length
        )
    }
}
