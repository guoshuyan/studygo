package ai.shuyan.studygo

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import ai.shuyan.studygo.data.AppPrefs
import ai.shuyan.studygo.data.provider.ProviderStore
import ai.shuyan.studygo.ui.design.SgReduceMotionProvider
import ai.shuyan.studygo.ui.design.SgSplashOverlay
import ai.shuyan.studygo.ui.design.sgSystemReduceMotion
import ai.shuyan.studygo.ui.theme.SgBoardPaletteId
import ai.shuyan.studygo.ui.theme.SgThemeId
import ai.shuyan.studygo.ui.theme.StudyGoTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val prefs = AppPrefs(applicationContext)
        val store = ProviderStore(applicationContext)
        // 开屏只在首次完整启动时播长版，之后走 500ms 短版
        val uiPrefs = getSharedPreferences("sg_ui", android.content.Context.MODE_PRIVATE)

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
            var showSplash by rememberSaveable { mutableStateOf(true) }
            val replaySplash = remember { uiPrefs.getBoolean("splash_seen", false) }
            val reduceMotion = remember { sgSystemReduceMotion(applicationContext) }

            val appTheme = SgThemeId.entries[appThemeOrdinal]
            val boardPalette = SgBoardPaletteId.entries[boardOrdinal]

            StudyGoTheme(themeId = appTheme, boardPaletteId = boardPalette) {
                SgReduceMotionProvider(reduceMotion) {
                    // 主界面与开屏同帧组合：首帧就有内容，不会白屏
                    Box(modifier = Modifier.fillMaxSize()) {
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

                        if (showSplash) {
                            SgSplashOverlay(
                                paletteId = boardPalette,
                                replay = replaySplash,
                                onFinished = {
                                    uiPrefs.edit().putBoolean("splash_seen", true).apply()
                                    showSplash = false
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}
