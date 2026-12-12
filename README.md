# StudyGo

> AI 可视化教学 Android 应用 —— 让模型「现场备课」，在一块会写字的黑板上把高中知识讲给你听。

StudyGo 是一个本地优先（local-first）的 AI 学习客户端：接上任意 OpenAI 兼容服务商，聊天问答之外还能让 AI 现场生成一节**板书课**，用粉笔逐字写到全屏黑板上，边写边讲（TTS），课中出题、判分，答错自动进错题本，之后一键重练。

学科内容**不用 WebView，全部原生 Canvas / Compose 绘制**：公式、函数图、分子结构、受力图、流程图、动画演示。

- 包名 `ai.shuyan.studygo` · 版本 `1.0.4` · minSdk 29（Android 10）· targetSdk 37
- 单模块 :app · Kotlin 2.4.20 · Jetpack Compose（BOM 2026.09.00）· AGP 9.4.0

---

## 功能

### 聊天

| 能力 | 说明 |
|---|---|
| 流式对话 | OpenAI 兼容 `/chat/completions` + SSE，逐字吐出、随时停止、错误条中文提示 |
| Markdown 富文本 | 标题 / 粗体 / 斜体 / 行内代码 / 列表 / 引用 / 代码块，模型输出即排版 |
| 样式化文本 | 模型可用轻量标签强调重点：`{c=#e53935}红字{/}`、`{bg=#fff59d}高亮{/}`、`{s=1.3}大字{/}`、`{b}/{i}/{u}`，可嵌套；**标签可以跨公式块生效**（段末未闭合自动闭合、颜色会传给后面的渲染块，不会再吐出大括号） |
| 选中追问 | 长按选中回答片段 → 浮条三键：**追问**（引用进输入框）/ **复制** / **浏览器搜索** |
| 多会话 | 会话本地持久化，可新建 / 切换 / 删除，杀进程不丢 |
| 多模态 | 最多 4 张图、单张 8MB（发送前自动降采样到 1280 / JPEG 85） |
| Token 计量 | 按服务商/模型价格表估算金额：`本次 1,234 tokens ≈ ￥0.0123`；**独立「用量统计」页**（参考 RikkaHub）：柱状趋势 / 模型排行 / 53 周请求热力图 / 按服务商拆分，全部 Canvas 手绘 |
| 语音 | 云端 TTS（`/v1/tools/tts`）优先、系统 TTS 兜底；录音上传 ASR 转文字 |

### AI 输出格式：约定在提示词，兜底在本地

排版不靠"祈祷模型听话"，而是两头都管：

| 端 | 位置 | 做什么 |
|---|---|---|
| 提示词 | `core/prompt/SgPrompt.kt` | `BASE`（身份 / 高一教学范围 / 语气 / 禁止 ASCII 画图·表格·HTML）+ `CHAT_FORMAT`（Markdown 细则、`$$` 行间公式、`{c=}` 样式标签、`sg:` 围栏块用法与参数示例）+ `BOARD_TEXT_RULES`（板书逐字写字规则）。**聊天 = BASE + 人格 + CHAT_FORMAT；AI 备课 = BASE + BOARD_TEXT_RULES + JSON schema** —— 两条链路各取所需，共同底线只有一份 |
| 本地兜底 | `feature/chat/SgFormat.kt` | `normalizeForDisplay()`：CRLF 归一、多空行压成段间一行、`· • ▪ ●` → `- `、`1、/2）/(3)/１.` → `1. `；**代码围栏内部逐字节保留**，已经正确的 Markdown 一律不动 |

也就是说：模型按格式写 → 直接渲染；模型写歪了 → 本地先归一化再渲染，排版不会塌。

### 授课黑板

