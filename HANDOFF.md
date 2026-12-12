# StudyGo 交接文档（v1.0.0）

> 项目：**StudyGo** — AI 可视化教学 Android 应用
> 包名 `ai.shuyan.studygo` · 版本 **1.0.4** · minSdk 29 (Android 10) / targetSdk 37
> 工程目录：`<PROJECT_ROOT>` · SDK：`<ANDROID_SDK>` · 交付：`dist/StudyGo-1.0.0.apk`
> 最后更新：2026-12-11（1.0.1：渲染层重做 + 板书复刻 aha-tutor）

---

## 0. 一句话现状

全链路可用、57 个 JVM 单测全绿、release 包约 4.4MB 已产出：
**聚合服务商 → 流式聊天（Markdown + 样式标签 + 多会话持久化 + Token 金额）→ AI 现场备课 → 全屏黑板（粉笔逐字/波浪线/手绘圈选/语音）→ 练习判分 → 错题入库 → 错题重练**，
学科渲染层全原生（公式、函数图含参数方程/极坐标/隐函数、分子式 2D/3D、受力图、真分层流程图、原生动画块）。
**WebView 已彻底移除**（代码与 assets 一并删除）。

---

## 1. 环境与构建

| 项 | 值 |
|---|---|
| JDK | 17（如 Zulu 17，设置 `JAVA_HOME` 指向它） |
| Android SDK | `<ANDROID_SDK>`（platforms android-37.0/37.2、build-tools 36/37） |
| Gradle / AGP / Kotlin | 9.6.0 / **9.4.0** / **2.4.20**（AGP 9 不写 `kotlin-android`，内置 Kotlin） |
| Compose BOM | **2026.09.00** |

```powershell
.\gradlew.bat --no-daemon --console=plain assembleDebug        # 调试包，看 logcat 标签 SgDebug
.\gradlew.bat --no-daemon --console=plain assembleRelease      # 正式包（R8+shrinkResources+debug 签名）≈4.4MB
.\gradlew.bat --no-daemon --console=plain testDebugUnitTest    # 57 个 JVM 单测
.\gradlew.bat --no-daemon --console=plain :app:compileDebugKotlin   # 只编译，排错最快（约 2min）
```

- 一次完整 release 构建约 6 分钟（`--no-daemon` 每次都要全量配置）。**并发跑多个 gradle 会抢构建目录**，多人改代码时统一由一人编译。
- release 用 debug keystore 签名，可直接侧载；正式分发需换签名。
- `app/proguard-rules.pro` 保留 kotlinx.serialization 与 mXparser 规则（WebView 的 `@JavascriptInterface` 规则已随 WebView 删除）。
- 本机**无模拟器/无真机**，只能出 APK 侧载；无法做 UI 自动化与截图。

---

## 2. 代码地图（40 Kotlin 文件 + 6 测试文件，单模块 :app）

```
app/src/main/java/ai/shuyan/studygo/
├─ MainActivity.kt / StudyGoApp.kt     入口 + 四 tab 外壳 + 分层 BackHandler
├─ core/
│  ├─ motion/SgMotion.kt               动效 token ★所有动画走这里
│  ├─ debug/DebugLog.kt                环形日志 300 条 + TTFT（logcat 标签 SgDebug）
│  ├─ voice/VoiceHub.kt, VoiceRecorder.kt   云端 TTS（/v1/tools/tts）+ 系统 TTS 兜底 + ASR 录音
│  ├─ prompt/SgPrompt.kt             ★系统提示词唯一出处（BASE / CHAT_FORMAT / BOARD_TEXT_RULES）
│  └─ render/SgBlockParser.kt          模型输出 → [Text | Block(kind,payload)]
├─ data/
│  ├─ AppPrefs.kt                      界面设置 + 自定义人格 + 价格覆盖 key
│  ├─ chat/ChatSessionStore.kt         ★会话持久化（20 会话 × 200 条，SharedPreferences+JSON）
│  ├─ provider/Providers.kt, ProviderStore.kt   服务商/模型 + 5 预设 + TTS/ASR 槽位
│  ├─ net/ChatClient.kt, ChatModels.kt, SpeechClient.kt, PriceTable.kt   ★SSE 客户端 / 价格表
│  ├─ lesson/BoardScript.kt, LessonGenerator.kt, LessonFactory.kt   板书数据 + AI 备课 + 错题重练
│  └─ mistake/MistakeStore.kt          错题本
├─ feature/
│  ├─ chat/ChatScreen.kt, ChatViewModel.kt, SgMarkdown.kt, SgSelectionToolbar.kt, SgFormat.kt
│  ├─ board/BlackboardScreen.kt        黑板：分布推进/逐字/RICH_TYPES 一次性出图/举手/判分
│  ├─ lesson/LessonScreen.kt, mistakes/MistakesScreen.kt, profile/ProfileScreen.kt
│  ├─ settings/ProvidersScreen.kt      RikkaHub 风格服务商页
│  └─ debug/DebugSheet.kt, RenderLabSheet.kt   开发者面板 + 渲染自检（6 块 + 板书动作）
└─ ui/
   ├─ theme/（4 套界面 + 4 套黑板配色）design/SgUi.kt  icon/SgGlyphIcon.kt  nav/SgBottomBar.kt
   ├─ toast/SgToast.kt  provider/ProviderLogo.kt
   └─ render/  ★渲染层：SgBlockView（唯一入口）、NativeRenderers、Formula、PlotModel、FlowGraph、SgAnimView
app/src/test/java/ai/shuyan/studygo/   57 个 JVM 单测（解析/分块/布局/分子模型/Markdown/格式化）
```

