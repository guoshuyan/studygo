package ai.shuyan.studygo.data.lesson

import kotlinx.serialization.Serializable

/**
 * 板书脚本 —— 结构照 AhaTutor 的 board.json：
 * { title, steps[ { id, say, ops[ { id, t, text } ] } ] }
 * say = 老师这一句要念的话；ops = 这一句同时/依次出现在黑板上的内容。
 */
@Serializable
data class BoardScript(
    val title: String,
    val steps: List<BoardStep>
)

@Serializable
data class BoardStep(
    val id: String,
    val say: String,
    val ops: List<BoardOp>
)

/**
 * t 取值：title / h / p / formula / highlight / underline / wave / circle / bullet / mol / plot / fbd / anim / mermaid / flow
 *
 * [at] 是「这句内容在第几句旁白念的时候写」，从 0 开始，对应 aha-tutor 的 op.at
 * （src/core/board-script.js:179-194 的 syncOps：一段里只要有一个 op 带 at，其余按前值顺延，
 * 用来把书写对齐到「念到哪写到哪」）。默认 -1 = 模型没指定，这一段按旁白总时长均匀推进。
 */
@Serializable
data class BoardOp(
    val id: String,
    val t: String,
    val text: String,
    val at: Int = AT_UNSYNCED
) {
    companion object {
        /** 没有指定「归第几句」。 */
        const val AT_UNSYNCED = -1

        const val TYPE_TITLE = "title"
        const val TYPE_HEADING = "h"
        const val TYPE_PARAGRAPH = "p"
        const val TYPE_FORMULA = "formula"
        const val TYPE_HIGHLIGHT = "highlight"
        const val TYPE_UNDERLINE = "underline"

        /** 波浪下划线：给一句话画出手写的波浪强调线。 */
        const val TYPE_WAVE = "wave"

        /** 手绘圈选：像老师随手圈一下，圈住一句重点结论。 */
        const val TYPE_CIRCLE = "circle"
        const val TYPE_BULLET = "bullet"
        const val TYPE_MOL = "mol"
        const val TYPE_PLOT = "plot"
        const val TYPE_FBD = "fbd"

        /** 原生动画块：payload 是模板名（parabola 平抛 / shm 简谐振动 / decompose 斜面力分解）。 */
        const val TYPE_ANIM = "anim"

        /** 流程图：渲染层做真分层布局，payload 写 "graph TD; A[..] --> B[..]"。 */
        const val TYPE_MERMAID = "mermaid"
        const val TYPE_FLOW = "flow"
    }
}

/** 练习（对应 AhaTutor 的 practice.json）。 */
@Serializable
data class PracticeSet(
    val lessonId: String,
    val items: List<PracticeItem>
)

@Serializable
data class PracticeItem(
    val id: String,
    val kind: String,
    val prompt: String,
    val explanation: String = "",
    val hints: List<String> = emptyList(),
    val options: List<PracticeOption> = emptyList(),
    val answer: String = "",
    val tolerance: Double = 0.0,
    val difficulty: Int = 1
) {
    companion object {
        const val KIND_CHOICE = "choice"
        const val KIND_NUMBER = "number"
    }
}

@Serializable
data class PracticeOption(val id: String, val text: String)

/** 内置示例课：只用高一已学内容（受力分析 / 牛顿第二定律）。 */
object DemoLessons {

