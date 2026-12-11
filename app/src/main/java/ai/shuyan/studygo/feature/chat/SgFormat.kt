package ai.shuyan.studygo.feature.chat

/** 围栏标记用常量拼，避免行内反引号破坏注释与字符串。 */
private const val FENCE_MARK = "```"

private val BULLET = Regex("^[·•▪●]\\s*")

/** 行首中文序号：1、 1） 1) (1) （1） １. —— 统一成半角 "1. "。 */
private val ORDERED_PREFIX = listOf(
    Regex("^([0-9０-９]{1,2})、\\s*"),
    Regex("^([0-9０-９]{1,2})）\\s*"),
    Regex("^([0-9０-９]{1,2})\\)\\s*"),
    Regex("^[(（]([0-9０-９]{1,2})[)）]\\s*"),
    Regex("^([0-9０-９]{1,2})[.．](?:\\s+|$)")
)

/**
 * 本地兜底格式化：只修「模型没按 Markdown 写」的中文习惯，已经正确的 Markdown 一律不动。
 * 纯函数、无 Compose 状态、无副作用，可直接 JVM 单测。
 *
 * 1. \r\n → \n，去掉每行行尾空白
 * 2. 连续 3 行以上空行压成 1 个空行（段间空一行）
 * 3. 行首项目符号 · / • / ▪ / ● → "- "
 * 4. 行首中文序号 1、 / 1） / (1) / １. → "1. "
 * 5. 反引号三连围栏**内部**的行原样保留（先切出保护区）
 * 6. 其余字符（**、{} 样式标签等）原样保留；空输入返回空
 */
fun normalizeForDisplay(raw: String): String {
    if (raw.isEmpty()) return ""
    val lines = raw.replace("\r\n", "\n").replace('\r', '\n').split('\n')
    val out = ArrayList<String>(lines.size)
    var inFence = false
    var blank = 0
    for (line in lines) {
        if (line.trimStart().startsWith(FENCE_MARK)) {
            inFence = !inFence
            blank = 0
            out.add(line.trimEnd())
            continue
        }
        if (inFence) {
            out.add(line) // 围栏内部一律不动（含行尾空白、空行、序号）
            continue
        }
        val body = line.trimEnd()
        if (body.isEmpty()) {
            blank++
            if (blank <= 1) out.add("")
            continue
        }
        blank = 0
        out.add(normalizeLine(body))
    }
    while (out.isNotEmpty() && out.last().isEmpty()) out.removeAt(out.lastIndex)
    return out.joinToString("\n")
}

private fun normalizeLine(line: String): String {
    val indent = line.takeWhile { it == ' ' || it == '\u3000' }
    val rest = line.substring(indent.length)
    if (rest.isEmpty()) return ""
    val bullet = BULLET.find(rest)
    if (bullet != null) {
        return (indent + "- " + rest.substring(bullet.range.last + 1)).trimEnd()
    }
    ORDERED_PREFIX.forEach { pattern ->
        val match = pattern.find(rest) ?: return@forEach
        val body = rest.substring(match.range.last + 1).trimStart()
        return (indent + halfWidth(match.groupValues[1]) + ". " + body).trimEnd()
    }
    return line
}

private fun halfWidth(digits: String): String = digits.map { c ->
    if (c in '０'..'９') '0' + (c - '０') else c
}.joinToString("")