---

## 3. 功能对账（original_design ①~⑫）

| # | 要求 | 1.0.0 状态 |
|---|---|---|
| ① | 基础 AI 聊天 | ✅ 流式/停止/错误条/复制/多会话持久化 |
| ② | Material 3 + 动画 + 对话框 | ✅ 四 tab、卡片化、统一动效 token、并行 Toast、40ms 错位入场 |
| ③ | 插件系统（Shizuku/改原生界面） | ❌ 明确不做（用户决定） |
| ④ | 自定义 Activity / 运行 HTML | ❌ 明确不做；HTML 动画以**原生动画块**替代 |
| ⑤ | 渐进式工具下发 | 🟡 备课只让模型出结构化 JSON，渲染/判分本地做 |
| ⑥ | Skill 编辑器 / Tool 开关 | ❌ 不做（1.0.0 复确认） |
| ⑦-i | Markdown / Mermaid / Mindmap | ✅ **Markdown 富文本已做**（SgMarkdown）；Mermaid 为**真分层有向图**（拓扑分层+贝塞尔+条件边） |
| ⑦-ii | SMILES 2D/3D | ✅ 真角度链/环；3D 为绕 Y 轴正交投影（伪 3D） |
| ⑦-iii | 样式化文本 | ✅ 内联标签 `{c=#hex}{bg=#hex}{s=1.3}{b}{i}{u}`+ `{/}`，可嵌套，与 Markdown 同一遍扫描 |
| ⑦-iv | 图像/图形/HTML 动画 | ✅ 图片、图形、**原生动画块** `sg:anim`（parabola / shm / decompose） |
| ⑦-v | 板书效果 | ✅ 逐字 52ms + 标点停顿 + 粉笔光标；手写字体**未打包**（用衬线，用户决定） |
| ⑦-vi | 禁止 ASCII 画图 | ✅ 全部原生绘制 |
| ⑦-vii | 节奏 + 课中互动题 | ✅ 分段继续 + 段末选择题/数值题 |
| ⑦-viii | 交互式函数图 | ✅ 拖动/双指缩放/复位；显式 `y=f(x)`、**参数方程**、**极坐标**、**隐函数等值线** |
| ⑦-ix | 选中原文追问/复制/搜索 | ✅ 长按选中 → 自定义浮条三键（追问/复制/Bing 搜索），按钮带图标 |
| ⑦-x | TTS / STT 多服务商 | ✅ 云端+系统 TTS、ASR 上传；槽位可切 |
| ⑧ | 主题/错题本/历史/计费/图标 | ✅ 4+4 配色、错题本、**会话历史持久化**、**Token 金额估算**；图标仍用 Material Rounded（见 §10） |
| ⑨ | 全屏板书（下划线/波浪/圈选/高亮） | ✅ 标题/正文/公式/列表/高亮/下划线 + **波浪线** + **手绘圈选动画**（逐笔生长） |
| ⑩ | 语音 + 计费 + 按钮图标 | ✅ 全部按钮带图标；计费为本地价格表估算 |
| ⑪ | UI 参考 RikkaHub / 功能参考 AhaTutor | 🟡 服务商页按 RikkaHub 重写；AhaTutor 仅保留数据结构 |
| ⑫ | 语料/人格预设 | ✅ 5 内置 + 自定义增删改 |

---

## 4. 渲染层（接手必读）

**全部原生 Canvas/Compose，禁止回 WebView。**

