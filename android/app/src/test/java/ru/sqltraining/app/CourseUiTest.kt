package ru.sqltraining.app

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h760dp")
@SQLiteMode(SQLiteMode.Mode.NATIVE)
class CourseUiTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    private fun awaitText(label: String) {
        ui.waitUntil(15000) {
            ui.onAllNodesWithText(label, substring = true).fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test fun startReadRunQuizAndReturn() {
        awaitText("Начать с нуля")
        ui.onNodeWithText("Начать с нуля").performClick()
        ui.onNodeWithText("Запустить пример").performScrollTo().performClick()
        awaitText("Получено строк")
        ui.onNodeWithText("Показать все столбцы счетов").performScrollTo().performClick()
        ui.onNodeWithText("Верно").assertExists()
        ui.onNodeWithContentDescription("Назад").performClick()
        ui.onNodeWithText("Начать с нуля").assertExists()
    }

    @Test fun analyticsLessonSwitchesFromBuyCountsToSharesAndOpensTheTable() {
        awaitText("Начать с нуля")
        val course = ui.onNode(hasScrollToIndexAction())
        for (title in listOf("Анализ данных", "Доли, проценты и процентные пункты")) {
            course.performScrollToNode(hasText(title))
            ui.onNodeWithText(title).performScrollTo().performClick()
        }
        ui.onNodeWithText("Запустить пример").performScrollTo().performClick()
        awaitText("Показать таблицу")
        ui.onNodeWithText("Показать таблицу").performScrollTo()
        ui.onNodeWithText("29").assertExists()
        ui.onNodeWithText("26").assertExists()
        ui.onNodeWithText("Шкала от 0 до 100 %").assertDoesNotExist()

        ui.onNodeWithText("Доля покупок").performClick()
        ui.onNodeWithText("Шкала от 0 до 100 %").performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("47,54 %").assertExists()
        ui.onNodeWithText("50 %").assertExists()
        ui.onNodeWithText("buy_pct").assertDoesNotExist()
        ui.onNodeWithText("Показать таблицу").performScrollTo().performClick()
        ui.onNodeWithText("Скрыть таблицу").assertExists()
        ui.onNodeWithText("buy_pct").assertExists()
        ui.onNodeWithText("Изменить в редакторе →").performScrollTo().performClick()
        ui.onNodeWithText("К материалу").performScrollTo().performClick()
        ui.onNodeWithText("buy_pct").assertExists()
        ui.onNodeWithText("Доля покупок").assertIsSelected()
    }

    @Test fun solveLessonFromScratchAndAdvanceToNextTopic() {
        awaitText("Начать с нуля")
        ui.onNodeWithText("Начать с нуля").performClick()
        ui.onNodeWithText("Решить задачу 1 из 4").performScrollTo().performClick()
        ui.onNodeWithText("Первая команда").assertExists()
        ui.onNode(hasSetTextAction()).performTextReplacement("SELECT 41;")
        ui.onNodeWithText("Проверить").assertIsDisplayed().performClick()
        awaitText("Получено 41, ожидалось 42. Проверь выражение после SELECT.")
        for (answer in listOf("SELECT 42;", "SELECT 'BUY';", "SELECT * FROM instruments;", "SELECT * FROM accounts;")) {
            ui.onNode(hasSetTextAction()).performTextReplacement(answer)
            ui.onNodeWithText("Проверить").assertIsDisplayed().performClick()
            val label = if ("accounts" in answer) "Следующий урок →" else "Следующая задача →"
            awaitText(label)
            ui.onNodeWithText(label).assertIsDisplayed().performClick()
        }
        ui.onNodeWithText("Выбор столбцов · SELECT и FROM").assertExists()
        ui.onNodeWithContentDescription("Назад").performClick()
        ui.onNodeWithText("Продолжить урок").assertExists()
        ui.onNodeWithText("Прогресс").performClick()
        ui.onNodeWithText("1 из 43 уроков").assertExists()
    }

    @Test fun freeEditorDoesNotReplaceDraftAndCheckingDoesNotChangeSandbox() {
        awaitText("Начать с нуля")
        ui.onNodeWithText("SQL").performClick()
        ui.onNode(hasSetTextAction()).performTextReplacement("SELECT 404;")
        ui.onNodeWithText("Курс").performClick()
        ui.onNodeWithText("Начать с нуля").performClick()
        ui.onNodeWithText("Решить задачу 1 из 4").performScrollTo().performClick()
        ui.onNode(hasSetTextAction()).performTextReplacement("SELECT 4")
        ui.onNodeWithText("К теории").performClick()
        ui.onNodeWithText("К задаче").performClick()
        ui.onNode(hasSetTextAction()).assertTextContains("SELECT 4")
        ui.onNodeWithContentDescription("Назад").performClick()
        ui.onNodeWithText("Урок 1").assertExists()
        ui.onNodeWithContentDescription("Назад").performClick()
        ui.onNodeWithText("SQL").performClick()
        ui.onNode(hasSetTextAction()).assertTextContains("SELECT 404;")
    }
}
