package ru.sqltraining.app

import org.junit.Assert.*
import org.junit.Test

class StudyNavigationTest {
    private val lesson = Page.LessonPage(43)

    @Test fun backFromExerciseGoesToItsRealOrigin() {
        for (origin in listOf(StudyNavigation(Tab.TASKS), StudyNavigation(Tab.STATS),
            StudyNavigation().push(lesson), StudyNavigation().push(lesson).lessonTasks(43))) {
            val opened = origin.practice(256, false)
            assertEquals(origin, opened.back())
            assertEquals(origin, opened.practice(257, false).back())
            assertEquals(origin, opened.practice(257, false).practice(256, true).back())
        }
    }

    @Test fun theoryAndExamplesDoNotForgetThePendingReview() {
        val origin = StudyNavigation(Tab.STATS)
        val review = origin.practice(256, true)
        val reference = review.push(lesson)
        val example = reference.push(Page.Example(43, false))
        assertEquals(reference, example.back())
        assertEquals(review, reference.practice(256, false))
        assertEquals(origin, example.back().back().back())
        assertEquals(example, example.push(Page.Labs).back())
    }

    @Test fun theoryAndPracticeCannotBuildAnEndlessListLoop() {
        val start = StudyNavigation().push(lesson)
        val list = start.lessonTasks(43)
        assertEquals(list, list.push(lesson).lessonTasks(43))
        assertEquals(list, list.practice(256, false).taskList(43))
        assertEquals(start, list.back())
        assertEquals(StudyNavigation(), list.practice(256, false).advance(44).back())
        assertFalse(StudyNavigation(Tab.SQL).back().canBack)
    }

    @Test fun numberSearchMatchesOnlyTheTaskId() {
        val item = PracticeTask(199, "Первый запрос", "Выведи 42", "", "SELECT 42", "",
            "Основы", 1, 0, emptyList(), "")
        for (query in listOf("199", "#199", " № 199 ", "первый", "Выведи 42", "ОСНОВЫ"))
            assertTrue(query, item.matchesSearch(query))
        for (query in listOf("#1", "1", "42", "19", "#", "1990"))
            assertFalse(query, item.matchesSearch(query))
    }
}