| kind | 实现文件 | 要点 |
|---|---|---|
| `formula` | **TexParser.kt** | 自写 LaTeX 子集：`\frac/\dfrac`、**嵌套上下标**、`\text{中文}`（文本模式，不再吐字面量）、`\overline/\vec/\mathbf/\mathrm/\left(\right)/\pm`；认不出的命令丢命令名留参数 |
| `plot` | **PlotModel + PlotView.kt** | 4 种输入同上。**自适应视窗**（p3/p97 截断 + 10% padding + 0 吸附 + 时间轴 xMin=0）+ **轴标签跟随表达式**（`v = 2t+1` → v-t 图）；曲线唯一出路是 `clipRect`，不越框；拖动/缩放后复位回自适应 |
| `mol` | **MoleculeModel + MoleculeView.kt** | SMILES 解析（分支/环闭合/芳香/`[Na+]`电荷/隐式氢）→ 2D 骨架式（键线两端收短、双三键、芳香内侧线）+ 3D 球棍（弹簧松弛、深度排序、**yaw+pitch 双轴拖动**）；**CPK 元素配色** + 元素字色由底色对比度自动选（修掉黑板「白圆白字」） |
| `fbd` | NativeRenderers | 斜面几何 + 法线方向 N/G/f |
| `mermaid`/`flow`/`mindmap` | FlowGraph | 解析 `A[标签] --> B[标签]`（含 `-->|标注|`、`graph TD/LR`、缩进树）→ DFS 剪回边 + 最长路径分层 + 贝塞尔+箭头；有环不崩；旧写法仍按竖排链 |
| `anim` | SgAnimView | 3 模板：parabola 平抛 / shm 简谐振动 / decompose 斜面力分解；周期 = `SgMotion.BREATH * 3` |

**接入点**：`SgBlockParser.parse()` → `SgSegment.Text/Block` → 聊天用 `SgBlockView`，黑板用 `BoardOpView`。
**黑板 RICH_TYPES**：`formula/mol/plot/fbd/mermaid/flow/anim` 一次性出图（跳 360ms 给满字数）；其余文字类走逐字时间轴；`wave/circle` 必须逐字（靠 `typeProgress` 生长）。

### 血泪教训（保留）

- 曾用 `WebView + KaTeX/mermaid/smiles-drawer/function-plot`：JS 全部执行成功、WebView 只画背景色、内容从不合成。试过 `file://`、`WebViewAssetLoader`、透明/硬件层、主线程 post、显式高度 —— 全无效。**assets 与 WebView 代码已在 1.0.0 删除，别再捡回来。**
- mXparser 实测行为：`x^(1/3)` @ -8 = **-2（实根）**，不是 NaN；`sqrt(-1)`/`ln(-1)` 才是 NaN。单测里已固定该行为，别当 bug 改。
- `SgBlockParser` 的 `$` 必须转义（正则里 `$` 是行尾锚点）。1.0.0 修过一次：此前 `$$…$$` 行间公式**从未真正生效**（只有 `sg:formula` 围栏能用）。
- 区间互斥已做：`$$…$$` 落在 `sg:xxx` 围栏内部时归围栏 payload 所有，不再单独成块（1.0.0 修）。
- 仍存的小瑕疵：`$$…$$` 写在**普通**（非 `sg:`）代码围栏里，仍会被切成独立 formula 块、把代码块劈断。`fenceRegex` 只保护 sg 围栏；要堵住需让普通围栏也参与保护区间。

---

## 5. 已知问题（按优先级，均有出处）

1. **伪 3D 分子**：只绕 Y 轴旋转，无真实构象（离线构象生成很难）。
2. **隐函数首帧开销**：200×200 网格 × 2 次求值 ≈ 8 万次 calculate，首次约 0.1–0.5s（remember 内一次）；若低端机卡，降到 120 网格或挪 `produceState`。
3. **板书手写字体**：仍用 `FontFamily.Serif`（用户决定不打包中文字体子集）。
4. **形态化提示词**：备课提示词只放开 `anim`，没放开 `mermaid/flow`，模型不会主动出流程图（要放开加一行规则）。
5. **课中动画时间轴**：`anim` 是自驱动循环，切段重建会从头播（不随 TTS 推进）。
6. **浮条位置**：选中浮条排在气泡内文本下方（不贴选区），因为 `SelectionManager` 给的是 window 坐标，贴选区要写 `PopupPositionProvider`。
7. **剪贴板时序**：追问/搜索靠「复制后轮询剪贴板变化」拿选中文本（Compose 复制走协程），会顺带覆盖剪贴板。
8. **会话落盘节流**：流式期间每 200 字或 600ms 落一次盘，进程被强杀可能丢最后 <600ms 的内容。
9. **图片上限**：≤4 张、单张 ≤8MB（发送前降采样 1280/JPEG85）。
10. **R8**：新增反射/序列化类记得补 keep（当前规则覆盖 `ai.shuyan.studygo.**` 的 serializer()）。
11. **ProviderLogo** 依赖 `https://<host>/apple-touch-icon.png`，拿不到就退化成首字母。

---

## 6. 关键约定（别破坏）

