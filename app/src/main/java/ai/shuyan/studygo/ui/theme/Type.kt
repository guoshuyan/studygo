package ai.shuyan.studygo.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/*
 * 中文排版基线（用户反馈「字体看着别扭」的落点）：
 *   1. 正文字族统一走 SgFonts.ui（系统中文无衬线），不再各处 FontFamily.Default；
 *   2. 中文正文行高 >= 1.55（bodyLarge 16/26=1.63、bodyMedium 14/22=1.57、bodySmall 12/19=1.58），
 *      1.5 以下密不透风，这是「别扭」的主要来源；
 *   3. 大字标题按单行排版目标给行高（1.28~1.54）并收 0.2sp 字距：中文大字号在默认字距下偏松散，
 *      而把标题行高推到 1.55 会白白撑高卡片（displaySmall 36sp 要多 12sp 高度），所以只收字距不抬行距；
 *   4. label 系列（chip/按钮/角标）保持原行高：那是单行 UI chrome，抬行高只会让所有 chip 长高 2dp。
 */
internal val SgTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = SgFonts.ui,
        fontWeight = FontWeight.Normal,
        fontSize = 36.sp,
        lineHeight = 46.sp,   // 44 -> 46，单行标题不再贴顶
        letterSpacing = (-0.2).sp
    ),
    headlineMedium = TextStyle(
        fontFamily = SgFonts.ui,
        fontWeight = FontWeight.SemiBold,
        fontSize = 28.sp,
        lineHeight = 38.sp,   // 36 -> 38
        letterSpacing = (-0.2).sp
    ),
    headlineSmall = TextStyle(
        fontFamily = SgFonts.ui,
        fontWeight = FontWeight.SemiBold,
        fontSize = 24.sp,
        lineHeight = 34.sp,   // 32 -> 34
        letterSpacing = (-0.2).sp
    ),
    titleLarge = TextStyle(
        fontFamily = SgFonts.ui,
        fontWeight = FontWeight.SemiBold,
        fontSize = 22.sp,
        lineHeight = 34.sp,   // 30 -> 34，1.55，标题有时会折行
        letterSpacing = (-0.2).sp
    ),
    titleMedium = TextStyle(
        fontFamily = SgFonts.ui,
        fontWeight = FontWeight.Medium,
        fontSize = 17.sp,
        lineHeight = 27.sp    // 26 -> 27，1.59
    ),
    bodyLarge = TextStyle(
        fontFamily = SgFonts.ui,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 26.sp    // 1.63，已达标
    ),
    bodyMedium = TextStyle(
        fontFamily = SgFonts.ui,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 22.sp    // 1.57
    ),
    bodySmall = TextStyle(
        fontFamily = SgFonts.ui,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 19.sp    // 18 -> 19，1.58（1.5 时小字挤成一片）
    ),
    labelLarge = TextStyle(
        fontFamily = SgFonts.ui,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    labelMedium = TextStyle(
        fontFamily = SgFonts.ui,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp
    )
)
