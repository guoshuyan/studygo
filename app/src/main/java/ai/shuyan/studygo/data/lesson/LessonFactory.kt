package ai.shuyan.studygo.data.lesson

import ai.shuyan.studygo.data.mistake.MistakeRecord

/** 本地把一条错题变成一节「重练课」，不消耗 token，断网也能上。 */
object LessonFactory {

    fun fromMistake(record: MistakeRecord): LessonPack {
        val script = BoardScript(
            title = "错题重练：" + record.lessonTitle,
            steps = listOf(
                BoardStep(
                    id = "r1",
                    say = "先别看答案。这道题当时错在哪里，我们重新想一遍。",
                    ops = listOf(
                        BoardOp("r1o1", BoardOp.TYPE_TITLE, "原题"),
                        BoardOp("r1o2", BoardOp.TYPE_PARAGRAPH, record.prompt)
                    )
                ),
                BoardStep(
                    id = "r2",
                    say = "关键是把它拆成两句话：已知什么，要求什么。",
                    ops = listOf(
                        BoardOp("r2o1", BoardOp.TYPE_HEADING, "拆题"),
                        BoardOp("r2o2", BoardOp.TYPE_BULLET, "已知：题目给出的条件"),
                        BoardOp("r2o3", BoardOp.TYPE_BULLET, "要求：最后一句问的那个量"),
                        BoardOp("r2o4", BoardOp.TYPE_HIGHLIGHT, "先定方向，再套公式")
                    )
                ),
                BoardStep(
                    id = "r3",
                    say = "下面是正确思路，跟着走一遍。",
                    ops = listOf(
                        BoardOp("r3o1", BoardOp.TYPE_HEADING, "正确思路"),
                        BoardOp(
                            "r3o2",
                            BoardOp.TYPE_PARAGRAPH,
                            record.explanation.ifBlank { "这道题要回到定义，一步一步推。" }
                        )
                    )
                )
            )
        )

        val practice = PracticeSet(
            lessonId = "retry-" + record.id,
            items = listOf(
                PracticeItem(
                    id = "p1",
                    kind = PracticeItem.KIND_CHOICE,
                    prompt = record.prompt,
                    explanation = record.explanation,
                    options = listOf(
                        PracticeOption("a", "我确定我做对了"),
                        PracticeOption("b", "还是会卡住，想再讲一遍")
                    ),
                    answer = "a"
                )
            )
        )

        return LessonPack(script = script, practice = practice)
    }
}