- **AI 现场备课**：模型只输出结构化 `BoardScript` JSON（不输出图形），板书渲染、判分全在本地做 —— 渐进式下发省 token
- **粉笔书写**：逐字 52ms / 字、标点停顿、粉笔光标，可跳过书写、上一步、举手重讲本段
- **板书动作**：标题 / 正文 / 要点 / 公式 / 高亮块 / 下划线 / **波浪线** / **手绘圈选**（路径逐笔生长）
- **板书版式对齐 dsh-aha-tutor**：荧光笔只压文字**下半截**（行高 60%~92%、半透明）、**先把这句话写完再落笔圈画**（underline 260ms / highlight 300ms / wave 520ms / circle 600ms）、**一整块黑板连续书写不分页**（上一步=回退位置重写，不是翻页）、旁白变成板下字幕、字号层级 28/38 · 23/32 · 19/30 与原版一致
- **课堂语音**：分段 TTS 念讲稿
- **举手提问**：听课中随时举手，用文字真问一句 —— 模型带着「第几段 / 老师正在讲什么」的语境当场回答，回答期间板书时间轴**冻结**，答完可选「继续讲（从冻住处续写）/ 重讲这一段 / 跳过这段」
- **提问记录**：每次举手提问（问题 + 回答 + 当时的讲课语境）都落到本地记录，在「我的 → 提问记录」里按课程筛选、展开回答、单条删除或一键清空
- **课中出题**：选择题 / 数值题，本地判分，答错落错题本
- **错题重练**：错题 → 本地生成一节 3 段重练课（不耗 token）

### 学科渲染层（原生，非 WebView）

| 块 | kind | 实现 |
|---|---|---|
| 公式 | `formula` | 自写 LaTeX 子集（`\frac/\dfrac`、嵌套上下标、`\text{中文}`、`\overline/\vec/\mathbf/\mathrm`、希腊字母…）→ 行内元素排版，分式上下两层；**独占一行不折行，超宽可横向滑动** |
| 函数图 | `plot` | mXparser 求值 + Canvas 描线；**自适应视窗**（按数据包围盒 + 0 吸附，时间轴自动从 t=0 起）+ **轴标签跟随表达式**（`v = 2t+1` 就是 v-t 图）+ 曲线严格裁剪在轴框内；支持显式 `y=f(x)`、**参数方程**、**极坐标**、**隐函数等值线**；拖动 / 双指缩放 / 复位回自适应 |
| 分子式 | `mol` | SMILES → 2D 骨架式（键线不穿字、双/三键、芳香内侧线）+ 3D 球棍模型（球面高光、深度排序、**双轴拖动旋转**）；**按 CPK 惯例给元素上色**（C 深灰 / H 白 / O 红 / N 蓝 / S 黄 / P 橙 / 卤素绿），元素符号颜色由底色对比度自动选，黑板深底也清晰 |
| 受力图 | `fbd` | 斜面几何 + 物块按倾角旋转 + G/N/f 三箭头（方向按法线算） |
| 流程图 | `flow` / `mermaid` / `mindmap` | 解析 `A[标签] --> B[标签]` → 拓扑分层 + 贝塞尔连线 + 箭头 |
| 动画演示 | `anim` | 原生 Compose 动画模板（抛物线运动 / 简谐振动 / 斜面力的分解） |

模型只要写围栏块：

