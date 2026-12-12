package ai.shuyan.studygo.ui.design

import android.content.Context
import android.provider.Settings
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import ai.shuyan.studygo.core.motion.SgMotion

/** 走整页栈的 overlay：三个页面共用一套进出动画、遮罩和返回顺序。 */
enum class SgOverlayPage { Providers, QaHistory, Stats }

/**
 * 系统「移除动画」开关，在应用根部读一次后全树共享。
 * 每个 SgEnter 都去查一次系统设置是 binder 调用，不值得。
 */
val LocalReduceMotion = staticCompositionLocalOf { false }

/** 只读：真正的系统读发生在 [SgReduceMotionProvider]。 */
@Composable
fun sgReduceMotion(): Boolean = LocalReduceMotion.current

/** 系统「移除动画」：ANIMATOR_DURATION_SCALE == 0 时一切过渡直接呈现。 */
fun sgSystemReduceMotion(context: Context): Boolean = runCatching {
    Settings.Global.getFloat(
        context.contentResolver,
        Settings.Global.ANIMATOR_DURATION_SCALE,
        1f
    ) == 0f
}.getOrDefault(false)

/** 根部注入一次，页面级只读。 */
@Composable
fun SgReduceMotionProvider(reduceMotion: Boolean, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalReduceMotion provides reduceMotion, content = content)
}

/**
 * 吃掉落在这层上的全部手势。
 * 放在 scrim 上，底页就既点不动也滑不动 —— 命中测试先到这层，手势根本到不了下层列表。
 */
fun Modifier.sgBlockInput(): Modifier = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            event.changes.forEach { it.consume() }
        }
    }
}

/**
 * overlay 页面栈：黑 32% scrim（带手势拦截）+ 右侧推入的整页。
 * [top] 为 null 表示栈空；常驻组合是为了让「首开」也走完一次真实的 transition。
 */
@Composable
fun SgOverlayStack(
    top: SgOverlayPage?,
    reduceMotion: Boolean,
    modifier: Modifier = Modifier,
    page: @Composable (SgOverlayPage) -> Unit
) {
    val scrim by animateFloatAsState(
        targetValue = if (top == null) 0f else 1f,
        animationSpec = tween(
            durationMillis = if (reduceMotion) 0 else SgMotionPlus.PAGE_IN_MS,
            easing = SgMotion.Enter
        ),
        label = "sgOverlayScrim"
    )
    Box(modifier = modifier.fillMaxSize()) {
        // 栈空时 scrim 不进树（不占位、也不拦手势），但 AnimatedContent 必须常驻：
        // 只有常驻，null → 页面 才是一次真正的 transition，首开才有右侧滑入 + 淡入。
        if (top != null || scrim > 0f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = SgMotionPlus.SCRIM_ALPHA * scrim))
                    .sgBlockInput()
            )
        }
        AnimatedContent(
            targetState = top,
            transitionSpec = { overlayTransition(reduceMotion) },
            modifier = Modifier.fillMaxSize(),
            label = "sgOverlayPages"
        ) { current ->
            if (current == null) {
                Box(Modifier.fillMaxSize())
            } else {
                SgPageSurface { page(current) }
            }
        }
    }
}

private fun AnimatedContentTransitionScope<SgOverlayPage?>.overlayTransition(
    reduceMotion: Boolean
): ContentTransform {
    if (reduceMotion) return EnterTransition.None togetherWith ExitTransition.None

    val enter = fadeIn(tween(SgMotionPlus.PAGE_IN_MS)) +
        slideInHorizontally(
            animationSpec = tween(SgMotionPlus.PAGE_IN_MS, easing = SgMotion.Enter)
        ) { full -> full / SgMotionPlus.OVERLAY_SLIDE_DIVISOR }
    val exit = fadeOut(tween(SgMotionPlus.EXIT_MS)) +
        slideOutHorizontally(
            animationSpec = tween(SgMotionPlus.EXIT_MS, easing = SgMotion.Exit)
        ) { full -> full / SgMotionPlus.OVERLAY_SLIDE_DIVISOR }
    return enter togetherWith exit
}

/** overlay 页的底：不透明。页面读起来是「新的一页」，不是浮在旧页上的卡片。 */
@Composable
fun SgPageSurface(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(scheme.surface, scheme.surfaceContainerLow)))
    ) {
        SgBackdropGlow()
        Box(Modifier.fillMaxSize()) { content() }
    }
}
