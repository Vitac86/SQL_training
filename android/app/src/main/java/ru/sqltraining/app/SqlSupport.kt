package ru.sqltraining.app

/**
 * Both views keep the same offsets. SQL text drops comments, while the code
 * view also hides quoted content, including escaped quotes and line breaks.
 * Only the latter is searched for keywords, separators and replacements.
 */
private class SqlText(input: String) {
    val text: String
    val code: String

    init {
        val clean = input.toCharArray()
        val mask = input.toCharArray()
        var i = 0
        while (i < input.length) {
            val c = input[i]
            val next = input.getOrNull(i + 1)
            when {
                (c == '-' && next == '-') || (c == '/' && next == '*') -> {
                    val end = if (c == '-') {
                        input.indexOfAny(charArrayOf('\n', '\r'), i + 2).let { if (it < 0) input.length else it }
                    } else {
                        input.indexOf("*/", i + 2).let { if (it < 0) input.length else it + 2 }
                    }
                    while (i < end) {
                        if (clean[i] != '\n' && clean[i] != '\r') {
                            clean[i] = ' '
                            mask[i] = ' '
                        }
                        i++
                    }
                }
                c == '\'' || c == '"' || c == '`' || c == '[' -> {
                    val close = if (c == '[') ']' else c
                    i++
                    while (i < input.length) {
                        if (input[i] == close) {
                            if (input.getOrNull(i + 1) != close) {
                                i++
                                break
                            }
                            mask[i++] = '?'
                        }
                        mask[i++] = '?'
                    }
                }
                else -> i++
            }
        }
        text = clean.concatToString()
        code = mask.concatToString()
    }

    /** Ignore CTE bodies, subqueries and OVER (...) when deciding result order. */
    fun topLevel(): String = buildString {
        var depth = 0
        for (c in code) {
            if (c == '(') depth++
            append(if (depth == 0) c else ' ')
            if (c == ')' && depth > 0) depth--
        }
    }

    fun replace(regex: Regex, transform: (MatchResult) -> String): String = buildString {
        var offset = 0
        for (match in regex.findAll(code)) {
            append(text, offset, match.range.first)
            append(transform(match))
            offset = match.range.last + 1
        }
        append(text, offset, text.length)
    }
}

object SqlScriptParser {
    fun split(input: String): List<String> {
        val sql = SqlText(input)
        val result = mutableListOf<String>()
        var start = 0
        for (i in 0..sql.code.length) {
            if (i == sql.code.length || sql.code[i] == ';') {
                val statement = sql.text.substring(start, i).trim()
                if (statement.isNotEmpty()) result += statement
                start = i + 1
            }
        }
        return result
    }

    private val sort = Regex("""(?i)\bORDER\s+BY\b""")
    private val limit = Regex("""(?i)\bLIMIT\b""")
    fun ordered(sql: String) = sort.containsMatchIn(SqlText(sql).topLevel())
    fun limited(sql: String) = limit.containsMatchIn(SqlText(sql).topLevel())

    fun usesWindow(sql: String): Boolean =
        Regex("""(?i)\bOVER\b\s*(?:\(|\w+)""").containsMatchIn(SqlText(sql).code)

    fun comparesWithNull(sql: String): Boolean =
        Regex("""(?i)(?:=|<>)\s*NULL\b""").containsMatchIn(SqlText(sql).code)

    fun checkOnVariant(sql: String): Boolean {
        val parsed = SqlText(sql)
        val outer = parsed.topLevel()
        return Regex("""(?i)\bFROM\b""").containsMatchIn(parsed.code) &&
            (!limit.containsMatchIn(outer) || sort.containsMatchIn(outer))
    }

    // A bare literal derives its column label from the exact SQL text.
    // Early tasks can be solved before the student learns aliases.
    fun isUnnamedExpression(sql: String): Boolean =
        !Regex("""(?i)\b(?:AS|FROM|WITH)\b""").containsMatchIn(SqlText(sql).topLevel())

    fun readOnlyStatement(raw: String): String {
        val statements = split(TsqlLiteAdapter.prepare(raw))
        require(statements.size == 1) { "Нужен один запрос. Оставь один SELECT или WITH … SELECT." }
        val sql = TsqlLiteAdapter.convert(statements.single())
        require(Regex("""(?i)^(SELECT|WITH)\b""").containsMatchIn(sql)) {
            "В задании разрешён только SELECT. Для изменения данных открой вкладку SQL."
        }
        return sql
    }
}

