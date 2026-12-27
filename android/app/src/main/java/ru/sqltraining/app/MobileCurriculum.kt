package ru.sqltraining.app

object MobileCurriculum {
    private val path = modules.flatMap { it.units }
    private val positions = path.mapIndexed { index, lesson -> lesson.id to index + 1 }.toMap()

    fun courseLessons(): List<Lesson> = path
    fun number(id: Int): Int = positions.getValue(id)
    fun lesson(id: Int): Lesson = path[number(id) - 1]

    fun tasks(all: List<PracticeTask>): List<PracticeTask> =
        PracticePath.ordered(all.filter { it.lessonId in positions })

    fun core(tasks: List<PracticeTask>, lessonId: Int) =
        PracticePath.forLesson(tasks, lessonId).filter { it.required }

    fun masteredLessons(tasks: List<PracticeTask>, completedTaskIds: Set<Int>): Set<Int> =
        tasks.filter { it.required }.groupBy { it.lessonId }
            .filter { (id, assigned) -> id in positions && assigned.all { it.id in completedTaskIds } }.keys

    fun firstUnfinishedLesson(tasks: List<PracticeTask>, completedTaskIds: Set<Int>): Lesson? {
        val mastered = masteredLessons(tasks, completedTaskIds)
        return path.firstOrNull { it.id !in mastered }
    }

    fun nextUnfinishedLesson(afterId: Int, tasks: List<PracticeTask>, completedTaskIds: Set<Int>): Lesson? {
        val mastered = masteredLessons(tasks, completedTaskIds)
        return path.drop(number(afterId)).firstOrNull { it.id !in mastered }
    }

    fun nextUnsolvedTaskOfLesson(lessonId: Int, tasks: List<PracticeTask>, completedTaskIds: Set<Int>) =
        core(tasks, lessonId).firstOrNull { it.id !in completedTaskIds }
}
