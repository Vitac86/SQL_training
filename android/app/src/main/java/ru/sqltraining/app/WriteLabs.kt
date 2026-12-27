package ru.sqltraining.app

import android.content.SharedPreferences
import android.database.sqlite.SQLiteDatabase
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Only the temporary orders table exists during a lab. Each attempt starts from scratch. */
internal data class WriteLab(
    val title: String, val lesson: String, val request: String, val answer: String,
    val verbs: List<String>, val inspect: String = "SELECT * FROM orders ORDER BY id"
)

private const val INITIAL = """CREATE TABLE orders (
  id INTEGER PRIMARY KEY,
  ticker TEXT NOT NULL,
  qty INTEGER NOT NULL CHECK(qty > 0)
);
INSERT INTO orders VALUES
  (1, 'SBER', 10), (2, 'MOEX', 5);"""

internal val writeLabs = listOf(
    WriteLab("Добавить строку",
        "INSERT INTO указывает таблицу и столбцы, VALUES перечисляет значения в том же порядке. Текст пиши в одинарных кавычках. Например, INSERT INTO orders(id,ticker,qty) VALUES(4,'LKOH',2).",
        "Добавь заявку №3 на 20 акций GAZP. Сохрани обе существующие строки.",
        "INSERT INTO orders(id, ticker, qty)\nVALUES (3, 'GAZP', 20);", listOf("INSERT")),
    WriteLab("Изменить объём",
        "UPDATE orders SET qty = qty + 1 WHERE id = 2 увеличит только вторую заявку. Сначала проверь, какие строки выбирает условие. Без WHERE изменятся все.",
        "Удвой текущее количество бумаг в заявке №1. Остальные оставь как есть.",
        "UPDATE orders\nSET qty = qty * 2\nWHERE id = 1;", listOf("UPDATE")),
    WriteLab("Удалить одну заявку",
        "DELETE FROM orders WHERE id = 1 удаляет строку, сохраняя саму таблицу. Пропустишь условие — таблица опустеет. Здесь можно проверить этот эффект.",
        "Удали только заявку №2.",
        "DELETE FROM orders WHERE id = 2;", listOf("DELETE")),
    WriteLab("Отменить изменение",
        "BEGIN начинает транзакцию. COMMIT сохраняет её изменения, ROLLBACK отменяет. Отправь три команды вместе и раздели их точками с запятой.",
        "Начни транзакцию, установи qty = 1 для заявки №2, затем отмени изменение. Проверим оба состояния.",
        "BEGIN;\nUPDATE orders SET qty = 1 WHERE id = 2;\nROLLBACK;", listOf("BEGIN", "UPDATE", "ROLLBACK")),
    WriteLab("Создать представление",
        "CREATE VIEW название AS SELECT ... сохраняет определение запроса. Новые данные видны при следующем обращении к представлению. Например, CREATE VIEW codes AS SELECT ticker FROM orders.",
        "Создай представление large_orders с полями ticker, qty только для заявок с qty не меньше 10.",
        "CREATE VIEW large_orders AS\nSELECT ticker, qty FROM orders\nWHERE qty >= 10;", listOf("CREATE VIEW"),
        "SELECT * FROM large_orders ORDER BY ticker"),
    WriteLab("Создать индекс",
        "Индекс хранит ключи в удобном для поиска порядке. Для поиска по тикеру с фильтром по количеству сначала укажи поле равенства, затем поле диапазона. Индексы занимают место и замедляют запись.",
        "Создай обычный индекс ix_orders на orders по полям ticker, затем qty. Проверь порядок в результате. На двух строках ускорение измерить нельзя.",
        "CREATE INDEX ix_orders ON orders(ticker, qty);", listOf("CREATE INDEX"),
        "PRAGMA index_info('ix_orders')")
)

internal data class LabResult(val passed: Boolean, val output: QueryResult)

