package ai.shuyan.studygo.core.motion

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.spring

/**
 * 全局动效 token：所有 animate* 都从这里取曲线与时长，禁止就地写魔法数字。
 */
object SgMotion {
    const val FAST = 180
    const val STANDARD = 260
    const val EMPHASIS = 400
    const val STAGGER = 40

    val Enter: Easing = FastOutSlowInEasing
    val Exit: Easing = LinearOutSlowInEasing

    /** 强调曲线：黑板翻开、卡片聚焦这类大动作。 */
    val Emphasized: Easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)

    /** 位置/缩放统一走 spring，避免 tween 的僵直感。 */
    fun <T> settle(): AnimationSpec<T> = spring(
        dampingRatio = 0.75f,
        stiffness = 380f
    )

    /** 呼吸/待机类循环动画的周期。 */
    const val BREATH = 1400

    /** 内容生长（流式吐字、气泡变高）用的更硬的 spring，避免"软绵绵"。 */
    fun <T> settleSnappy(): androidx.compose.animation.core.FiniteAnimationSpec<T> = spring(
        dampingRatio = 0.9f,
        stiffness = 500f
    )

    const val PRESS_SCALE = 0.97f

    /** 打字机节奏（毫秒/字）；TTS 可用时由 onRangeStart 接管，此值仅兜底。 */
    const val CHAR_MS = 38L
    const val PUNCT_PAUSE_MS = 120L
    const val LINE_PAUSE_MS = 250L
}