- **动效**：曲线/时长只从 `SgMotion` 取；入场用 `SgEnter` 的 40ms 错位；按压 `SgMotion.settle()`。
- **配色**：界面 `MaterialTheme.colorScheme.*`；黑板只用 `LocalBoardColors.current`；两套主题互相独立（`appThemeId` / `boardPaletteId`）。
- **图标**：所有按钮必须带图标，一律 `SgGlyphIcon(SgGlyph.X)`；语义枚举与映射集中在 `ui/icon/SgGlyphIcon.kt`（新增图标只改这一处）。
- **无人信息**：公开仓库 → 不写密钥、本机路径、作者信息。已 grep 验证。
- **教学范围**：只用高一已学（受力分析、牛顿定律、运动学），**禁止**动量/动能定理/能量守恒。
- **单测**：`testOptions.unitTests.isReturnDefaultValues = true` 已开（Paint/Log 走桩），新增纯逻辑优先补 JUnit 用例。
- **提示词**：一律从 `core/prompt/SgPrompt.kt` 取（BASE 是共同底线，CHAT_FORMAT / BOARD_TEXT_RULES 各管一条链路）。**不要**在业务文件里复制格式约定，否则聊天与板书会分叉。
- **AI 返回格式**：提示词端约定 + `SgFormat.normalizeForDisplay` 本地兜底，两层都要过；新增文本入口记得走 `markdownAnnotated`（内部已调 normalizer）。

---

## 7. 待办（1.0.0 之后，按 ROI）

1. 真 3D 构象 / 更丰富动画模板（电磁、光学）
2. 板书手写字体子集（3500 常用字，+3~5MB）
3. 对话导出/导入；多设备同步（目前刻意不做后端）
4. 浮条贴选区（`PopupPositionProvider`）+ 行内公式 `$...$` 渲染
5. 备课提示词放开 `mermaid/flow`，让模型自主出图
6. 价格表 UI 可编辑（现在只能写 `price_override_<providerId>_<modelId>` 覆盖）

### 已评估、明确不做（有证据，别重开）

- **换 `material-icons-extended` 省体积**：抽出 release `classes.dex` 查字符串表，未引用的图标类（`AirplanemodeActive`/`WifiFind`/`Abc`）**已被 R8 剔除**，在用的（`PlayArrow`/`Tune`）保留 → 换库零收益。
- **HugeIcons**：需额外 jitpack 依赖，语义已由 `SgGlyph` 抽象隔离，不做（用户决定）。
- **Skill 编辑器/Tool 开关（⑥）、插件系统（③④）**：用户明确不做。

---

## 8. 交付物

- 源码：`<PROJECT_ROOT>`（`app/` 单模块 + `app/src/test`）
- APK：`dist/StudyGo-1.0.0.apk`（release，≈4.4MB）；GitHub 上走 Releases 附件，不进 git
- 项目介绍：`README.md`（GitHub 用）
- 设计原稿：`original_design/1-4.jpg`（手写需求稿，已入库）
- 设计参考：RikkaHub（开源 Android LLM 客户端，UI 与设置页布局参考）

---

## 9. 1.0.0 会话改动清单

聊天：Markdown 富文本（新 `SgMarkdown.kt`）、样式标签协议、会话持久化+多会话（新 `ChatSessionStore.kt`）、Token 金额（新 `PriceTable.kt` + `AppPrefs.priceOverride`）、选中浮条（新 `SgSelectionToolbar.kt`，自定义 `LocalTextToolbar`）、图片上限、`stop()` 语义（`stopped/finished`）。
板书：`wave` 波浪线 + `circle` 手绘圈选（逐笔生长）、`anim/mermaid/flow` 接入 `RICH_TYPES`、备课提示词与 demo 更新、删掉不可达的重复 `TYPE_FORMULA` 分支。
渲染：真分层流程图（新 `FlowGraph.kt`）、`plot` 参数方程/极坐标/隐函数（新 `PlotModel.kt`）、原生动画块（新 `SgAnimView.kt`）、删 `LegacyFormula`/`Expression`/WebView 分支/`BlockSnapshotCache`/`assets/web`(5.4MB)/`androidx.webkit` 依赖。
工程：版本 1.0.0（versionCode 10）、52 个 JVM 单测（新 `app/src/test`）、`testOptions.unitTests.isReturnDefaultValues`、README。
提示词与格式化：新增 `core/prompt/SgPrompt.kt`（BASE / CHAT_FORMAT / BOARD_TEXT_RULES，聊天与备课共用的唯一出处）+ `feature/chat/SgFormat.kt`（`normalizeForDisplay` 本地兜底），`ChatViewModel.systemPrompt` 与 `LessonGenerator.SYSTEM_PROMPT` 都改为从 SgPrompt 取。

