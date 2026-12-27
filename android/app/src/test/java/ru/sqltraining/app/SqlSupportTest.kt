package ru.sqltraining.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SqlSupportTest {
    @Test fun splitsMultipleStatements() {
        assertEquals(listOf("SELECT 1", "SELECT 2"), SqlScriptParser.split("SELECT 1; SELECT 2;\n"))
    }

    @Test fun preservesSemicolonsInsideStringsAndIdentifiers() {
        val statements = SqlScriptParser.split(
            "SELECT 'a;b', 'it''s ok', \"a;b\", [column;name] FROM trades;SELECT 3;"
        )
        assertEquals(2, statements.size)
        assertTrue(statements[0].contains("'a;b'"))
        assertTrue(statements[0].contains("[column;name]"))
    }

    @Test fun ignoresSemicolonsInsideComments() {
        val statements = SqlScriptParser.split(
            "SELECT 1; -- ignored ; comment\nSELECT /* ignored ; comment */ 2;"
        )
        assertEquals(2, statements.size)
        assertEquals("SELECT 1", statements[0])
        assertTrue(statements[1].contains("SELECT"))
        assertTrue(statements[1].contains("2"))
        assertFalse(statements[1].contains("ignored"))
    }

    @Test fun convertsTopToLimitAndRemovesSchemaPrefix() {
        val converted = TsqlLiteAdapter.convert("SELECT TOP (3) trade_id FROM dbo.trades ORDER BY trade_id")
        assertFalse(converted.contains("TOP", ignoreCase = true))
        assertTrue(converted.contains("LIMIT 3", ignoreCase = true))
        assertTrue(converted.contains("FROM trades"))
    }

    @Test fun supportsTopWithAndWithoutSpaces() {
        val a = TsqlLiteAdapter.convert(
            "SELECT TOP(3) trade_id,price FROM trades ORDER BY price DESC,trade_id"
        )
        val b = TsqlLiteAdapter.convert(
            "select\n top (3) trade_id,price FROM dbo.trades ORDER BY price DESC,trade_id"
        )
        assertTrue(a.contains("LIMIT 3", ignoreCase = true))
        assertTrue(b.contains("LIMIT 3", ignoreCase = true))
        assertFalse(a.contains("TOP(", ignoreCase = true))
        assertTrue(b.contains("FROM trades", ignoreCase = true))
    }

    @Test fun supportsDistinctWithTop() {
        val converted = TsqlLiteAdapter.convert(
            "SELECT DISTINCT TOP (2) side FROM trades ORDER BY side"
        )
        assertTrue(converted.contains("DISTINCT", ignoreCase = true))
        assertTrue(converted.contains("LIMIT 2", ignoreCase = true))
    }

    @Test fun skipsSqlServerSessionCommands() {
        val prepared = TsqlLiteAdapter.prepare("USE TradingTraining;\nGO\nSELECT 1;")
        assertEquals(listOf("SELECT 1"), SqlScriptParser.split(prepared))
    }

    @Test fun explainsConstraintViolation() {
        val explanation = SqlErrors.explain("CHECK constraint failed: quantity > 0")
        assertTrue(explanation.contains("CHECK"))
        assertTrue(explanation.contains("quantity > 0"))
    }

    @Test fun preservesQuotedContentWhenAdaptingServerSyntax() {
        val sql = """SELECT TOP (1) N'it''s dbo.LEN(x); ISNULL(x,y) LIMIT 3', [dbo.a], "GETDATE()", LEN(ticker) FROM dbo.instruments"""
        val result = TsqlLiteAdapter.convert(sql)
        assertTrue(result.contains("'it''s dbo.LEN(x); ISNULL(x,y) LIMIT 3'"))
        assertTrue(result.contains("""[dbo.a], "GETDATE()", LENGTH(ticker) FROM instruments"""))
        assertTrue(result.endsWith("LIMIT 1"))
    }

    @Test fun handlesMultilineLiteralsAndRealBatchSeparators() {
        val raw = "USE [Торги]\r\nGO\r\nSELECT 'x\nGO\nUSE sample\ny'\nGO -- next\nSELECT 2"
        assertEquals(listOf("SELECT 'x\nGO\nUSE sample\ny'", "SELECT 2"),
            SqlScriptParser.split(TsqlLiteAdapter.prepare(raw)))
    }

    @Test fun detectsOnlyOuterOrderingAndLimit() {
        val sql = """WITH t AS (SELECT 1 ORDER BY 1 LIMIT 1)
            SELECT 'ORDER BY', [LIMIT], LAG(x) OVER (ORDER BY x) FROM t /* ORDER BY x */"""
        assertFalse(SqlScriptParser.ordered(sql))
        assertFalse(SqlScriptParser.limited(sql))
        assertTrue(SqlScriptParser.ordered("$sql ORDER /* test */ BY 1"))
        assertTrue(SqlScriptParser.limited("$sql LIMIT 5"))
    }

    @Test fun topInAnOuterSelectDoesNotClashWithANestedLimitOrColumnName() {
        val converted = SqlScriptParser.readOnlyStatement(
            "WITH t AS (SELECT 3 AS top2 LIMIT 1) SELECT TOP 3 top2 FROM t;"
        )
        assertTrue(converted.endsWith("top2 FROM t LIMIT 3"))
        assertEquals("SELECT top2 FROM t", TsqlLiteAdapter.convert("SELECT top2 FROM t"))
    }

    @Test fun rejectsAmbiguousTopAndNonReadingInput() {
        for (sql in listOf(
            "SELECT TOP 5 x FROM t LIMIT 1", "SELECT TOP(2) WITH TIES x FROM t",
            "SELECT TOP 1 PERCENT x FROM t", "SELECT 1; DELETE FROM t",
            "UPDATE t SET x = 2", "PRAGMA query_only=OFF", "-- no query"
        )) {
            assertTrue(sql, runCatching { SqlScriptParser.readOnlyStatement(sql) }.isFailure)
        }
    }

    @Test fun skipsAnUnorderedSampleAndStandaloneValuesOnVariant() {
        assertFalse(SqlScriptParser.checkOnVariant("SELECT 'FROM trades'"))
        assertFalse(SqlScriptParser.checkOnVariant("SELECT a FROM (SELECT a FROM t ORDER BY a) LIMIT 1"))
        assertTrue(SqlScriptParser.checkOnVariant("SELECT a FROM t ORDER BY a LIMIT 1"))
        assertTrue(SqlScriptParser.checkOnVariant("WITH x AS (SELECT a FROM t) SELECT 1 FROM x"))
    }

    @Test fun givesSpecificErrorHints() {
        assertTrue(SqlErrors.explain("misuse of aggregate: count()").contains("HAVING"))
        assertTrue(SqlErrors.explain("near \"FROM\": syntax error").contains("запятой"))
    }

    @Test fun windowDiagnosticsIgnoreStringLiteralsAndComments() {
        assertTrue(SqlScriptParser.usesWindow("SELECT LAG(x) OVER (ORDER BY id) FROM t"))
        assertFalse(SqlScriptParser.usesWindow("SELECT 'OVER (' /* LAG(x) OVER () */"))
    }
}
