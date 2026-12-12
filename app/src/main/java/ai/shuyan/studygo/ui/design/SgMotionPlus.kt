package ai.shuyan.studygo.ui.design

import ai.shuyan.studygo.core.motion.SgMotion

/**
 * SgMotion 之外还需要的动效 token：这里只放常量，不放动画逻辑。
 * 曲线与主时长一律复用 SgMotion，只补它没覆盖的档位（出场 200ms、整页/开屏节奏、位移比例）。
 */
object SgMotionPlus {
    /** 出场：LinearOutSlowInEasing 200ms（SgMotion 只有 180 / 260 / 400）。 */
    const val EXIT_MS = 200

    /** 整页进入时长：与 tab 切换同一档，页面感统一。 */
    const val PAGE_IN_MS = SgMotion.STANDARD

    /** tab 横向位移只有屏宽的 1/10：方向感够、不抢注意。 */
    const val TAB_SLIDE_DIVISOR = 10

    /** overlay 页从右侧推入，位移屏宽 1/4：读起来是「换了一页」而不是「弹出一层」。 */
    const val OVERLAY_SLIDE_DIVISOR = 4

    /** overlay 底下那层黑蒙版的不透明度。 */
    const val SCRIM_ALPHA = 0.32f

    // ---- 开屏 ----
    /** 文案按字显现的节奏（毫秒/字）。 */
    const val SPLASH_CHAR_MS = 40L
    /** 副标题比 Logo 晚起一个字序，避免两行同时闪。 */
    const val SPLASH_SUBTITLE_LEAD_MS = 60L
    /** 开屏整体入场（scale 0.96→1 + 淡入）：强调曲线 400ms。 */
    const val SPLASH_ENTER_MS = SgMotion.EMPHASIS
    /** 文案出齐后的停留。 */
    const val SPLASH_HOLD_MS = 450L
    /** 揭开主界面：淡出 220ms + scale 1→1.02。 */
    const val SPLASH_FADE_OUT_MS = 220L
    /** 第二次启动：缩短到 500ms（180 + 100 + 220）。 */
    const val SPLASH_REPLAY_ENTER_MS = SgMotion.FAST
    const val SPLASH_REPLAY_HOLD_MS = 100L
    /** 入场起始缩放与退出放大终值。 */
    const val SPLASH_SCALE_FROM = 0.96f
    const val SPLASH_SCALE_EXIT = 1.02f
}