---

## 10. 验收清单（装 APK 后 10 步）

| # | 操作 | 期望 |
|---|---|---|
| 1 | 冷启动 → 来回切 4 tab | 卡片 40ms 错位入场；返回键逐层退 |
| 2 | 我的 → 服务商 → 加 DeepSeek → 填 Key → 加模型 | 列表出现服务商（favicon 或首字母） |
| 3 | 即时问答发「1+1」，再发一段带 `**粗体**`/`# 标题` 的题 | 流式吐字；标题/粗体/列表成排版；右上 token 带 `≈￥` |
| 4 | 让它讲带 `$$…$$` 的题 | **行间公式现在真的会渲染**（1.0.0 修复点） |
| 5 | 长按选中回答片段 | 气泡内出现「追问/复制/搜索」浮条；追问把引用填进输入框 |
| 6 | 切会话/新建/删除，杀进程重开 | 消息与会话都还在 |
| 7 | 授课 → 物理 demo → 一路继续 | 粉笔逐字/光标；公式、受力图、波浪线、圈选依次出现 |
| 8 | 开发者面板 → 可视化自检 | 六块（公式/分子式/函数图/受力图/真流程图/动画块）+ 板书动作预览；函数图可拖可缩，分子式可切 3D |
| 9 | 练习故意答错 → 错题本 → 重练 | Toast 收进错题本；重练进黑板（本地 3 段） |
| 10 | 黑板「举手」→ 重讲本段 | 进度清零重写 |

**排障**：开发者面板看 `RENDER`/`FORMULA`/`CHAT` 日志；`adb logcat -s SgDebug`。

---

## 11. 数据模型速查

```kotlin
BoardScript(title, steps: List<BoardStep>)
BoardStep(id, say, ops: List<BoardOp>)
BoardOp(id, t, text)   // t: title/h/p/formula/highlight/underline/bullet/wave/circle/mol/plot/fbd/mermaid/flow/anim
PracticeSet(lessonId, items: List<PracticeItem>)
PracticeItem(id, kind:"choice"|"number", prompt, explanation, hints, options, answer, tolerance, difficulty)
ProviderConfig(id, name, baseUrl, apiKey, chatPath, protocol, models, enabled)
ModelSpec(id, displayName, kind:"chat"|"vision"|"tts"|"asr")
Persona(id, name, description, prompt, builtIn)
MistakeRecord(id, lessonTitle, prompt, explanation, answer, subject, at)
ChatSession(id, title, createdAt, updatedAt, messages: List<StoredMessage>)
StoredMessage(role, content, images)
Price(inputPerK, outputPerK)
```

---

## 12. 外部接口（已实测）

| 用途 | 端点 | 备注 |
|---|---|---|
| 对话 | `POST {base}/chat/completions` | OpenAI 兼容，`stream:true` + `stream_options.include_usage:true` |
| TTS | `POST {base}/v1/tools/tts` | body `{text, voice_id:"stella"|"tide", format:"wav", filter_markdown:true}` → 音频二进制 |
| ASR | `POST {base}/v1/tools/asr` | multipart `file`（16bit PCM WAV 或 Ogg Opus）→ `{request_id,text,duration_ms}` |

DeepSeek 文档：https://api-docs.deepseek.com/zh-cn/api/
## 13. 1.0.1 变更（渲染层重做 + 板书复刻）

### 新增/重排的文件

| 文件 | 职责 |
|---|---|
| `ui/render/TexParser.kt` | 公式解析与绘制（`Fx` 节点树 + `NativeFormula`），491 行 |
| `ui/render/PlotView.kt` | 函数图绘制（`NativePlot`）：自适应视窗 + clipRect 裁剪 + 轴名 |
| `ui/render/MoleculeModel.kt` | SMILES 解析 / 2D 布局 / 3D 松弛 / 投影（纯 Kotlin，可单测） |
| `ui/render/MoleculeView.kt` | 2D 骨架式 + 3D 球棍（CPK 配色、按对比度选字色） |
| `feature/board/BoardTiming.kt` | 板书节奏与位置状态机（StepClock / revealOf / splitSentences） |
| `feature/board/BoardInk.kt` | 板书绘制（BoardOpView / 半高荧光笔 / 圈画笔画 / 光标 / 字幕） |

`ui/render/NativeRenderers.kt` 现在只剩 `NativeForceDiagram`（108 行，与 1.0.0 逐字节一致，`git diff` 只有删除）。

### 设计基准：dsh-aha-tutor（BaronCyrus/dsh-aha-tutor，MIT）

只作只读参考（本地 %TEMP%\aha-tutor，不入库），复刻行为与视觉参数，代码全部 Kotlin 重写：

