package ru.sqltraining.app

import android.content.SharedPreferences
import android.database.sqlite.SQLiteDatabase
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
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

internal const val LAST_LAB_INDEX = "last_lab_index"

@Composable
private fun LabPicker(current: Int, completed: Set<String>, enabled: Boolean, onSelect: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Работа ${current + 1} из ${writeLabs.size}", modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.titleMedium)
        Text("Зачтено ${completed.size} из ${writeLabs.size}", color = Green, style = MaterialTheme.typography.bodySmall)
    }
    // Keep all six targets on screen, even with larger system fonts.
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val large = LocalDensity.current.fontScale > 1.25f
        val columns = if (maxWidth >= 320.dp && !large) 6 else 3
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            writeLabs.indices.chunked(columns).forEach { group ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    group.forEach { number ->
                        val done = number.toString() in completed
                        val selected = number == current
                        Surface(
                            selected = selected, onClick = { onSelect(number) }, enabled = enabled,
                            color = if (selected) Green else Panel,
                            contentColor = if (selected) Bg else if (done) Green else MaterialTheme.colorScheme.onSurface,
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).semantics {
                                contentDescription = "Работа ${number + 1}"
                                stateDescription = if (done) "Зачтена" else "Не зачтена"
                            }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text("${number + 1}" + if (done) " ✓" else "",
                                    style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LabsScreen(prefs: SharedPreferences) {
    var index by remember(prefs) {
        val saved = prefs.all[LAST_LAB_INDEX] as? Int
        mutableIntStateOf(saved?.takeIf { it in writeLabs.indices } ?: 0)
    }
    var completed by remember(prefs) { mutableStateOf(prefs.getStringSet("labs", emptySet()).orEmpty()) }
    val focus = LocalFocusManager.current
    fun select(number: Int) {
        focus.clearFocus()
        prefs.edit().putInt(LAST_LAB_INDEX, number).apply()
        index = number
    }

    // Capture the index for this editor so a late input event cannot change another draft.
    val current = index
    key(current) {
        val lab = writeLabs[current]
        val draftKey = "lab-$current"
        var sql by remember { mutableStateOf(prefs.getString(draftKey, "").orEmpty()) }
        var show by rememberSaveable { mutableStateOf(false) }
        var result by remember { mutableStateOf<LabResult?>(null) }
        var error by remember { mutableStateOf<String?>(null) }
        var busy by remember { mutableStateOf(false) }
        val scope = rememberCoroutineScope()
        val scroll = rememberScrollState()
        val feedback = remember { BringIntoViewRequester() }
        val solution = remember { BringIntoViewRequester() }
        val next = if (current < writeLabs.lastIndex) current + 1
            else writeLabs.indices.firstOrNull { it.toString() !in completed }

        fun verify() {
            if (busy) return
            val submitted = sql
            busy = true
            focus.clearFocus()
            error = null
            result = null
            scope.launch {
                try {
                    val check = withContext(Dispatchers.IO) { checkLab(lab, submitted) }
                    result = check
                    if (check.passed) {
                        completed = completed + current.toString()
                        prefs.edit().putStringSet("labs", completed).apply()
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (e: Exception) {
                    error = if (e is android.database.SQLException) SqlErrors.explain(e.message.orEmpty())
                        else e.message ?: "Не удалось проверить запрос."
                } finally {
                    busy = false
                }
            }
        }

        Column(Modifier.fillMaxSize().imePadding()) {
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                LabPicker(current, completed, !busy, ::select)
                Text(lab.title, style = MaterialTheme.typography.titleLarge)
                Text(lab.lesson)
                Text("При каждой проверке во временной базе заново создаются две заявки.",
                    color = Muted, style = MaterialTheme.typography.bodySmall)
                CodeBlock(INITIAL)
                Text(lab.request, color = Green)
                Surface(color = Panel, modifier = Modifier.fillMaxWidth().height(195.dp)) {
                    SqlEditorField(sql, listOf(DatabaseObject("orders", listOf("id", "ticker", "qty"))), {
                        sql = it
                        error = null
                        result = null
                        prefs.edit().putString(draftKey, it).apply()
                    }, Modifier.fillMaxSize(), !busy)
                }
                if (error != null || result != null) {
                    LaunchedEffect(result, error) { feedback.bringIntoView() }
                    Column(Modifier.fillMaxWidth().bringIntoViewRequester(feedback)
                        .semantics { liveRegion = LiveRegionMode.Polite }) {
                        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                        result?.let {
                            Text(if (it.passed) "Верно! Обе проверки пройдены."
                                else "Результат отличается. Проверь выбранные строки и условие на других значениях.",
                                color = if (it.passed) Green else MaterialTheme.colorScheme.error)
                            if (it.passed && completed.size == writeLabs.size) Text("Все работы зачтены.")
                            if (lab.inspect.contains("large_orders")) {
                                Text("Для проверки представления добавлена ещё одна заявка TATN на 15 акций.", color = Muted)
                            }
                            Spacer(Modifier.height(8.dp))
                            ResultGrid(it.output, Modifier.fillMaxWidth().heightIn(max = 160.dp))
                        }
                    }
                }
                TextButton(onClick = { focus.clearFocus(); show = !show }) {
                    Text(if (show) "Скрыть решение" else "Показать решение")
                }
                if (show) {
                    LaunchedEffect(Unit) { solution.bringIntoView() }
                    Box(Modifier.fillMaxWidth().bringIntoViewRequester(solution)) { CodeBlock(lab.answer) }
                }
            }
            Button(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).heightIn(min = 48.dp),
                enabled = !busy && sql.isNotBlank(),
                onClick = {
                    when {
                        result?.passed != true -> verify()
                        next != null -> select(next)
                        else -> scope.launch { scroll.animateScrollTo(0) }
                    }
                }
            ) {
                Text(when {
                    busy -> "Проверяю…"
                    result?.passed != true -> "Проверить изменения"
                    next != null -> "Следующая работа"
                    else -> "К выбору работы"
                })
            }
        }
    }
}
