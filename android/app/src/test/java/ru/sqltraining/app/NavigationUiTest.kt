package ru.sqltraining.app

import android.content.Context
import android.graphics.Insets
import android.view.View
import android.view.WindowInsets
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w320dp-h568dp")
@SQLiteMode(SQLiteMode.Mode.NATIVE)
class NavigationUiTest {
    @get:Rule val ui = createEmptyComposeRule()
    private val prefs get() = RuntimeEnvironment.getApplication().getSharedPreferences("sql_trainer_state", Context.MODE_PRIVATE)

    private fun waitText(value: String) {
        ui.waitUntil(15000) { ui.onAllNodesWithText(value, substring = true).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun app(block: ActivityScenario<MainActivity>.() -> Unit) {
        ActivityScenario.launch(MainActivity::class.java).use {
            waitText("SQL Trainer")
            it.block()
        }
    }

    private fun press(text: String) = ui.onNodeWithText(text).assertIsDisplayed().performClick()
    private fun scrollPress(text: String) = ui.onNodeWithText(text).performScrollTo().performClick()
    private fun icon(label: String) = ui.onNodeWithContentDescription(label).assertIsDisplayed().performClick()
    private fun field() = ui.onNode(hasSetTextAction())
    private fun find(id: Int) {
        press("Задачи")
        field().performTextReplacement("#$id")
        field().performImeAction()
        ui.onNodeWithText("Найдено 1").assertExists()
    }

    @Test fun filteredTaskSurvivesTheoryExampleAndBothBackButtons() = app {
        find(258)
        scrollPress("Пункты и относительный рост")
        scrollPress("Подсказка 0/3")
        field().performTextReplacement("SELECT 12")
        press("К теории")
        scrollPress("Изменить в редакторе →")
        field().performTextReplacement("SELECT 1234")
        onActivity { it.onBackPressedDispatcher.onBackPressed() }
        press("К задаче")
        field().assertTextContains("SELECT 12")
        ui.onNodeWithText("Подсказка 1/3").assertExists()
        icon("Назад")
        field().assertTextContains("#258")
        ui.onNodeWithText("Найдено 1").assertExists()
    }

    @Test fun resumeDraftAcrossColdLaunchAndRestoreTaskAfterRecreation() {
        app {
            find(258)
            scrollPress("Пункты и относительный рост")
            field().performTextReplacement("SELECT COUNT(*) FROM trades")
        }
        app {
            scrollPress("К черновику · #258")
            field().assertTextContains("SELECT COUNT(*) FROM trades")
            press("К теории")
            recreate()
            waitText("К задаче")
            press("К задаче")
            field().assertTextContains("SELECT COUNT(*) FROM trades")
            icon("Назад")
            ui.onNodeWithText("SQL Trainer").assertExists()
        }
    }

    @Test fun practiceArrowsStartSolvedTasksBlankWithoutOverwritingTheOriginal() = app {
        press("Начать с нуля")
        press("К практике →")
        field().performTextReplacement("SELECT 42")
        press("Проверить")
        waitText("Следующая задача →")
        press("Следующая задача →")
        icon("Предыдущая задача")
        ui.onNodeWithText("Повторение").assertExists()
        field().assertTextContains("")
        field().performTextReplacement("SELECT 1")
        icon("Назад")
        ui.onNodeWithText("Урок 1").assertExists()
        icon("Назад")
        ui.onNodeWithText("SQL Trainer").assertExists()
        ui.mainClock.advanceTimeBy(500)
        assertEquals("SELECT 42", PracticeDraftStore.load(prefs)[199])
    }

    @Test fun dueReviewReturnsToProgressAfterExploringAnExample() {
        ReviewStore.save(prefs, mapOf(199 to Review(LocalDate.now().toEpochDay(), 0)))
        PracticeDraftStore.save(prefs, mapOf(199 to "SELECT 100"))
        app {
            press("Прогресс")
            scrollPress("Первая команда")
            field().performTextReplacement("SELECT 42")
            press("К теории")
            scrollPress("Изменить в редакторе →")
            scrollPress("К задаче")
            field().assertTextContains("SELECT 42")
            press("Проверить")
            waitText("К прогрессу")
            press("К прогрессу")
            ui.onNodeWithText("Повторить сегодня · 0").assertExists()
        }
        assertEquals("SELECT 100", PracticeDraftStore.load(prefs)[199])
        assertEquals(1, ReviewStore.load(prefs)[199]?.stage)
    }

    @Test fun scopedTaskListAndOutOfOrderCompletionShowTheRealFirstUnsolvedStep() {
        prefs.edit().putStringSet("completed_tasks", setOf("200")).apply()
        app {
            press("Продолжить урок")
            ui.onNodeWithText("Решить задачу 1 из 4").assertExists()
            scrollPress("Все задачи урока")
            ui.onNodeWithText("Задачи урока 1").assertExists()
            scrollPress("Первая команда")
            scrollPress("Все задачи · 1/4")
            ui.onNodeWithText("Задачи урока 1").assertExists()
            onActivity { it.onBackPressedDispatcher.onBackPressed() }
            ui.onNodeWithText("Урок 1").assertExists()
        }
    }

    @Test fun labSelectionAndDraftSurviveLeavingTheLab() = app {
        icon("Настройки")
        press("Лаборатория изменений")
        icon("Работа 4")
        field().performTextReplacement("BEGIN;")
        icon("Назад")
        icon("Настройки")
        press("Лаборатория изменений")
        ui.onNodeWithText("Работа 4 из 6").assertIsDisplayed()
        field().assertTextContains("BEGIN;")
        icon("Работа 1")
        field().performTextReplacement("INSERT INTO orders VALUES (3, 'GAZP', 20);")
        press("Проверить изменения")
        waitText("Следующая работа")
        press("Следующая работа")
        ui.onNodeWithText("Работа 2 из 6").assertExists()
        icon("Работа 4")
        field().assertTextContains("BEGIN;")
    }

    @Test fun searchAndFiltersSurviveTabChangeAndResetTogether() = app {
        find(258)
        press("Фильтры")
        scrollPress("Дополнительные")
        ui.onNodeWithText("Найдено 0").assertExists()
        press("Прогресс")
        press("Задачи")
        field().assertTextContains("#258")
        ui.onNodeWithText("Дополнительные").assertIsSelected()
        scrollPress("Сбросить фильтры")
        ui.onNodeWithText("Найдено 267").assertExists()
        field().assertTextContains("")
    }

    @Test fun answerAndButtonsSurviveTurningThePhone() = app {
        press("Начать с нуля")
        press("К практике →")
        field().performTextReplacement("SELECT 42")
        RuntimeEnvironment.setQualifiers("w640dp-h360dp-land-hdpi")
        recreate()
        waitText("Практика")
        field().assertTextContains("SELECT 42")
        press("Проверить")
        waitText("Следующая задача →")
        press("Следующая задача →")
        ui.onNodeWithText("Значение из текста").assertExists()
        ui.onNodeWithText("Проверить").assertIsDisplayed()
    }

    @Test fun largeFontChangeDuringNavigationKeepsTheNewEditor() = app {
        press("Начать с нуля")
        press("К практике →")
        RuntimeEnvironment.setFontScale(1.4f)
        waitText("Проверить")
        field().assertTextContains("SELECT ")
        ui.onNodeWithText("К теории").assertIsDisplayed()
        ui.onNodeWithText("Проверить").assertIsDisplayed()
        ui.onNodeWithText("Выполнить").assertIsDisplayed()
    }

    @Test @Config(qualifiers = "w320dp-h568dp-hdpi")
    fun editorAndActionsStayAboveTheKeyboardInset() = app {
        press("Начать с нуля")
        press("К практике →")
        field().performScrollTo().performClick()
        field().performTextReplacement("SELECT account_id, COUNT(*) FROM trades GROUP BY account_id;")
        // Simulate the space an IME takes up. No external keyboard app is involved.
        var keyboardTop = 0
        onActivity { activity ->
            val view = activity.findViewById<View>(android.R.id.content)
            val height = (248 * view.resources.displayMetrics.density).toInt()
            keyboardTop = view.height - height
            val type = WindowInsets.Type.ime()
            view.dispatchApplyWindowInsets(WindowInsets.Builder()
                .setInsets(type, Insets.of(0, 0, 0, height)).setVisible(type, true).build())
        }
        ui.mainClock.advanceTimeBy(800)
        ui.onNodeWithText("К теории").assertDoesNotExist()
        field().assertIsDisplayed()
        for (title in listOf("Проверить", "Выполнить")) {
            val node = ui.onNodeWithText(title).assertIsDisplayed().fetchSemanticsNode()
            check(node.boundsInRoot.bottom <= keyboardTop) { "Клавиатура перекрыла кнопку «$title»" }
        }
    }

    @Test fun quickInsertBuildsAQueryWithoutOpeningTheKeyboard() = app {
        press("SQL")
        field().performTextClearance()
        for (word in listOf("SELECT", "*", "FROM", "accounts")) {
            waitText(word)
            scrollPress(word)
        }
        field().assertTextContains("SELECT * FROM accounts ")
        press("Выполнить")
        waitText("Получено строк")
    }

    @Test fun historyDoesNotOverwriteTheEditorOnCancel() = app {
        press("SQL")
        field().performTextReplacement("SELECT 123")
        press("Выполнить")
        waitText("Получено строк")
        field().performTextReplacement("SELECT 456")
        scrollPress("Запросы")
        press("История")
        press("1. SELECT 123")
        press("Отмена")
        field().assertTextContains("SELECT 456")
    }
}