| 行为 | 出处 | 我们的落点 |
|---|---|---|
| 每字 55ms；整段按旁白缩放 0.85（限 0.35~1.6）；预算夹 [450,7000] | core/board-script.js:347-439 | BoardTiming.kt |
| mark 类固定预算：underline 260 / highlight 300 / wave 520 / circle 600 | core/board-script.js:370 | BoardTiming.strokeMs |
| 荧光笔只压**行高 60%~92%**、左右各溢 3dp、alpha 0.62(浅)/0.45(深) | ui/styles.js:433-451 | BoardInk.kt |
| **先写完再落笔**：atMs 小于 writeMs 时笔画进度恒为 0 | ui/board/player.js:138-159 | BoardTiming.revealOf |
| 位置状态机 (step, op, 进度)，帧驱动而非逐字协程 | ui/board/Board.jsx:17-24 | BlackboardScreen（withFrameNanos） |
| **整板连续书写**：所有 op 平铺，位置之后的 op 不进列表；上一步=回退位置 | ui/board/camera.js:33-39 | BlackboardScreen（LazyColumn + followWriting） |
| 旁白不写板面，作为板下字幕 | ui/Classroom.jsx:561 | BlackboardScreen 字幕行 |

### 刻意偏离 aha-tutor（有理由）

1. 保留显式「继续」推进（VoiceHub.speak 没有逐句回调，自动进段会和真实语音脱钩）
2. 图类 op 用 260ms 淡入而不是逐笔生长（原生渲染器不提供笔迹）
3. 练习卡接在板尾同一块黑板里，不替换整块板
4. 未复刻 svg/chart/table/code/col/page 等没有渲染器或与「不分页」冲突的类型

### 1.0.1 遗留

- 分子 3D 是「2D 起点 + 弹簧松弛」的像立体模型，非真实构象（稠环已被 1.0.3 的环系布局修掉，见 §15）
- 行内公式仍按纯文本（只有行间公式与 sg: 围栏是渲染块）
- \left( \right) 只摆符号不缩放；\sqrt[3]{} 的根指数不排；\mathbf 下标不继承粗体
- 荧光笔未做 aha 的「整块扫过」动画（data-now），等真机配色验证后再定
- 板书节奏参数（55ms/字、缩放 0.85）只做过数学核对，真机观感可能要微调 —— 改 BoardTiming.kt 顶部常量即可


---

## 14. 1.0.2 变更（滚动 bug + 举手提问 + 提问记录）

### 修的 bug：板书每段开始就「跳回顶部」

- 根因两处：① `followWriting` 里 `alignTop = position.op == 0` —— 每段开头（老师开口那一刻）都会把当前行强行对齐到顶边，等于整块板子被拽上去；② 目标行在视野**上方**时也会无条件 `animateScrollToItem(index)`，直接跳走。
- 现在：只有**主动跳段 / 重讲这一段 / 上一步**才置 `seekAlign = true` 并对齐到顶；正常书写只允许「掉出下沿 → 最小距离下滚」，永不主动上滚。

### 举手提问（不只是重讲）

| 文件 | 职责 |
|---|---|
| `feature/board/BoardTutor.kt`（新） | 带课堂语境的一次问答：`ask(store, persona, lessonTitle, stepIndex, stepSay, question, onDelta)`，返回 `Reply(text, ok)`；提示词 = `SgPrompt.BASE` + 人格 + 「你正讲到第 N 段…他举手提问」那一段 |
| `feature/board/BlackboardScreen.kt` | 举手面板加输入框 + 发送 + 流式回答卡；暂停/恢复时间轴 |
| `data/qa/QaStore.kt`（新） | 提问记录持久化（SharedPreferences + JSON，最多 300 条） |

- **节奏控制**：时间轴从 `frame - startedAt` 改成**累加式** `elapsed += frame - lastFrame`，只在 `!paused` 时累加 → 开面板/等回答期间 `position` 完全冻结，答完「继续讲」从冻住处接着写，不丢时间、不回段首。
- 落库字段：`lessonTitle / stepIndex / stepSay（当时的讲课语境）/ question / answer / at`，成功失败都记一条（失败时 answer 是错误文案）。

### 提问记录页

- `feature/history/QaHistoryScreen.kt`（新，420 行）：倒序列表 + 按课程胶囊筛选 + 回答折叠展开（默认 6 行）+ 单条删除（二次确认）+ 清空 + 空态。
- 入口：`ProfileScreen` 的「学习记录 / 提问记录」行（显示条数）；路由在 `StudyGoApp`（`showQaHistory` 覆盖层 + BackHandler 逐层退）。

### 1.0.2 遗留

