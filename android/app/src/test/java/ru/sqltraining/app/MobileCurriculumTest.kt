package ru.sqltraining.app

import org.junit.Assert.*
import org.junit.Test

class MobileCurriculumTest {
    private fun task(id: Int, lessonId: Int, step: Int? = 1) = PracticeTask(
        id, "Title", "Description", "", "SELECT 1", "Hint",
        "Basics", 1, lessonId, listOf("A", "B", "C"), "Explanation", step
    )

    @Test fun financeIsInTheCourseAndReferenceOnlyTopicsAreExcluded() {
        val tasks = listOf(task(1, 0), task(2, 20), task(3, 22), task(4, 31), task(5, 32))
        assertEquals(listOf(1, 5, 2, 4), MobileCurriculum.tasks(tasks).map { it.id })
        val path = MobileCurriculum.courseLessons()
        assertEquals(37, path.distinctBy { it.id }.size)
        assertEquals((1..37).toList(), path.map { it.number })
        assertEquals(39, path.last().id)
    }

    @Test fun extrasNeitherBlockNorGrantMastery() {
        val tasks = listOf(task(100, 0, 2), task(101, 0), task(102, 0, null), task(103, 1, null))
        assertEquals(101, MobileCurriculum.nextUnsolvedTaskOfLesson(0, tasks, emptySet())?.id)
        assertFalse(0 in MobileCurriculum.masteredLessons(tasks, setOf(100, 102)))
        assertEquals(setOf(0), MobileCurriculum.masteredLessons(tasks, setOf(100, 101, 103)))
        assertNull(MobileCurriculum.nextUnsolvedTaskOfLesson(0, tasks, setOf(100, 101)))
    }

    @Test fun progressionUsesLessonOrderNotIds() {
        val tasks = listOf(task(100, 0), task(101, 1), task(102, 2), task(103, 32))
        assertEquals(1, MobileCurriculum.firstUnfinishedLesson(tasks, setOf(100))?.id)
        assertEquals(32, MobileCurriculum.nextUnfinishedLesson(0, tasks, setOf(101))?.id)
        assertEquals(2, MobileCurriculum.nextUnfinishedLesson(1, tasks, setOf(100, 101, 103))?.id)
        assertNull(MobileCurriculum.nextUnfinishedLesson(39, tasks, emptySet()))
    }

    @Test fun sameDayRetriesDoNotPostponeTheFirstIndependentReview() {
        val tomorrow = Review.tomorrow(10)
        assertEquals(tomorrow, tomorrow.passed(10))
        assertEquals(Review(14, 1), tomorrow.passed(11))
        assertEquals(Review(21, 2), tomorrow.passed(11).passed(14))
        assertEquals(Review(70, 4), Review(40, 4).passed(40))
    }
}