```
```sg:plot
y = 2x + 1
```
```
```sg:mol
CCO
```
```
独立公式直接 `$$x^2+1$$`；其余文字走 Markdown。

### 外观与字体

- 4 套界面配色 + 4 套黑板配色（含深绿黑板），**两者独立**
- **字体分工**（`ui/theme/SgFonts.kt` 单一出处）：界面 = 系统中文黑体；**板书 = 手写体**（内置 OFL 的 Ma Shan Zheng 毛笔楷，5.6MB，缺失时自动降级衬线）；公式 = 数学衬线 + 公式内中文走正文字体（且不合成假斜体）；代码 = 等宽
- 统一动效 token（曲线 / 时长 / spring / 打字节奏）：卡片入场 180ms + 自身 1/12 上浮 + 40ms 错位；开屏粉笔逐字 Logo（首启 1.13s / 二启 500ms）；tab 切换方向感知滑动
- **整页 overlay 栈**：提问记录 / 用量统计 / 服务商都是真整页（不透明页底 + 32% scrim + 右侧滑入 260ms），底层用双重输入闸拦住滚动与点击
- 并行浮动提示（多条 Toast 各自计时，不排队）

### 交互与内容安全

- Markdown 链接与裸 URL **可点击跳外部浏览器**（只认 http/https，代码块内的 URL 不变链接，无浏览器时应用内提示而不崩）
- 5 个内置人设 prompt 均为 150~300 字完整教学指令，且**内置预设也能编辑 + 恢复默认**
- 5 个内置人格 + 自定义人格增删改

---

## 快速开始

### 环境

| 项 | 要求 |
|---|---|
| JDK | 17 |
| Android SDK | platform 37 / build-tools 36+，`local.properties` 写 `sdk.dir=<你的 SDK 路径>` |
| Gradle | 用仓库自带 wrapper（9.6.0） |

### 构建

```bash
./gradlew assembleDebug        # 调试包（用于看 logcat 标签 SgDebug）
./gradlew assembleRelease      # 正式包：R8 + shrinkResources（约 4.4MB）
./gradlew testDebugUnitTest    # JVM 单元测试（解析/分块/布局/分子模型/格式化，共 57 例）
```

产物：`app/build/outputs/apk/release/app-release.apk`

> release 默认用 debug keystore 签名，方便侧载自用（可直接 `adb install -r`）。要正式分发请换成自己的签名配置。
> `app/proguard-rules.pro` 里的 keep 规则（`@JavascriptInterface`、kotlinx.serialization、mXparser）**不要删**。

### 上手

1. 打开「我的 → 服务商」→ 添加服务商（内置 DeepSeek / 硅基流动 / 百炼 / OpenRouter 预设）→ 填 API Key
2. 添加模型（chat / vision / tts / asr 按需分开配）
3. 「即时问答」直接聊；「授课」让 AI 备课或选内置示例课；答错的题进「错题本」

---

## 工程结构

```
app/src/main/java/ai/shuyan/studygo/
├─ MainActivity.kt / StudyGoApp.kt     入口 + 四 tab 外壳
├─ core/      motion（动效 token） debug（环形日志+TTFT） voice（TTS/ASR） render（块解析）
├─ data/      provider（服务商） net（SSE 客户端/价格表） chat（会话存储） lesson（板书/备课） mistake（错题）
├─ feature/   chat（聊天） board（黑板） lesson（授课） mistakes（错题本） profile / settings / debug
└─ ui/        theme（配色/字体/形状） design（卡片与入场） nav（底部栏） icon（语义图标） render（渲染层）
```

渲染接入点只有一个：`SgBlockParser` 把模型输出切成「文本 + 渲染块」，聊天与黑板共用 `SgBlockView(kind, payload)`。

---

## 数据与隐私

- 所有数据只在**本机**：服务商配置与 Key 存 SharedPreferences，会话 / 错题同样本地存储，没有任何自建后端
- 请求直接发往你自己配置的服务商地址
- 仓库内不含任何密钥、个人路径或作者个人信息

---

## 已知限制

- 函数图签名只支持单变量表达式；隐函数用等值线采样，极近相切的地方可能断线
- 行内公式 `$...$` 仍按纯文本（行间 `$$...$$` 与 `sg:formula` 围栏才是渲染块）
- 分子式是伪 3D（绕 Y 轴正交投影），没有构象搜索
- 流程图/思维导图支持分层有向图，不支持子图（subgraph）语法
- 手写体未打包（板书用衬线体），如需手写感可自行加一份中文手写体子集
- 无内置计费校准：Token 金额按内置价格表估算，价格变动请自行改 `PriceTable`

## 第三方与许可

| 组件 | 许可 |
|---|---|
| Jetpack Compose / AndroidX | Apache-2.0 |
| OkHttp / okhttp-sse | Apache-2.0 |
| kotlinx.serialization / coroutines | Apache-2.0 |
| **MathParser.org-mXparser 6.2.0** | **双许可：非商用免费**。本项目声明非商用（代码内已调用 `License.iConfirmNonCommercialUse`）。**商用必须**换 MIT 方案（如 EvalEx）或购买授权 |

本项目以 MIT 许可开源（第三方组件仍遵循各自许可）。

> 教学范围：所有内置示例与 prompt 只使用高一已学内容（受力分析、牛顿定律、运动学），不涉及动量、动能定理、能量守恒。

---

## Roadmap

- [ ] 对话历史导出 / 导入
- [ ] 真 3D 分子构象（离线构象生成）
- [ ] 板书手写字体子集
- [ ] 更丰富的动画模板（电磁、光学）