- 回答卡是纯文本渲染，回答里的 `$$...$$` 会按原文露出（没接公式渲染器）
- `VoiceHub` 没有暂停接口：打开举手面板时当前那句旁白会继续念完
- 每次提问新建一个 `ChatClient`（一次性 TLS 握手，问答场景可接受）
- 提问提示词暂时放在 `BoardTutor.prompt()`，没进 `SgPrompt.kt`


---

## 15. 1.0.3 变更（富文本跨块 / 公式横滑 / 2D 结构式 / 用量统计）

### 修的两个观感 bug

| 现象 | 根因 | 修法 |
|---|---|---|
| 聊天里吐出 `{c=#e53935}` / `{/}` 字面量 | `SgBlockParser` 先把消息切成「文本 + 块」，样式标签因此被切开：开标签在块前文本的末尾（未闭合→原样显示）、闭标签在块后文本的开头（孤儿） | `SgMarkdown`：段末未闭合的合法标签**自动闭合到行尾**、孤儿 `{/}` 丢弃、只剩标签的行整行丢掉、畸形标签仍原样；新增 `pendingColorAtEnd()` 把「段末未闭合的颜色」传给 ChatScreen，**后面的渲染块用这个颜色**（截图里那段的公式现在也是红的） |
| 长公式在中间折成两行 | `NativeFormula` 外层在有限宽约束下自己换行 | 外层改 `BoxWithConstraints` + `Row(horizontalScroll)`：Row 拿到无限宽约束 → 内部 `Text` 永不折行，短公式撑满视口居中、超宽整行横滑；`LaunchedEffect(latex)` 回到起点防串位 |

顺带：`PriceTable` 增加「只按模型名兜底匹配」——自己新建的服务商（providerId 不是预设 id）也能显示 `≈￥`。

### 分子式 2D 结构式重做（`ui/render/MoleculeModel.kt` / `MoleculeView.kt`）

- 环识别换成 **SSSR 近似**（每条键求「去掉它后两端最短路」再 GF(2) 消元取独立基），环系用并查归并（稠环共享键、螺环共享顶点）
- 布局：环沿**共享边**镜像摆放（边长恒 1.0、两侧角度对称）；桥环用**圆弧**解（`placeBridgeArc`）；取代基沿背离邻居的角平分线往外长（不再被塞进环心）
- 自检 `countBondCrossings()`：雌二醇 `CC12CCC3C(C1CCC20)CCC4=CC(=CC=C34)O`、苯、萘、环己烷、螺环等 19 个分子 crossings = 0；只有在精确层仍有交叉时才退化到弹簧松弛，且**只有确实减少交叉才采用**
- 共享键只画一条、芳香内侧线朝环心内缩；缩放按标签半径留白、两轴同时拟合

### 用量统计页（`data/usage/UsageStore.kt` + `feature/stats/StatsScreen.kt`）

照 `Z:\rikkahub-new`（只读）的 `ui/pages/stats/StatsPage.kt` + `StatsVM.kt` + `UsageRecordEntity/DAO` 复刻，**图表全部 Canvas 手绘**（RikkaHub 也没用图表库）：

- 总数网格（请求数 / 总 tokens / 输入 / 输出）、时间范围 7 天 / 30 天 / 全部
- 柱状趋势（3 条参考线 + niceCeil 刻度 + 柱顶圆角 + 点柱读数 + 生长动画）
- 模型排行（按第一名归一 + 占比 + Top 8 其余合并）
- 请求热力图（53 周 × 7 天、四分位 alpha、可横滑、初始贴最新一周）+ 金额估算
- 依赖替换：HugeIcons → `SgGlyphIcon`、CustomColors → `MaterialTheme`、Koin/Room → 手写单例 + SharedPreferences
- 记账点：`ChatViewModel` 在 Done / Failed / stop 三处落一条流水（最多 5000 条）

### 1.0.3 遗留

- 桥环（如 `C1CC2CCC1CC2` 双环[2.2.2]）平面内无解，会退化到弹簧松弛：crossings=0 但键长 0.9996~1.0010、最近原子距 0.665
- `MAX_RING=16` 以上的大环按链处理（不摆环）
- 举手提问消耗的 tokens **没进**用量统计（`BoardTutor` 未接 `UsageStore`）
- 统计页金额只用内置价，没读 `AppPrefs` 的 `price_override`
- 「全部」范围按月分桶（一年 365 根柱会细成线）


---

## 16. 1.0.4 变更（字体 / 分子式观感 / 超链接 / 人设 / 开屏与整页）

### 字体分工（`ui/theme/SgFonts.kt` — 单一出处）

