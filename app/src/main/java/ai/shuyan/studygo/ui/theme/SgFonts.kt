package ai.shuyan.studygo.ui.theme

import ai.shuyan.studygo.R
import android.content.Context
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight

/**
 * 字体分工的唯一出处。界面/板书/公式/代码各拿一条族，别在业务文件里再写 `FontFamily.Xxx`。
 *
 * | 成员 | 用在哪 | 族 |
 * |---|---|---|
 * | [ui] | 界面正文、聊天文字、按钮标签 | 系统中文 SansSerif（各厂商 ROM 的思源黑/苹方等价物，中文覆盖最稳） |
 * | [board] | 板书（黑板）逐字书写 | 打包的手写体 `res/font/sg_board_handwriting.ttf`；缺失时退到 [boardFallback] |
 * | [boardFallback] | 手写体缺失时的板书 | Serif（宋体，笔画粗细有变化，比黑体更像粉笔字；见下方说明） |
 * | [math] | 公式里的数学变量 | Serif（正体衬线 = 课本公式的罗马体） |
 * | [mathText] | 公式里的文字模式 / 中文（`\text{...}`） | 与 [ui] 同一族；中文硬套数学斜体会变成假斜体，很别扭 |
 * | [mono] | 代码、终端、数字对齐 | Monospace |
 *
 * 手写体的降级链（任何一步失败都只是换字体，不崩）：
 *   1. `R.font.sg_board_handwriting` 存在 → 用它（代码里保留 R 引用，release 的 shrinkResources 才不裁这张表）；
 *   2. 资源名查不到（被裁掉/被删）→ [boardFallback]（Serif）。
 * 想换手写体：直接覆盖 `app/src/main/res/font/sg_board_handwriting.ttf`，无需改代码。
 * 为什么不用 `FontFamily.Cursive` 兜底：Android 系统没有内置中文手写/楷体，Cursive 只覆盖拉丁字母，
 * 中文会掉回系统无衬线兜底（比 Serif 更难看）；Serif 是宋体，笔画有粗细变化，最接近粉笔字。
 */
internal object SgFonts {

    /** 界面正文字体：系统中文无衬线。 */
    val ui: FontFamily = FontFamily.SansSerif

    /** 公式数学体：衬线，配 FontStyle.Italic 才是课本里的变量斜体。 */
    val math: FontFamily = FontFamily.Serif

    /** 公式文字模式（`\text{}`）与中文：走正文字体，且不加斜体。 */
    val mathText: FontFamily = ui

    /** 代码 / 数字等宽。 */
    val mono: FontFamily = FontFamily.Monospace

    /** 手写体缺失时的板书兜底：宋体（衬线）。 */
    val boardFallback: FontFamily = FontFamily.Serif

    /** res/font 下的文件名（不带扩展名）。 */
    private const val BOARD_FONT_RES = "sg_board_handwriting"

    @Volatile
    private var boardCache: FontFamily? = null

    /**
     * 板书手写体。资源存在就用它，否则 [boardFallback]；整个过程不抛异常。
     * 结果按进程缓存，重复调用不再查资源表。
     */
    fun board(context: Context): FontFamily {
        boardCache?.let { return it }
        val family = runCatching {
            // 名字探针：资源没打进包（例如 release 裁剪后）就退兜底，别让首帧抛 Resources.NotFound
            val present = context.resources.getIdentifier(BOARD_FONT_RES, "font", context.packageName) != 0
            if (!present) {
                null
            } else {
                FontFamily(Font(R.font.sg_board_handwriting, FontWeight.Normal, FontStyle.Normal))
            }
        }.getOrNull() ?: boardFallback
        boardCache = family
        return family
    }
}

/** 板书字族：主题入口算一次，板书各处直接取，避免每帧查资源。 */
internal val LocalSgBoardFont = staticCompositionLocalOf { SgFonts.boardFallback }
