package ai.shuyan.studygo

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import ai.shuyan.studygo.core.debug.DebugLog
import ai.shuyan.studygo.core.motion.SgMotion
import ai.shuyan.studygo.core.voice.VoiceHub
import ai.shuyan.studygo.data.AppPrefs
import ai.shuyan.studygo.data.lesson.DemoLessons
import ai.shuyan.studygo.data.lesson.LessonFactory
import ai.shuyan.studygo.data.lesson.LessonGenerator
import ai.shuyan.studygo.data.lesson.LessonPack
import ai.shuyan.studygo.data.mistake.MistakeRecord
import ai.shuyan.studygo.data.mistake.MistakeStore
import ai.shuyan.studygo.data.provider.ProviderStore
import ai.shuyan.studygo.data.qa.QaStore
import ai.shuyan.studygo.data.usage.UsageStore
import ai.shuyan.studygo.feature.board.BlackboardScreen
import ai.shuyan.studygo.feature.chat.ChatScreen
import ai.shuyan.studygo.feature.chat.ChatViewModel
import ai.shuyan.studygo.feature.debug.DebugSheet
import ai.shuyan.studygo.feature.debug.DebugSnapshot
import ai.shuyan.studygo.feature.debug.RenderLabSheet
import ai.shuyan.studygo.feature.history.QaHistoryScreen
import ai.shuyan.studygo.feature.lesson.LessonScreen
import ai.shuyan.studygo.feature.mistakes.MistakesScreen
import ai.shuyan.studygo.feature.profile.ProfileScreen
import ai.shuyan.studygo.feature.settings.ProvidersScreen
import ai.shuyan.studygo.feature.stats.StatsScreen
import ai.shuyan.studygo.ui.design.SgBackdropGlow
import ai.shuyan.studygo.ui.design.SgMotionPlus
import ai.shuyan.studygo.ui.design.SgOverlayPage
import ai.shuyan.studygo.ui.design.SgOverlayStack
import ai.shuyan.studygo.ui.design.sgBlockInput
import ai.shuyan.studygo.ui.design.sgReduceMotion
import ai.shuyan.studygo.ui.icon.SgGlyph
import ai.shuyan.studygo.ui.nav.SgBottomBar
import ai.shuyan.studygo.ui.nav.SgTab
import ai.shuyan.studygo.ui.theme.SgBoardPaletteId
import ai.shuyan.studygo.ui.theme.SgThemeId
import ai.shuyan.studygo.ui.toast.SgToastHost
import ai.shuyan.studygo.ui.toast.rememberSgToastState
import kotlinx.coroutines.launch

private val TABS = listOf(
    SgTab(label = "即时问答", glyph = SgGlyph.Chat),
    SgTab(label = "授课", glyph = SgGlyph.Play),
    SgTab(label = "错题本", glyph = SgGlyph.Book),
    SgTab(label = "我的", glyph = SgGlyph.Person)
)

const val TAB_ASK = 0
const val TAB_LESSON = 1
const val TAB_MISTAKES = 2
const val TAB_PROFILE = 3