    val freeBody: BoardScript = BoardScript(
        title = "受力分析：先找谁在推它",
        steps = listOf(
            BoardStep(
                id = "s1",
                say = "先别急着套公式。受力分析的第一步，是找清楚「谁在碰它」。",
                ops = listOf(
                    BoardOp("o1", BoardOp.TYPE_TITLE, "受力分析"),
                    BoardOp("o2", BoardOp.TYPE_HEADING, "第一步：找施力物体"),
                    BoardOp("o3", BoardOp.TYPE_PARAGRAPH, "一个物体受的每一个力，都必须能说出是谁给的。")
                )
            ),
            BoardStep(
                id = "s2",
                say = "桌上这个木块，压着它的桌面给它支持力，地球给它重力，就这两个。",
                ops = listOf(
                    BoardOp("o4", BoardOp.TYPE_BULLET, "重力 G：地球给的，竖直向下"),
                    BoardOp("o5", BoardOp.TYPE_BULLET, "支持力 N：桌面给的，垂直桌面向外"),
                    BoardOp("o6", BoardOp.TYPE_PARAGRAPH, "没有「向前的冲力」这种东西。"),
                    BoardOp("o6w", BoardOp.TYPE_WAVE, "先找施力物体，再谈大小方向")
                )
            ),
            BoardStep(
                id = "s3",
                say = "竖直方向静止，所以这两个力大小相等、方向相反。",
                ops = listOf(
                    BoardOp("o7", BoardOp.TYPE_HIGHLIGHT, "竖直方向平衡"),
                    BoardOp("o8", BoardOp.TYPE_FORMULA, "N = G")
                )
            ),
            BoardStep(
                id = "s4",
                say = "现在我给它一个水平拉力，它就动起来了。为什么会动？因为合力不再为零。",
                ops = listOf(
                    BoardOp("o9", BoardOp.TYPE_PARAGRAPH, "加一个水平拉力 F 后："),
                    BoardOp("o10", BoardOp.TYPE_FORMULA, "F_{\\text{合}} = F - f = ma"),
                    BoardOp("o11", BoardOp.TYPE_UNDERLINE, "合力是改变运动状态的原因"),
                    BoardOp("o11c", BoardOp.TYPE_CIRCLE, "合力不为零，才有加速度")
                )
            ),
            BoardStep(
                id = "s5",
                say = "把它画在黑板上是这样的：重力竖直向下，支持力垂直斜面，摩擦力沿斜面向上。",
                ops = listOf(
                    BoardOp("o12", BoardOp.TYPE_HEADING, "斜面上的受力图"),
                    BoardOp("o13", BoardOp.TYPE_FBD, "incline"),
                    BoardOp("o14", BoardOp.TYPE_FORMULA, "N = mg\\cos\\theta"),
                    BoardOp("o15", BoardOp.TYPE_FORMULA, "f = mg\\sin\\theta")
                )
            ),
            BoardStep(
                id = "s6",
                say = "如果让它往下滑，速度会怎么变？看这条速度曲线。",
                ops = listOf(
                    BoardOp("o16", BoardOp.TYPE_HEADING, "速度随时间"),
                    BoardOp("o17", BoardOp.TYPE_PLOT, "2x"),
                    BoardOp("o18", BoardOp.TYPE_PARAGRAPH, "斜率就是加速度，匀加速时是直线。")
                )
            )
        )
    )

    val chemistry: BoardScript = BoardScript(
        title = "乙醇：从分子式到结构式",
        steps = listOf(
            BoardStep(
                id = "c1",
                say = "乙醇的结构可以写成 SMILES：CCO。三个原子连成一条链。",
                ops = listOf(
                    BoardOp("c1o1", BoardOp.TYPE_TITLE, "乙醇 C₂H₅OH"),
                    BoardOp("c1o2", BoardOp.TYPE_MOL, "CCO"),
                    BoardOp("c1o3", BoardOp.TYPE_PARAGRAPH, "SMILES 用字母表示原子、用键的先后表示连接顺序。"),
                    BoardOp("c1o4", BoardOp.TYPE_WAVE, "字母的先后，就是原子的连接顺序")
                )
            ),
            BoardStep(
                id = "c2",
                say = "再复杂一点，苯环写成 C1=CC=CC=C1，六个碳首尾相接。",
                ops = listOf(
                    BoardOp("c2o1", BoardOp.TYPE_HEADING, "苯环"),
                    BoardOp("c2o2", BoardOp.TYPE_MOL, "C1=CC=CC=C1"),
                    BoardOp("c2o3", BoardOp.TYPE_HIGHLIGHT, "环状结构用数字闭合"),
                    BoardOp("c2o4", BoardOp.TYPE_CIRCLE, "首尾相接，就是环")
                )
            )
        )
    )

    val chemistryPractice: PracticeSet = PracticeSet(
        lessonId = "demo-ethanol",
        items = listOf(
            PracticeItem(
                id = "c1",
                kind = PracticeItem.KIND_CHOICE,
                prompt = "SMILES 字符串 CCO 表示什么分子？",
                explanation = "C-C-O 是乙醇：两个碳一条链，末端接羟基。",
                options = listOf(
                    PracticeOption("a", "甲醇"),
                    PracticeOption("b", "乙醇"),
                    PracticeOption("c", "乙烷"),
                    PracticeOption("d", "乙酸")
                ),
                answer = "b"
            )
        )
    )

    val practice: PracticeSet = PracticeSet(
        lessonId = "demo-free-body",
        items = listOf(
            PracticeItem(
                id = "i1",
                kind = PracticeItem.KIND_CHOICE,
                prompt = "静止在水平桌面上的木块，受到几个力？",
                explanation = "重力和桌面的支持力。桌面「托着」它是支持力，不存在额外的「托力」。",
                options = listOf(
                    PracticeOption("a", "1 个"),
                    PracticeOption("b", "2 个"),
                    PracticeOption("c", "3 个"),
                    PracticeOption("d", "4 个")
                ),
                answer = "b"
            ),
            PracticeItem(
                id = "i2",
                kind = PracticeItem.KIND_NUMBER,
                prompt = "质量 2 kg 的物体受水平合力 6 N，加速度是多少 m/s²？",
                explanation = "由 F = ma 得 a = F/m = 6/2 = 3 m/s²。",
                hints = listOf("先写出 F = ma，再代入数值"),
                answer = "3",
                tolerance = 0.1
            )
        )
    )
}
