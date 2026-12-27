package ru.sqltraining.app

import java.math.BigDecimal
import java.math.MathContext

/** Keep SQLite storage classes until grading, e.g. NULL, '0' and 0 are different. */
internal data class SqlTable(val columns: List<String>, val rows: List<List<Any?>>)

internal object SqlGrader {
    // Equivalent aggregation orders can differ in the last few floating-point digits.
    private val precision = MathContext(13)

    private fun normalize(value: Any?): Any? = when (value) {
        is Long, is Int -> BigDecimal(value.toString()).stripTrailingZeros()
        is Double -> if (value.isFinite()) BigDecimal.valueOf(value).round(precision).stripTrailingZeros() else value
        else -> value
    }

    private fun display(value: Any?): String = when (value) {
        null -> "NULL"
        is String -> "«${value.take(60)}»"
        is BigDecimal -> value.toPlainString()
        else -> value.toString()
    }

    /** Return a specific first difference, or null when the answer is correct. */
    fun difference(expected: SqlTable, actual: SqlTable, reference: String, submitted: String): String? {
        if (expected.columns.size != actual.columns.size) {
            return "Столбцов в ответе — ${actual.columns.size}, нужно ${expected.columns.size}. " +
                "Выведи по порядку ${expected.columns.joinToString()}."
        }
        val unnamed = expected.columns.size == 1 && SqlScriptParser.isUnnamedExpression(reference)
        if (!unnamed) {
            for ((i, name) in expected.columns.withIndex()) {
                if (!name.equals(actual.columns[i], ignoreCase = true)) {
                    return "Столбец №${i + 1} называется «${actual.columns[i]}», нужен «$name». " +
                        "Проверь порядок полей и имя после AS."
                }
            }
        }
        if (expected.rows.size != actual.rows.size) {
            if (SqlScriptParser.comparesWithNull(submitted)) {
                return "Сравнение с NULL через = или <> не даёт истину. Для отбора пропусков используй IS NULL, " +
                    "для заполненных полей — IS NOT NULL."
            }
            val tip = if (actual.rows.size > expected.rows.size)
                "Лишние строки появляются из-за пропущенного условия или нескольких совпадений."
            else "Проверь, не отсеялись ли нужные строки при отборе или соединении таблиц."
            return "Получено строк — ${actual.rows.size}, нужно ${expected.rows.size}. $tip"
        }
        val wanted = expected.rows.map { it.map(::normalize) }
        val given = actual.rows.map { it.map(::normalize) }
        val ordered = SqlScriptParser.ordered(reference)
        if (ordered && wanted.distinct().size > 1 && !SqlScriptParser.ordered(submitted)) {
            return "Задание требует сортировки. Добавь ORDER BY к итоговому запросу. " +
                "Без него порядок строк не гарантирован."
        }
        if (wanted == given) return null
        if (unnamed && wanted.size == 1) {
            return "Получено ${display(given.single().single())}, ожидалось ${display(wanted.single().single())}. " +
                "Проверь выражение после SELECT."
        }

        // Compare bags, not sets. A repeated row may be missing or returned twice.
        val expectedCounts = wanted.groupingBy { it }.eachCount()
        val actualCounts = given.groupingBy { it }.eachCount()
        val row = wanted.indices.first { wanted[it] != given[it] }
        if (expectedCounts == actualCounts) {
            return if (ordered) "Все значения верны. Порядок отличается со строки ${row + 1}. " +
                "Проверь поля в ORDER BY, направление ASC или DESC и порядок при равенстве."
            else null
        }

        val missing = if (ordered) wanted[row] else wanted.first {
            expectedCounts.getValue(it) > actualCounts.getOrDefault(it, 0)
        }
        val extra = if (ordered) given[row] else given.first {
            actualCounts.getValue(it) > expectedCounts.getOrDefault(it, 0)
        }
        val col = missing.indices.first { missing[it] != extra[it] }
        val prefix = if (ordered) "Строка ${row + 1}" else "В одной из строк"
        val tip = if (missing[col] == null || extra[col] == null)
            "NULL означает отсутствие значения. Проверь, где он появился."
        else "Проверь, какие строки попали в результат и как вычислено это поле."
        return "$prefix, поле «${expected.columns[col]}». " +
            "Получено ${display(extra[col])}, ожидалось ${display(missing[col])}. $tip"
    }
}
