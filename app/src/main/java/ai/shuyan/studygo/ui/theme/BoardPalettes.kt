package ai.shuyan.studygo.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/** 黑板配色与软件配色完全解耦：软件可以浅色，黑板照样深绿。 */
enum class SgBoardPaletteId(val label: String, val subtitle: String) {
    Chalk("墨绿黑板", "经典教室，粉笔白字"),
    InkBlue("墨蓝黑板", "夜里不刺眼"),
    WarmPaper("暖纸黑板", "纸感阅读，白天最舒服"),
    Night("纯黑夜板", "OLED 省电，对比最强")
}

@Immutable
data class BoardColors(
    val surface: Color,
    val chalk: Color,
    val chalkDim: Color,
    val accent: Color,
    val highlight: Color,
    val underline: Color
)

fun boardPalette(id: SgBoardPaletteId): BoardColors = when (id) {
    SgBoardPaletteId.Chalk -> BoardColors(
        surface = Color(0xFF0F2417),
        chalk = Color(0xFFE8F5E9),
        chalkDim = Color(0xFF8FB49B),
        accent = Color(0xFF7FD79A),
        highlight = Color(0xFFFFE082),
        underline = Color(0xFFFF8A65)
    )

    SgBoardPaletteId.InkBlue -> BoardColors(
        surface = Color(0xFF0B1B2B),
        chalk = Color(0xFFE3F2FD),
        chalkDim = Color(0xFF8FA9C4),
        accent = Color(0xFF9EC6FF),
        highlight = Color(0xFFFFE082),
        underline = Color(0xFFFF8A65)
    )

    SgBoardPaletteId.WarmPaper -> BoardColors(
        surface = Color(0xFFFAF6EF),
        chalk = Color(0xFF3E3630),
        chalkDim = Color(0xFF8A7F72),
        accent = Color(0xFF8A5A3B),
        highlight = Color(0xFFFFE082),
        underline = Color(0xFFC1440E)
    )

    SgBoardPaletteId.Night -> BoardColors(
        surface = Color(0xFF000000),
        chalk = Color(0xFFF2F2F2),
        chalkDim = Color(0xFF8C8C8C),
        accent = Color(0xFF8AE6A8),
        highlight = Color(0xFFFFD54F),
        underline = Color(0xFFFF7043)
    )
}

fun boardSwatches(id: SgBoardPaletteId): List<Color> {
    val palette = boardPalette(id)
    return listOf(palette.surface, palette.chalk, palette.accent, palette.highlight)
}