/** Small, explicit compatibility layer for the examples shared with SSMS. */
object TsqlLiteAdapter {
    private val sessionLine = Regex("""(?im)^[ \t]*(?:GO|USE[ \t]+(?:\w+|\[\?+]))[ \t]*;?[ \t]*$""")
    private val aliases = Regex(
        """(?i)\b(?:dbo\.|ISNULL(?=\s*\()|LEN(?=\s*\()|GET(?:UTC)?DATE\s*\(\s*\)|N(?='))"""
    )
    private val select = Regex("""(?i)\bSELECT\b""")
    private val top = Regex("""(?i)SELECT\s+(?:DISTINCT\s+)?(TOP(?:\s*\(\s*(\d+)\s*\)|\s+(\d+)\b))""")

    fun prepare(input: String): String = SqlText(input).replace(sessionLine) { ";" }

    fun convert(statement: String): String {
        val sql = SqlText(statement).replace(aliases) { match ->
            when (match.value.uppercase()) {
                "ISNULL" -> "IFNULL"
                "LEN" -> "LENGTH"
                "N", "DBO." -> ""
                else -> "datetime('now')"
            }
        }.trim().removeSuffix(";").trimEnd()
        val parsed = SqlText(sql)
        val outer = parsed.topLevel()
        val firstSelect = select.find(outer) ?: return sql
        // Only a SELECT or the main SELECT of a CTE can be translated safely.
        if (firstSelect.range.first != 0 && !outer.startsWith("WITH", ignoreCase = true)) return sql
        val match = top.matchAt(parsed.code, firstSelect.range.first) ?: return sql
        val count = match.groupValues[2].ifEmpty { match.groupValues[3] }
        require(!SqlScriptParser.limited(sql)) { "Используй либо TOP после SELECT, либо LIMIT в конце." }
        require(!Regex("""(?i)^\s*(?:PERCENT|WITH\s+TIES)\b""").containsMatchIn(outer.drop(match.range.last + 1))) {
            "Здесь работает TOP с целым числом строк. PERCENT и WITH TIES требуют SQL Server."
        }
        require(!Regex("""(?i)\b(?:UNION|EXCEPT|INTERSECT)\b""").containsMatchIn(outer)) {
            "Для объединения выборок используй LIMIT в конце запроса или вынеси TOP в отдельный запрос в SSMS."
        }
        return sql.removeRange(match.groups[1]!!.range).trimEnd() + " LIMIT $count"
    }
}

object SqlErrors {
    fun explain(message: String): String {
        val original = message.ifBlank { "Неизвестная ошибка SQL" }
        val lower = original.lowercase()
        val tip = when {
            "no such table" in lower -> "Таблица не найдена. Открой схему и сравни имя после FROM с названием таблицы."
            "no such column" in lower -> "Столбец не найден. Проверь имя поля. Текстовые значения записывают в одинарных кавычках, например 'BUY'."
            "ambiguous column" in lower -> "Это имя есть сразу в нескольких таблицах. Добавь псевдоним таблицы, например t.account_id."
            "no such function" in lower -> "SQLite не знает такую функцию. Проверь её имя и пример для Android в уроке."
            "misuse of aggregate" in lower || "aggregate functions are not allowed" in lower ->
                "WHERE проверяет отдельные строки. Чтобы отобрать группы по SUM или COUNT, напиши условие после HAVING."
            "misuse of window" in lower -> "Сначала вычисли оконную функцию в CTE, затем обратись к её столбцу во внешнем SELECT."
            "same number of result columns" in lower -> "В каждой части объединения должно быть одинаковое число столбцов. Проверь и их порядок."
            "incomplete input" in lower -> "Запрос не закончен. Проверь закрывающие скобки и наличие имени таблицы после FROM."
            "unrecognized token" in lower -> "Проверь кавычки. Для текста нужны парные прямые одинарные кавычки, например 'SBER'."
            "syntax error" in lower && "near \"from\"" in lower ->
                "Проверь список полей после SELECT. Перед FROM не должно быть лишней запятой."
            "syntax error" in lower -> "Проверь запятые, скобки и порядок частей запроса. SELECT → FROM → WHERE → GROUP BY → HAVING → ORDER BY → LIMIT."
            "unique constraint" in lower -> "Строка с таким ключом или уникальным значением уже существует."
            "foreign key constraint" in lower -> "Проверь связи. Для внешнего ключа нужна соответствующая строка в родительской таблице."
            "check constraint" in lower -> "База отклонила значение, нарушающее условие CHECK."
            "not null constraint" in lower -> "В обязательное поле нельзя записывать NULL."
            "readonly" in lower || "read-only" in lower -> "В режиме задания разрешены только запросы на чтение."
            "database is locked" in lower -> "База сейчас занята другой операцией. Повтори запрос."
            else -> "Проверь запрос по сообщению SQLite ниже."
        }
        return "$tip\n\nSQLite: $original"
    }
}