internal fun checkLab(lab: WriteLab, sql: String): LabResult {
    val statements = SqlScriptParser.split(sql)
    require(statements.size == lab.verbs.size) { "Нужно команд — ${lab.verbs.size}. Раздели команды точками с запятой." }
    lab.verbs.zip(statements).forEach { (verb, statement) ->
        val pattern = verb.split(" ").joinToString("""\s+""")
        require(Regex("(?i)^$pattern\\b").containsMatchIn(statement)) { "Здесь нужна команда $verb." }
    }
    fun run(commands: List<String>, alternate: Boolean): Pair<QueryResult, List<List<String?>>> =
        SQLiteDatabase.create(null).use { db ->
            SqlScriptParser.split(INITIAL).forEach(db::execSQL)
            if (alternate) {
                db.execSQL("UPDATE orders SET qty = 11 WHERE id = 1")
                db.execSQL("INSERT INTO orders VALUES (5,'LKOH',8)")
            }
            fun snapshot(): QueryResult = db.rawQuery(lab.inspect, null).use { cursor ->
                val rows = mutableListOf<List<String?>>()
                while (rows.size < 10 && cursor.moveToNext()) rows += cursor.columnNames.indices.map { cursor.getString(it) }
                QueryResult(cursor.columnNames.toList(), rows, "После выполнения", 0L)
            }
            var interim = emptyList<List<String?>>()
            try {
                for ((verb, statement) in lab.verbs.zip(commands)) {
                    when (verb) {
                        "BEGIN" -> { require(statement.matches(Regex("(?i)BEGIN(\\s+TRANSACTION)?"))); db.beginTransaction() }
                        "ROLLBACK" -> {
                            require(statement.matches(Regex("(?i)ROLLBACK(\\s+TRANSACTION)?")))
                            interim = snapshot().rows
                            db.endTransaction()
                        }
                        else -> db.execSQL(statement)
                    }
                }
                if ("CREATE VIEW" in lab.verbs) db.execSQL("INSERT INTO orders VALUES (7, 'TATN', 15)")
                snapshot() to interim
            } finally { if (db.inTransaction()) db.endTransaction() }
        }
    val correct = SqlScriptParser.split(lab.answer)
    val actual = run(statements, false)
    val passed = actual == run(correct, false) && run(statements, true) == run(correct, true)
    return LabResult(passed, actual.first)
}

@Composable
fun LabsScreen(prefs: SharedPreferences) {
    var index by rememberSaveable { mutableIntStateOf(0) }
    var completed by remember { mutableStateOf(prefs.getStringSet("labs", emptySet()).orEmpty()) }
    val lab = writeLabs[index]
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    key(index) {
        var sql by rememberSaveable { mutableStateOf(prefs.getString("lab-$index", "").orEmpty()) }
        var show by rememberSaveable { mutableStateOf(false) }
        var result by remember { mutableStateOf<LabResult?>(null) }
        var error by remember { mutableStateOf<String?>(null) }
        var busy by remember { mutableStateOf(false) }
        Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Временная база · выполнено ${completed.size}/${writeLabs.size}", color = Green)
            Text("Каждая проверка заново создаёт две заявки. Можешь экспериментировать без риска для других заданий.", style = MaterialTheme.typography.bodyMedium)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                writeLabs.indices.forEach { i ->
                    FilterChip(selected = i == index, enabled = !busy, onClick = { index = i },
                        label = { Text("${i + 1}" + if (i.toString() in completed) " ✓" else "") })
                }
            }
            Text(lab.title, style = MaterialTheme.typography.titleLarge)
            Text(lab.lesson)
            CodeBlock(INITIAL)
            Text(lab.request, color = Green)
            Surface(color = Panel, modifier = Modifier.height(195.dp)) {
                SqlEditorField(sql, listOf(DatabaseObject("orders", listOf("id", "ticker", "qty"))), {
                    sql = it; error = null; result = null
                    prefs.edit().putString("lab-$index", sql).apply()
                }, Modifier.fillMaxSize(), !busy)
            }
            Button(enabled = !busy, modifier = Modifier.fillMaxWidth(), onClick = {
                busy = true
                focus.clearFocus()
                scope.launch {
                    try {
                        val check = withContext(Dispatchers.IO) { checkLab(lab, sql) }
                        result = check
                        if (check.passed) {
                            completed = completed + index.toString()
                            prefs.edit().putStringSet("labs", completed).apply()
                        }
                    } catch (e: Exception) { error = if (e is android.database.SQLException)
                        SqlErrors.explain(e.message.orEmpty()) else e.message }
                    finally { busy = false }
                }
            }) { Text("Проверить изменения") }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            result?.let {
                Text(if (it.passed) "Верно! Обе проверки пройдены." else "Результат отличается. Проверь выбранные строки и условие на других значениях.")
                if (lab.inspect.contains("large_orders")) Text("Для проверки представления добавлена ещё одна заявка TATN на 15 акций.", color = Muted)
                ResultGrid(it.output, Modifier.fillMaxWidth().heightIn(max = 190.dp))
                if (it.passed && index < writeLabs.lastIndex) Button(onClick = { index++ }) { Text("Следующая работа") }
            }
            TextButton(onClick = { show = !show }) { Text(if (show) "Скрыть решение" else "Показать решение") }
            if (show) CodeBlock(lab.answer)
        }
    }
}
