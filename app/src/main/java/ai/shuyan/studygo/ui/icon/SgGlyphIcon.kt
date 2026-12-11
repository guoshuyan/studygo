package ai.shuyan.studygo.ui.icon

import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Animation
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FormatListBulleted
import androidx.compose.material.icons.rounded.FormatQuote
import androidx.compose.material.icons.rounded.Functions
import androidx.compose.material.icons.rounded.Gesture
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PriceChange
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 图标统一走 Material Rounded（与 RikkaHub 一致），不再手画路径。
 * 枚举只是语义别名，方便业务代码按含义引用。
 */
enum class SgGlyph {
    ChevronRight,
    ChevronLeft,
    Play,
    Send,
    List,
    Sliders,
    Check,
    Chat,
    Book,
    Person,
    Sparkle,
    Cloud,
    Mic,
    Speaker,
    Image,
    Plus,
    Bug,
    Copy,
    Trash,
    Play2,
    Refresh,
    Search,
    Quote,
    History,
    More,
    Stop,
    Price,
    Gesture,
    Function,
    Edit,
    Close,
    ArrowBack,
    ArrowForward,
    Anim
}

fun SgGlyph.vector(): ImageVector = when (this) {
    SgGlyph.ChevronRight -> Icons.Rounded.ChevronRight
    SgGlyph.ChevronLeft -> Icons.Rounded.ChevronLeft
    SgGlyph.Play, SgGlyph.Play2 -> Icons.Rounded.PlayArrow
    SgGlyph.Send -> Icons.Rounded.Send
    SgGlyph.List -> Icons.Rounded.FormatListBulleted
    SgGlyph.Sliders -> Icons.Rounded.Tune
    SgGlyph.Check -> Icons.Rounded.Check
    SgGlyph.Chat -> Icons.Rounded.ChatBubbleOutline
    SgGlyph.Book -> Icons.Rounded.MenuBook
    SgGlyph.Person -> Icons.Rounded.Person
    SgGlyph.Sparkle -> Icons.Rounded.AutoAwesome
    SgGlyph.Cloud -> Icons.Rounded.Cloud
    SgGlyph.Mic -> Icons.Rounded.Mic
    SgGlyph.Speaker -> Icons.Rounded.VolumeUp
    SgGlyph.Image -> Icons.Rounded.Image
    SgGlyph.Plus -> Icons.Rounded.Add
    SgGlyph.Bug -> Icons.Rounded.BugReport
    SgGlyph.Copy -> Icons.Rounded.ContentCopy
    SgGlyph.Trash -> Icons.Rounded.DeleteOutline
    SgGlyph.Refresh -> Icons.Rounded.Refresh
    SgGlyph.Search -> Icons.Rounded.Search
    SgGlyph.Quote -> Icons.Rounded.FormatQuote
    SgGlyph.History -> Icons.Rounded.History
    SgGlyph.More -> Icons.Rounded.MoreVert
    SgGlyph.Stop -> Icons.Rounded.StopCircle
    SgGlyph.Price -> Icons.Rounded.PriceChange
    SgGlyph.Gesture -> Icons.Rounded.Gesture
    SgGlyph.Function -> Icons.Rounded.Functions
    SgGlyph.Edit -> Icons.Rounded.Edit
    SgGlyph.Close -> Icons.Rounded.Close
    SgGlyph.ArrowBack -> Icons.Rounded.ArrowBack
    SgGlyph.ArrowForward -> Icons.Rounded.ArrowForward
    SgGlyph.Anim -> Icons.Rounded.Animation
}

@Composable
fun SgGlyphIcon(
    glyph: SgGlyph,
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
    size: Dp = 24.dp,
    stroke: Dp = 1.4.dp
) {
    Icon(
        imageVector = glyph.vector(),
        contentDescription = null,
        tint = tint,
        modifier = modifier.size(size)
    )
}