@Composable
fun StudyGoApp(
    appTheme: SgThemeId,
    boardPalette: SgBoardPaletteId,
    prefs: AppPrefs,
    store: ProviderStore,
    selectedTab: Int,
    onTabSelected: (Int) -> Unit,
    onAppThemeSelected: (SgThemeId) -> Unit,
    onBoardPaletteSelected: (SgBoardPaletteId) -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val toastState = rememberSgToastState()
    val mistakeStore = remember { MistakeStore(context) }
    val mistakes by mistakeStore.items.collectAsState()
    val qaStore = remember { QaStore(context) }
    val boardQa by qaStore.items.collectAsState()
    val usageStore = remember { UsageStore(context) }
    val usageItems by usageStore.items.collectAsState()
    val chatViewModel: ChatViewModel = viewModel(factory = ChatViewModel.factory(prefs, store, context.applicationContext))
    val chatState by chatViewModel.state.collectAsState()
    val bundle by store.bundle.collectAsState()

    // 整页 overlay 栈（服务商 / 提问记录 / 用量统计）：底部 tab 页永远在组合里，
    // overlay 打开时被 scrim 盖住，滚动位置与输入内容都不会丢。
    var overlays by remember { mutableStateOf(emptyList<SgOverlayPage>()) }
    val reduceMotion = sgReduceMotion()
    val pushOverlay: (SgOverlayPage) -> Unit = { overlays = overlays + it }
    // 退层顺序：统计 / 提问记录 → 服务商（与 BackHandler 一致，服务商在开发者面板之前）
    val popOverlay: () -> Unit = {
        val order = listOf(SgOverlayPage.Stats, SgOverlayPage.QaHistory, SgOverlayPage.Providers)
        val hit = order.firstOrNull { it in overlays } ?: overlays.lastOrNull()
        if (hit != null) overlays = overlays.filterNot { it == hit }
    }
    var showDebug by remember { mutableStateOf(false) }
    var showRenderLab by remember { mutableStateOf(false) }
    var boardLessonId by remember { mutableStateOf<String?>(null) }
    var generatedPack by remember { mutableStateOf<LessonPack?>(null) }
    var generating by remember { mutableStateOf(false) }
    val appScope = rememberCoroutineScope()
    val voiceHub = remember { VoiceHub(context = context, store = store) }
    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose { voiceHub.release() }
    }
    var devMode by remember { mutableStateOf(prefs.devMode) }
    var nickname by remember { mutableStateOf(prefs.nickname) }
    var personaId by remember { mutableStateOf(prefs.personaId) }
    var personaVersion by remember { mutableStateOf(0) }
    val personas = remember(personaId, personaVersion) { prefs.personas() }

    LaunchedEffect(bundle) { chatViewModel.refreshConfig() }

    val providerLabel = bundle.activeProvider()?.let { provider ->
        provider.name + " · " + (bundle.activeModel()?.label ?: "无模型")
    } ?: "未配置"

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(scheme.surface, scheme.surfaceContainerLow)))
    ) {
        SgBackdropGlow()

        // 底页永远在组合里（滚动位置、输入内容不丢）；overlay 打开时整层吃掉手势，
        // 双保险：scrim 那层命中测试先到，这层再把手势消费掉，底下的列表既点不动也滑不动。
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(if (overlays.isEmpty()) Modifier else Modifier.sgBlockInput())
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                AnimatedContent(
                    targetState = selectedTab,
                    transitionSpec = {
                        if (reduceMotion) {
                            EnterTransition.None togetherWith ExitTransition.None
                        } else {
                            // 方向感知：往右切 = 新页从右侧小幅推入，往左切相反
                            val forward = targetState > initialState
                            val enter = fadeIn(tween(SgMotionPlus.PAGE_IN_MS)) +
                                slideInHorizontally(
                                    animationSpec = tween(SgMotionPlus.PAGE_IN_MS, easing = SgMotion.Enter)
                                ) { full ->
                                    if (forward) full / SgMotionPlus.TAB_SLIDE_DIVISOR
                                    else -full / SgMotionPlus.TAB_SLIDE_DIVISOR
                                }
                            val exit = fadeOut(tween(SgMotionPlus.EXIT_MS)) +
                                slideOutHorizontally(
                                    animationSpec = tween(SgMotionPlus.EXIT_MS, easing = SgMotion.Exit)
                                ) { full ->
                                    if (forward) -full / SgMotionPlus.TAB_SLIDE_DIVISOR
                                    else full / SgMotionPlus.TAB_SLIDE_DIVISOR
                                }
                            enter togetherWith exit
                        }
                    },
                    modifier = Modifier.weight(1f),
                    label = "tabContent"
                ) { tab ->
                    when (tab) {
                        TAB_ASK -> ChatScreen(
                            state = chatState,
                            onSend = chatViewModel::send,
                            onStop = chatViewModel::stop,
                            onDismissError = chatViewModel::dismissError,
                            onOpenSettings = { onTabSelected(TAB_PROFILE) },
                            onOpenProviders = { pushOverlay(SgOverlayPage.Providers) },
                            onNewSession = chatViewModel::newSession,
                            onSwitchSession = chatViewModel::switchSession,
                            onDeleteSession = chatViewModel::deleteSession,
                            onNotify = { toastState.show(it) }
                        )

                        TAB_LESSON -> LessonScreen(
                            onStartLesson = { id ->
                                generatedPack = null
                                boardLessonId = id
                            },
                            generating = generating,
                            onGenerateLesson = { topic ->
                                if (!chatState.ready) {
                                    toastState.show("先配好服务商和模型再备课")
                                } else {
                                    generating = true
                                    appScope.launch {
                                        LessonGenerator(store).generate(topic)
                                            .onSuccess { pack ->
                                                generatedPack = pack
                                                toastState.show("备课完成：" + pack.script.title)
                                            }
                                            .onFailure { error ->
                                                toastState.show(error.message ?: "备课失败")
                                            }
                                        generating = false
                                    }
                                }
                            },
                            onOpenMistakes = { onTabSelected(TAB_MISTAKES) },
                            onComingSoon = { toastState.show(it) }
                        )

                        TAB_MISTAKES -> MistakesScreen(
                            items = mistakes,
                            onRemove = { mistakeStore.remove(it) },
                            onClearAll = {
                                mistakeStore.clear()
                                toastState.show("错题本已清空")
                            },
                            onRetryLesson = { record ->
                                generatedPack = LessonFactory.fromMistake(record)
                                boardLessonId = "retry"
                                toastState.show("开始重练：" + record.lessonTitle)
                            },
                            onGoAsk = { onTabSelected(TAB_ASK) },
                            onComingSoon = { toastState.show(it) }
                        )

                        else -> ProfileScreen(
                            appTheme = appTheme,
                            boardPalette = boardPalette,
                            nickname = nickname,
                            personaId = personaId,
                            personas = personas,
                            providerLabel = providerLabel,
                            devMode = devMode,
                            onAppThemeSelected = onAppThemeSelected,
                            onBoardPaletteSelected = onBoardPaletteSelected,
                            onNicknameChanged = { value ->
                                prefs.nickname = value
                                nickname = value
                                toastState.show(if (value.isBlank()) "已清除昵称" else "称呼已更新")
                            },
                            onPersonaSelected = { value ->
                                prefs.personaId = value
                                personaId = value
                                chatViewModel.refreshConfig()
                                val name = prefs.personas().firstOrNull { it.id == value }?.name ?: value
                                toastState.show("人格： " + name)
                            },
                            onSavePersona = { persona ->
                                prefs.saveCustomPersona(persona)
                                personaVersion++
                                personaId = persona.id
                                prefs.personaId = persona.id
                                chatViewModel.refreshConfig()
                                toastState.show("已保存人格：" + persona.name)
                            },
                            onDeletePersona = { id ->
                                prefs.deleteCustomPersona(id)
                                personaVersion++
                                personaId = prefs.personaId
                                chatViewModel.refreshConfig()
                                toastState.show("已删除该人格")
                            },
                            onOpenProviders = { pushOverlay(SgOverlayPage.Providers) },
                            onToggleDevMode = {
                                prefs.devMode = !devMode
                                devMode = prefs.devMode
                                toastState.show(if (devMode) "开发者面板已开启" else "开发者面板已关闭")
                            },
                            onOpenDebug = { showDebug = true },
                            onOpenQaHistory = { pushOverlay(SgOverlayPage.QaHistory) },
                            qaCount = boardQa.size,
                            onOpenStats = { pushOverlay(SgOverlayPage.Stats) },
                            usageTotalTokens = usageItems.sumOf { it.totalTokens.toLong() }
                        )
                    }
                }

                val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
                SgBottomBar(
                    tabs = TABS,
                    selectedIndex = selectedTab,
                    onSelect = { tab ->
                        haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                        onTabSelected(tab)
                    }
                )
            }
        }

        // 整页 overlay：黑 32% scrim（拦截全部手势）+ 右侧推入的页面
        SgOverlayStack(
            top = overlays.lastOrNull(),
            reduceMotion = reduceMotion,
            modifier = Modifier.fillMaxSize()
        ) { page ->
            when (page) {
                SgOverlayPage.Providers -> ProvidersScreen(
                    store = store,
                    onBack = popOverlay,
                    onChanged = { chatViewModel.refreshConfig() },
                    onToast = { toastState.show(it) }
                )

                SgOverlayPage.QaHistory -> QaHistoryScreen(
                    qaStore = qaStore,
                    onBack = popOverlay
                )

                SgOverlayPage.Stats -> StatsScreen(
                    usageStore = usageStore,
                    onBack = popOverlay
                )
            }
        }

        SgToastHost(
            state = toastState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 152.dp)
        )
    }

    val activePack: LessonPack? = generatedPack
    if (activePack != null || boardLessonId != null) {
        val isChemistry = boardLessonId == "chemistry"
        BlackboardScreen(
            script = activePack?.script
                ?: if (isChemistry) DemoLessons.chemistry else DemoLessons.freeBody,
            practice = activePack?.practice
                ?: if (isChemistry) DemoLessons.chemistryPractice else DemoLessons.practice,
            qaStore = qaStore,
            store = store,
            prefs = prefs,
            onSpeak = { voiceHub.speak(it) },
            onStopSpeaking = { voiceHub.stop() },
            onWrongAnswer = { item ->
                mistakeStore.add(
                    MistakeRecord(
                        id = item.id + "-" + System.currentTimeMillis(),
                        lessonTitle = activePack?.script?.title
                            ?: if (isChemistry) DemoLessons.chemistry.title else DemoLessons.freeBody.title,
                        prompt = item.prompt,
                        explanation = item.explanation,
                        answer = item.answer
                    )
                )
                toastState.show("已收进错题本")
            },
            onExit = {
                voiceHub.stop()
                boardLessonId = null
                generatedPack = null
            },
            onFinished = { correct, total ->
                voiceHub.stop()
                boardLessonId = null
                toastState.show("下课：答对 " + correct + "/" + total + "，错题已记下")
            }
        )
    }

    // 返回键逐层退。整页 overlay 退层交给页面自带的 BackHandler（服务商页内部还有 detail 一层，
    // 这里抢会跳过它），所以本层的 enabled 在 overlay 打开时整体让位；顺序由此固定：
    // 统计/提问记录 → 服务商 → 开发者面板/渲染自检 → 子 tab → 退出应用。
    androidx.activity.compose.BackHandler(
        enabled = boardLessonId != null || generatedPack != null ||
            (overlays.isEmpty() && (showRenderLab || showDebug || selectedTab != TAB_ASK))
    ) {
        when {
            boardLessonId != null || generatedPack != null -> {
                voiceHub.stop()
                boardLessonId = null
                generatedPack = null
            }

            showRenderLab -> showRenderLab = false
            showDebug -> showDebug = false
            else -> onTabSelected(TAB_ASK)
        }
    }

    if (showRenderLab) {
        RenderLabSheet(onDismiss = { showRenderLab = false })
    }

    if (showDebug) {
        DebugSheet(
            snapshot = DebugSnapshot(
                model = chatState.providerName + " · " + chatState.modelName,
                baseUrl = bundle.activeProvider()?.baseUrl.orEmpty(),
                hasKey = bundle.activeProvider()?.hasKey == true,
                totalTokens = chatState.usage.totalTokens,
                messageCount = chatState.messages.size,
                streaming = chatState.streaming
            ),
            onClearLog = {
                DebugLog.clear()
                toastState.show("日志已清空")
            },
            onClearChat = {
                chatViewModel.clear()
                toastState.show("对话已清空")
            },
            onSimulateError = {
                chatViewModel.simulateError()
                showDebug = false
            },
            onVisualTest = { label ->
                DebugLog.log("LAB", "visual test request: " + label)
                showDebug = false
                showRenderLab = true
            },
            onDismiss = { showDebug = false }
        )
    }
}
