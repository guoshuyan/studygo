# 第三方组件与许可声明

StudyGo 只内置下面这一份第三方**字体二进制**（其余依赖走 Gradle，见 `app/build.gradle.kts`）。

---

## Ma Shan Zheng（马善政毛笔楷书）

| 项 | 内容 |
|---|---|
| 文件 | `app/src/main/res/font/sg_board_handwriting.ttf` |
| 字体名（name 表） | Ma Shan Zheng / Ma Shan Zheng Regular |
| 版权与许可 | SIL Open Font License, Version 1.1（OFL-1.1） |
| 许可全文 | https://openfontlicense.org/ ; https://scripts.sil.org/OFL |
| 上游来源 | Google Fonts 仓库 `ofl/mashanzheng/MaShanZheng-Regular.ttf`：https://github.com/google/fonts/tree/main/ofl/mashanzheng |
| 下载入口（本项目实际使用） | https://fastly.jsdelivr.net/gh/google/fonts@main/ofl/mashanzheng/MaShanZheng-Regular.ttf |
| 体积 / 字形数 | 5.59 MB / 7017 个字形（其中 CJK 统一表意文字 6763 个，覆盖 GB2312 全集） |
| 本项目改动 | 无。按上游原始 ttf 原样打包，未子集化、未改名、未改 glyph |
| 用途 | 板书（黑板）逐字书写的手写/楷书字族；界面与公式不用它 |

OFL 允许嵌入与再分发（含商用），要求：不得单独售卖字体、不得使用保留字体名（Reserved Font Name）发布修改版；
本仓库未作任何改动，因此不触发改名要求。字体的完整许可声明随 ttf 的 name 表一起分发。
