# StudyGo 交接文档（v1.0.0）

> 项目：**StudyGo** — AI 可视化教学 Android 应用
> 包名 `ai.shuyan.studygo` · 版本 **1.0.0** · minSdk 29 (Android 10) / targetSdk 37
> 工程目录：`<PROJECT_ROOT>` · SDK：`<ANDROID_SDK>` · 交付：`dist/StudyGo-1.0.0.apk`
> 最后更新：2026-12-11 22:58（1.0.0 打包会话）

---

## 0. 一句话现状

全链路可用、52 个 JVM 单测全绿、release 包 4.4MB 已产出：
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
.\gradlew.bat --no-daemon --console=plain testDebugUnitTest    # 52 个 JVM 单测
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
app/src/test/java/ai/shuyan/studygo/   52 个 JVM 单测（解析器/分块/布局/数据模型/Markdown/格式化）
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
| `formula` | NativeRenderers | 自写 LaTeX 子集解析（`\frac`、上下标、`\text`、希腊字母）→ 分式上下两层 |
| `plot` | PlotModel + NativePlot | mXparser 求值；4 种输入：`y=f(x)`、`x=cos(3t), y=sin(2t)`、`r=1+cos(theta)`、隐式 `x^2+y^2=4`（marching squares 200×200）。采样上限 401/641/721 点，`remember(payload)` 只算一次 |
| `mol` | NativeRenderers | SMILES → 30° 锯齿链 / 六元环；2D/3D 切换 + 拖动旋转 |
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
