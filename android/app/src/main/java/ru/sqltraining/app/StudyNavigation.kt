package ru.sqltraining.app

import java.io.Serializable

internal enum class Tab(val label: String) { COURSE("Курс"), TASKS("Задачи"), SQL("SQL"), STATS("Прогресс") }

internal sealed interface Page : Serializable {
    data class LessonPage(val id: Int) : Page
    data class TaskList(val lessonId: Int) : Page
    data class Task(val id: Int, val review: Boolean) : Page
    data class Example(val lessonId: Int, val blank: Boolean) : Page
    data object Labs : Page
}

/**
 * Only routes belong in the back stack. Editor sessions and scroll positions
 * are kept separately so the stack never contains SQL or query results.
 */
internal data class StudyNavigation(
    val tab: Tab = Tab.COURSE,
    val pages: List<Page> = emptyList()
) : Serializable {
    val current get() = pages.lastOrNull()
    val task get() = pages.filterIsInstance<Page.Task>().lastOrNull()
    val example get() = pages.filterIsInstance<Page.Example>().lastOrNull()
    val canBack get() = pages.isNotEmpty() || tab != Tab.COURSE
    val fromList get() = pages.lastOrNull() is Page.TaskList || (pages.isEmpty() && tab == Tab.TASKS)

    fun back() = if (pages.isEmpty()) StudyNavigation() else copy(pages = pages.dropLast(1))
    fun push(page: Page) = if (current == page) this else copy(pages = pages + page)

    /** Moving between exercises replaces only the editor. Back always returns to its origin. */
    fun beforeTask() = copy(pages = pages.takeWhile { it !is Page.Task })
    fun practice(id: Int, review: Boolean): StudyNavigation {
        val origin = beforeTask()
        val session = task?.takeIf { it.id == id } ?: Page.Task(id, review)
        return origin.push(session)
    }

    /** Reuse a scoped list when theory was opened from it. Avoid list → theory → list loops. */
    fun lessonTasks(id: Int): StudyNavigation {
        val origin = beforeTask()
        val list = Page.TaskList(id)
        val index = origin.pages.indexOf(list)
        return if (index >= 0) origin.copy(pages = origin.pages.take(index + 1))
        else origin.push(list)
    }

    fun taskList(id: Int): StudyNavigation {
        val origin = beforeTask()
        return if (origin.fromList) origin else origin.lessonTasks(id)
    }

    /** Forward progress replaces the finished lesson rather than accumulating a trail of solved exercises. */
    fun advance(lessonId: Int?): StudyNavigation {
        if (lessonId == null) return StudyNavigation()
        return StudyNavigation(tab).push(Page.LessonPage(lessonId))
    }
}
