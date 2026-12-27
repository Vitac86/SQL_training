package ru.sqltraining.app

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SqlGraderTest {
    private val select = "SELECT value FROM t"
    private val sorted = "$select ORDER BY value"
    private fun table(vararg cells: Any?) = SqlTable(listOf("value"), cells.map { listOf(it) })

    @Test fun unorderedResultsKeepDuplicateMultiplicity() {
        val expected = table(1, 2, 1, null)
        assertNull(SqlGrader.difference(expected, table(2, 1, null, 1), select, sorted))
        assertNotNull(SqlGrader.difference(expected, table(2, 1, null, 2), select, select))
    }

    @Test fun sortingIsRequiredOnlyWhenSpecifiedInTheFinalQuery() {
        val expected = table(1, 2)
        assertTrue(SqlGrader.difference(expected, table(2, 1), sorted, sorted)!!.contains("Порядок"))
        assertTrue(SqlGrader.difference(expected, expected, sorted,
            "SELECT value FROM (SELECT value FROM t ORDER BY value)")!!.contains("ORDER BY"))
        assertNull(SqlGrader.difference(expected, table(2, 1), "SELECT value FROM ($sorted)", select))
    }

    @Test fun comparesNumbersWithoutConvertingTextOrNull() {
        val expected = table(1L, 0.3, 0.0)
        assertNull(SqlGrader.difference(expected, table(1.0, 0.1 + 0.2, 0L), select, select))
        assertNotNull(SqlGrader.difference(expected, table(1.0, 0.301, 0L), select, select))
        assertNotNull(SqlGrader.difference(table(42), table("42"), select, select))
        assertNotNull(SqlGrader.difference(table(null), table("NULL"), select, select))
        assertNotNull(SqlGrader.difference(table(null), table(0), select, select))
        assertNotNull(SqlGrader.difference(table("01"), table("1"), select, select))
    }

    @Test fun columnsRespectOrderAndAliasesButIgnoreCase() {
        val original = SqlTable(listOf("account_id", "name"), emptyList())
        assertNull(SqlGrader.difference(original, original.copy(columns = listOf("ACCOUNT_ID", "Name")), select, select))
        assertNotNull(SqlGrader.difference(original, original.copy(columns = listOf("name", "account_id")), select, select))
        assertNotNull(SqlGrader.difference(original, table(), select, select))
        assertNotNull(SqlGrader.difference(table(1), SqlTable(listOf("1"), listOf(listOf(1))),
            "SELECT 1 AS value", "SELECT 1"))
    }

    @Test fun unnamedLiteralsAllowEquivalentExpressionsWithoutAnAlias() {
        val expected = SqlTable(listOf("42"), listOf(listOf(42)))
        val actual = SqlTable(listOf("40 + 2.0"), listOf(listOf(42.0)))
        assertNull(SqlGrader.difference(expected, actual, "SELECT 42", "SELECT 40 + 2.0"))
    }

    @Test fun explainsFirstDifferentFieldAndRow() {
        val expected = SqlTable(listOf("id", "price"), listOf(listOf(1, 100), listOf(2, 125)))
        val actual = expected.copy(rows = listOf(listOf(1, 100), listOf(2, 250)))
        val hint = SqlGrader.difference(expected, actual, sorted, sorted)!!
        for (part in listOf("Строка 2", "price", "125", "250")) assertTrue(hint.contains(part))
    }

    @Test fun givesANullSpecificTipWithoutMisreadingQuotedText() {
        val expected = table(1)
        val actual = table()
        val nullHint = SqlGrader.difference(expected, actual, select, "$select WHERE x != NULL")!!
        assertTrue(nullHint.contains("IS NOT NULL"))
        val ordinary = SqlGrader.difference(expected, actual, select, "$select WHERE x = '= NULL'")!!
        assertTrue(!ordinary.contains("IS NOT NULL"))
    }
}
