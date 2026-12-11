package ai.shuyan.studygo

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import ai.shuyan.studygo.data.AppPrefs
import ai.shuyan.studygo.data.provider.ProviderStore
import ai.shuyan.studygo.ui.theme.SgBoardPaletteId
import ai.shuyan.studygo.ui.theme.SgThemeId
import ai.shuyan.studygo.ui.theme.StudyGoTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val prefs = AppPrefs(applicationContext)
        val store = ProviderStore(applicationContext)

        setContent {
            var appThemeOrdinal by rememberSaveable {
                mutableIntStateOf(
                    SgThemeId.entries.indexOfFirst { it.name == prefs.appThemeId }.coerceAtLeast(0)
                )
            }
            var boardOrdinal by rememberSaveable {
                mutableIntStateOf(
                    SgBoardPaletteId.entries.indexOfFirst { it.name == prefs.boardPaletteId }.coerceAtLeast(0)
                )
            }
            var tab by rememberSaveable { mutableIntStateOf(TAB_ASK) }

            val appTheme = SgThemeId.entries[appThemeOrdinal]
            val boardPalette = SgBoardPaletteId.entries[boardOrdinal]

            StudyGoTheme(themeId = appTheme, boardPaletteId = boardPalette) {
                StudyGoApp(
                    appTheme = appTheme,
                    boardPalette = boardPalette,
                    prefs = prefs,
                    store = store,
                    selectedTab = tab,
                    onTabSelected = { tab = it },
                    onAppThemeSelected = {
                        prefs.appThemeId = it.name
                        appThemeOrdinal = it.ordinal
                    },
                    onBoardPaletteSelected = {
                        prefs.boardPaletteId = it.name
                        boardOrdinal = it.ordinal
                    }
                )
            }
        }
    }
}
