package ai.shuyan.studygo.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

enum class SgThemeId(val label: String, val subtitle: String) {
    Forest("森林", "深绿黑板，像真实课堂"),
    Ink("墨蓝", "夜里久看不刺眼"),
    Paper("暖纸", "纸感阅读，白天最舒服"),
    Dynamic("动态取色", "跟随壁纸（Android 12+）")
}

val LocalBoardColors = staticCompositionLocalOf { boardPalette(SgBoardPaletteId.Chalk) }

/** 主题预览色板：给「我的」里的配色卡片用，不必真的切主题。 */
fun previewSwatches(id: SgThemeId): List<Color> = when (id) {
    SgThemeId.Forest -> listOf(ForestLight.primary, ForestLight.primaryContainer, ForestLight.tertiaryContainer, ForestLight.surface)
    SgThemeId.Ink -> listOf(InkLight.primary, InkLight.primaryContainer, InkLight.tertiaryContainer, InkLight.surface)
    SgThemeId.Paper -> listOf(PaperLight.primary, PaperLight.primaryContainer, PaperLight.tertiaryContainer, PaperLight.surface)
    SgThemeId.Dynamic -> listOf(ForestLight.primary, ForestLight.secondaryContainer, ForestLight.tertiary, ForestLight.surfaceContainerHighest)
}

@Composable
fun StudyGoTheme(
    themeId: SgThemeId = SgThemeId.Forest,
    boardPaletteId: SgBoardPaletteId = SgBoardPaletteId.Chalk,
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    // 板书手写体只在主题入口查一次资源表；缺字体自动退 Serif（见 SgFonts.board）
    val boardFont = remember(context) { SgFonts.board(context) }
    val dynamicSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    val scheme: ColorScheme = when (themeId) {
        SgThemeId.Forest -> if (darkTheme) ForestDark else ForestLight
        SgThemeId.Ink -> if (darkTheme) InkDark else InkLight
        SgThemeId.Paper -> if (darkTheme) PaperDark else PaperLight
        SgThemeId.Dynamic ->
            if (dynamicSupported) {
                if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            } else {
                if (darkTheme) ForestDark else ForestLight
            }
    }

    CompositionLocalProvider(
        LocalBoardColors provides boardPalette(boardPaletteId),
        LocalSgBoardFont provides boardFont
    ) {
        MaterialTheme(
            colorScheme = scheme,
            typography = SgTypography,
            shapes = SgShapes,
            content = content
        )
    }
}
