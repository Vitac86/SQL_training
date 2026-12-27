package ru.sqltraining.app

import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@SQLiteMode(SQLiteMode.Mode.NATIVE)
class SqlDatabaseTest {
    private lateinit var db: SqlDatabase
    private val count = "SELECT COUNT(*) AS n FROM trades"

    @Before fun setUp() {
        val app = RuntimeEnvironment.getApplication()
        app.deleteDatabase("sql_trainer.db")
        db = SqlDatabase(app)
    }

    @After fun tearDown() {
        db.close()
    }

    @Test fun sandboxEditsNeverAffectPracticeOrItsSchema() = runBlocking {
        db.run("DROP TABLE trades")
        assertFalse(db.schema().any { it.name == "trades" })
        assertEquals(5, db.trainingSchema().size)
        assertTrue(db.trainingSchema().any { it.name == "trades" && "commission" in it.columns })
        assertEquals("230", db.preview(count).rows.single().single())
        assertTrue(db.assess("SELECT COUNT(1) AS N FROM dbo.trades", count).correct)
        assertFalse(db.schema().any { it.name == "trades" })
    }

    @Test fun previewRejectsWritesIncludingDmlHiddenBehindACte() = runBlocking {
        for (sql in listOf(
            "DELETE FROM trades",
            "SELECT 1; UPDATE trades SET quantity=2",
            "WITH ids AS (SELECT trade_id FROM trades) DELETE FROM trades WHERE trade_id IN (SELECT * FROM ids)"
        )) {
            assertTrue(sql, runCatching { db.preview(sql) }.isFailure)
            assertTrue(sql, runCatching { db.assess(sql, count) }.isFailure)
        }
        assertEquals("230", db.preview(count).rows.single().single())
    }

    @Test fun secondFixtureCatchesTheRightNumberForTheWrongReason() = runBlocking {
        val hardcoded = db.assess("SELECT 230 AS n", count)
        assertFalse(hardcoded.correct)
        assertTrue(hardcoded.feedback.contains("другом наборе"))
        assertEquals("230", hardcoded.actual.rows.single().single())
        assertEquals("230", db.preview(count).rows.single().single())
        assertTrue(db.assess("SELECT 40 + 2.0", "SELECT 42").correct)
        assertFalse(db.assess("SELECT '42'", "SELECT 42").correct)
    }

    @Test fun analysisChecksAbsentPricesAndWhetherTheSameAccountsReturned() = runBlocking {
        val tasks = PracticeCatalog.load(RuntimeEnvironment.getApplication()).associateBy { it.id }
        // Both mistakes pass on the original journal, where every price is known
        // and all five active accounts traded in both periods.
        val incorrect = mapOf(
            248 to "SELECT COUNT(*) AS total_rows, COUNT(*) AS priced FROM trades",
            266 to "SELECT 5 AS base_n, 5 AS back_n, 100 AS back_pct"
        )
        for ((id, sql) in incorrect) {
            val result = db.assess(sql, tasks.getValue(id).expectedSql)
            assertFalse(result.correct)
            assertTrue(result.feedback, result.feedback.contains("другом наборе"))
        }
        val alternative = """
            SELECT COUNT(*) AS total_rows, COUNT(p.price_date) AS priced
            FROM trades t LEFT JOIN daily_prices p
              ON t.trade_date=p.price_date AND t.instrument_id=p.instrument_id
        """.trimIndent()
        assertTrue(db.assess(alternative, tasks.getValue(248).expectedSql).correct)
    }

    @Test fun acceptsEquivalentAnswersAndChecksTheOuterOrder() = runBlocking {
        val ids = "SELECT account_id FROM accounts"
        val reversed = "$ids ORDER BY account_id DESC"
        assertTrue(db.assess(reversed, ids).correct)
        assertFalse(db.assess(ids, "$ids ORDER BY account_id").correct)
        assertFalse(db.assess(reversed, "$ids ORDER BY account_id").correct)
        val top = "SELECT TOP(2) account_id FROM dbo.accounts ORDER BY account_id"
        assertTrue(db.assess(top, "$ids ORDER BY account_id LIMIT 2").correct)
    }

    @Test fun previewTruncationCannotTurnExtraRowsIntoACorrectAnswer() = runBlocking {
        val many = "SELECT t.trade_id FROM trades t CROSS JOIN accounts a ORDER BY t.trade_id"
        assertEquals(500, db.preview(many).rows.size)
        assertFalse(db.assess(many, "$many LIMIT 500").correct)
    }

    @Test fun sandboxRollsBackUnfinishedTransactions() = runBlocking {
        db.run("BEGIN; DELETE FROM trades")
        assertEquals("230", db.run(count).rows.single().single())
        db.run("BEGIN; DELETE FROM trades; COMMIT")
        assertEquals("0", db.run(count).rows.single().single())
        db.reset()
        assertEquals("230", db.run(count).rows.single().single())
    }

    @Test fun everyActiveLessonHasARunnableAndroidExample() = runBlocking {
        val content = CourseContentStore.load(RuntimeEnvironment.getApplication())
        for (lesson in MobileCurriculum.courseLessons()) {
            val example = content.syntax.getValue(lesson.id).androidSql
            val result = db.preview(example)
            assertTrue("Lesson #${lesson.id} yielded no columns", result.columns.isNotEmpty())
            assertTrue("Lesson #${lesson.id} yielded no rows", result.rows.isNotEmpty())
        }
    }

    @Test fun allReferenceQueriesPassTheSameCheckAsLearnerSubmissions() = runBlocking {
        val tasks = PracticeCatalog.load(RuntimeEnvironment.getApplication())
        assertTrue(tasks.isNotEmpty())
        for (task in tasks) {
            val result = try {
                db.assess(task.expectedSql, task.expectedSql)
            } catch (error: Exception) {
                throw AssertionError("Task #${task.id}: ${task.title}", error)
            }
            assertTrue("Task #${task.id}: ${result.feedback}", result.correct)
        }
    }
}