| 成员 | 族 | 降级 |
|---|---|---|
| `SgFonts.ui` | 系统中文 SansSerif | — |
| `SgFonts.board(context)` | `res/font/sg_board_handwriting.ttf`（**Ma Shan Zheng 毛笔楷，OFL-1.1，5.59MB / 6763 CJK**） | 名探针失败 → `Serif`（不崩） |
| `SgFonts.math` | Serif | — |
| `SgFonts.mathText` | = ui（公式里的中文不用数学斜体，避免合成假斜体） | — |
| `SgFonts.mono` | Monospace | — |

- 许可写进新建的 `THIRD_PARTY_NOTICES.md`；换字体=覆盖同名 ttf，零代码改动。
- 排版：中文行高抬到 1.55~1.63、大字标题 `letterSpacing -0.2sp`；板书标题 28/45、小标题 23/37、正文 19/30、图注 15/24（字号层级不变，family 换手写体）；公式分子/分母各加 2dp 留白，分数线不再压中文勾撇。
- `chalkStyle` 改成 `@Composable`（要读 `LocalSgBoardFont`），13 个调用点已核对都在 composable 参数位。

### 分子式观感（`ui/render/MoleculeView.kt`）

- **删掉底部的 SMILES 源文本**（仅解析失败时回显原文，否则空白）
- 键线 1.7dp 浅底 / 2.2dp 深底、端点圆头；双键 = 轴线 + 内线（偏移 0.135 键长、长度 78%）；芳香内侧线偏移 0.155 键长、长度 66%；三键 ±0.115、92%
- 碳不标 C、圆点直径 0.16 键长；**氢默认不画**；杂原子标签半径按字数自适应、键端留白 = 标签半径 + 1dp；边距固定 12dp + 最大标签半径；最大放大 1.6×；电荷符号改键色（原来白字落白底看不见）

### 超链接（`feature/chat/SgMarkdown.kt` / `ChatScreen.kt`）

- `LinkAnnotation.Url + AnnotatedString.Builder.addLink`（非废弃的 ClickableText），支持 `[文字](https://…)` 与裸 URL；只认 http/https
- **代码块 / 行内代码里的 URL 结构性不会变链接**（那两条路径不经过行内扫描）
- 点击走 `Intent.ACTION_VIEW`，无浏览器时应用内 toast（不 Crash）；修掉一处 `appendLink ↔ appendInline` 无限递归（无 listener 时）

### 人设与关于

- 5 个内置人设 prompt 重写为 150~300 字五段式（苏格拉底/耐心/严厉/大白话/大肥鱼），性格差异明显，硬边界（高一范围、禁动量动能定理能量守恒、$$…$$、禁 ASCII 画图）逐条重申
- **内置预设可编辑**：`persona_override_<id>` 覆盖层 + `resetBuiltInPersona(id)`；UI 每行有铅笔按钮、"已改"标记、"恢复默认"（仅内置且有改动时可用）、实时字数提示
- 关于页版本号从硬编码 "0.1 Beta" 改为 `BuildConfig.VERSION_NAME + " (" + VERSION_CODE + ")"`

### 开屏与整页 overlay（`ui/design/SgOverlay.kt` / `SgSplash.kt` / `SgMotionPlus.kt`）

- 提问记录 / 用量统计 / 服务商统一走 **overlay 栈**：不透明页底 + 32% scrim + 右侧滑入 260ms / 退出 200ms；「底层不可滚」靠两道独立机制（scrim 命中拦截 + `PointerEventPass.Initial` 消费所有触点），底页保留组合所以滚动位置与草稿不丢
- 开屏：粉笔逐字 Logo（40ms/字）+ 副标题、停留 450ms 后淡出；**首启 1130ms、二启 500ms**，首帧不白屏，`ANIMATOR_DURATION_SCALE==0` 直接呈现
- tab 切换方向感知（左/右滑 1/10 宽，260ms 进 / 200ms 退）；`SgEnter` 按规范重写（自身高度 1/12 + spring(0.75, 380) + 180ms + 40ms stagger）
- 新增 `SgMotionPlus` 常量（scrim/开屏/位移除数等），业务文件里没有散落魔法数字

### 1.0.4 遗留

- APK 因手写体从 4.5MB 涨到约 10MB（要瘦身就子集化同名 ttf，命令写在 THIRD_PARTY_NOTICES.md）
- Ma Shan Zheng 是毛笔楷，板书 19sp 正文可读性弱于楷体/文楷；嫌花可覆盖同名 ttf（建议 LXGW WenKai 子集）
- 仍写死族名、未接 `SgFonts` 的地方：`SgMarkdown.kt:47`、`SgBlockView.kt:93`、`FlowGraph.kt:344`、`MoleculeView.kt:112`、`DebugSheet.kt:166/205`、`SgSplash.kt:136`
- 开发者面板 / 渲染自检仍是 `ModalBottomSheet`，没并进整页栈
- 裸 URL 里的中文路径只认到 host（避免把紧跟的中文正文吞进链接）

