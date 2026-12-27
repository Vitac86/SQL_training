package ru.sqltraining.app

import android.content.SharedPreferences
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FactCheck
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import org.json.JSONObject

data class SavedQuery(val name: String, val sql: String)

object SavedQueryStore {
    fun load(prefs: SharedPreferences): List<SavedQuery> = runCatching {
        val data = JSONArray(prefs.getString("saved_queries", "[]"))
        (0 until data.length()).map { index ->
            val item = data.getJSONObject(index)
            SavedQuery(item.getString("name"), item.getString("sql"))
        }
    }.getOrDefault(emptyList())

    fun save(prefs: SharedPreferences, queries: List<SavedQuery>) {
        val data = JSONArray()
        queries.forEach { data.put(JSONObject().put("name", it.name).put("sql", it.sql)) }
        prefs.edit().putString("saved_queries", data.toString()).apply()
    }
}

private val panel = Color(0xFF1B2432)
private val accent = Color(0xFF65D6AD)
private val muted = Color(0xFFB0BED0)

private val tableHelp = mapOf(
    "accounts" to "Счета. У каждого свой account_id. Даже у счёта без сделок есть строка.",
    "instruments" to "Справочник инструментов. ticker — короткий код, instrument_id — ключ для связи со сделками и ценами.",
    "trades" to "Сделки. Одна строка на trade_id. Номер счёта — account_id, номер инструмента — instrument_id. BUY означает покупку, SELL — продажу.",
    "daily_prices" to "Котировки. Для пары instrument_id и price_date хранятся цена закрытия и объём торгов.",
    "liquidity" to "Ликвидность. Соединяй с daily_prices сразу по instrument_id и price_date, иначе смешаются разные дни."
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun EditorScreen(
    sql: String,
    onSql: (String) -> Unit,
    result: QueryResult?,
    error: String?,
    onDismissError: () -> Unit,
    running: Boolean,
    history: List<String>,
    task: PracticeTask?,
    exampleLesson: Lesson?,
    returnToTask: Boolean,
    onReturnExampleLesson: () -> Unit,
    onStartExampleTasks: () -> Unit,
    onSolution: () -> Unit,
    feedback: String?,
    onDismissFeedback: () -> Unit,
    schema: List<DatabaseObject>,
    savedQueries: List<SavedQuery>,
    onSave: (SavedQuery) -> Unit,
    onDeleteSaved: (String) -> Unit,
    onHistory: (String) -> Unit,
    onRun: () -> Unit,
    onCheck: () -> Unit,
    onNextTask: () -> Unit,
    previousTask: PracticeTask?,
    nextTask: PracticeTask?,
    taskNumber: Int,
    taskCount: Int,
    onNavigateTask: (PracticeTask) -> Unit,
    onTaskList: () -> Unit,
    continueLabel: String
) {
    var showSave by remember { mutableStateOf(false) }
    var showSaved by remember { mutableStateOf(false) }
    var showHistory by remember { mutableStateOf(false) }
    var showSchema by remember { mutableStateOf(false) }
    var saveName by rememberSaveable { mutableStateOf("") }
    var menu by remember { mutableStateOf(false) }
    var replacing by remember { mutableStateOf<String?>(null) }
    var deleting by remember { mutableStateOf<String?>(null) }
    fun requestQuery(query: String) {
        if (query == sql) return
        if (sql.isBlank() || sql == task?.starter) onHistory(query)
        else replacing = query
    }
    var hintStep by rememberSaveable(task?.id) { mutableIntStateOf(0) }
    var showSolution by remember(task?.id) { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current
    val focus = LocalFocusManager.current
    val anchor = remember { BringIntoViewRequester() }
    val editor = remember { BringIntoViewRequester() }
    var editorLarge by rememberSaveable { mutableStateOf(false) }
    var resultExpanded by rememberSaveable { mutableStateOf(true) }
    val passed = task != null && feedback?.startsWith("Верно") == true
    val ime = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    LaunchedEffect(result, error, feedback, ime) {
        if (!ime && (result != null || error != null || feedback != null)) {
            anchor.bringIntoView()
        }
    }
    LaunchedEffect(running) {
        if (running) resultExpanded = true
    }
    LaunchedEffect(ime, editorLarge) {
        if (ime || (editorLarge && result == null && error == null)) editor.bringIntoView()
    }

    // Bound the viewport above the action bar, including while the IME is open.
    Column(Modifier.fillMaxSize().imePadding()) {
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val fieldHeight = if (editorLarge) maxHeight.coerceIn(160.dp, 460.dp)
                else maxHeight.coerceIn(145.dp, 218.dp)
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (task != null) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { previousTask?.let(onNavigateTask) }, enabled = previousTask != null && !running) {
                            Icon(Icons.Default.ChevronLeft, "Предыдущая задача")
                        }
                        TextButton(onClick = onTaskList, enabled = !running, modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(4.dp)) {
                            Text("Все задачи · $taskNumber/$taskCount")
                        }
                        IconButton(onClick = { nextTask?.let(onNavigateTask) }, enabled = nextTask != null && !running) {
                            Icon(Icons.Default.ChevronRight, "Следующая задача")
                        }
                    }
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(if (exampleLesson != null) "Только чтение" else "Свободный редактор",
                            style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                        Text("SQLite · офлайн", color = accent, fontSize = 11.sp)
                    }
                }
                if (task == null && exampleLesson != null) {
                    Surface(color = Color(0xFF20372F), shape = RoundedCornerShape(11.dp)) {
                        Column(Modifier.fillMaxWidth().padding(10.dp)) {
                            Text(
                                "Проба запроса · урок ${exampleLesson.number}: ${exampleLesson.title}",
                                fontSize = 12.sp, color = accent
                            )
                            Text(
                                "Здесь можно написать и выполнить свой SQL. Проба не засчитывает задачи.",
                                color = muted, fontSize = 11.sp
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                TextButton(enabled = !running, onClick = onReturnExampleLesson) { Text("К материалу", fontSize = 12.sp) }
                                TextButton(enabled = !running, onClick = onStartExampleTasks) {
                                    Text(if (returnToTask) "К задаче" else "К задачам", fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }

                if (task != null) {
                    Surface(color = Color(0xFF19332F), shape = RoundedCornerShape(14.dp)) {
                        Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Урок ${MobileCurriculum.number(task.lessonId)}  ·  ${if (task.required) "Основная" else "Дополнительная"}  ·  #${task.id}",
                                color = accent, style = MaterialTheme.typography.labelMedium)
                            Text(task.title, style = MaterialTheme.typography.titleMedium)
                            Text(task.description, style = MaterialTheme.typography.bodyMedium)
                            task.hints.take(hintStep).forEachIndexed { index, hint ->
                                Text("${index + 1}. $hint", color = Color(0xFFBED6D3), style = MaterialTheme.typography.bodySmall)
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                TextButton(onClick = { if (hintStep < task.hints.size) hintStep++ },
                                    enabled = hintStep < task.hints.size, contentPadding = PaddingValues(0.dp)) {
                                    Text("Подсказка $hintStep/3")
                                }
                                if (hintStep >= task.hints.size) {
                                    TextButton(onClick = { onSolution(); showSolution = true }) { Text("Разбор") }
                                }
                            }
                        }
                    }
                } else if (exampleLesson == null) {
                    Text("Изменения сохраняются здесь. Данные для уроков и задач остаются исходными.",
                        color = muted, style = MaterialTheme.typography.bodySmall)
                }

                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { showSchema = true }, modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(2.dp)) {
                        Text("Таблицы", fontSize = 13.sp)
                    }
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        TextButton(enabled = !running, onClick = { menu = true }, contentPadding = PaddingValues(2.dp)) {
                            Text("Запросы", fontSize = 13.sp)
                            Icon(Icons.Default.ArrowDropDown, null, Modifier.size(16.dp))
                        }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(text = { Text("Сохранить") }, enabled = sql.isNotBlank(),
                                leadingIcon = { Icon(Icons.Default.BookmarkAdd, null) },
                                onClick = { menu = false; saveName = ""; showSave = true })
                            DropdownMenuItem(text = { Text("Мои SQL") },
                                leadingIcon = { Icon(Icons.Default.FolderOpen, null) },
                                onClick = { menu = false; showSaved = true })
                            DropdownMenuItem(text = { Text("История") },
                                leadingIcon = { Icon(Icons.Default.History, null) },
                                onClick = { menu = false; showHistory = true })
                        }
                    }
                    TextButton(onClick = { editorLarge = !editorLarge }, modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(2.dp)) {
                        Text(if (editorLarge) "Уменьшить" else "Увеличить", fontSize = 13.sp)
                    }
                }
                Surface(color = panel, shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().height(fieldHeight).bringIntoViewRequester(editor)) {
                    SqlEditorField(sql = sql, schema = schema, onSql = onSql, enabled = !running, modifier = Modifier.fillMaxSize())
                }

                // Put feedback first on short screens. A plain run should reveal the rows, too.
                val message = feedback != null || error != null
                val target = Modifier.bringIntoViewRequester(anchor)
                Column(if (message) Modifier else target, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(Modifier.fillMaxWidth().then(if (message) target else Modifier)
                        .semantics { liveRegion = LiveRegionMode.Polite }) {
                        if (feedback != null) {
                            Surface(
                                color = if (feedback.startsWith("Верно")) Color(0xFF20372F) else Color(0xFF382F1E),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(Modifier.padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp)) {
                                    Row(verticalAlignment = Alignment.Top) {
                                        Text(
                                            feedback,
                                            modifier = Modifier.weight(1f).padding(vertical = 6.dp),
                                            color = if (feedback.startsWith("Верно")) accent else Color(0xFFFFC66D),
                                            fontSize = 12.sp
                                        )
                                        IconButton(onClick = onDismissFeedback) {
                                            Icon(
                                                Icons.Default.Close,
                                                contentDescription = "Закрыть результат проверки",
                                                tint = muted
                                            )
                                        }
                                    }
                                    if (feedback.startsWith("Верно") && task != null) {
                                        Text(task.explanation, color = muted, fontSize = 12.sp)
                                    }
                                }
                            }
                        }

                        if (error != null) {
                            Surface(
                                color = Color(0xFF44252B),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Text(
                                        error,
                                        modifier = Modifier.weight(1f).padding(vertical = 6.dp),
                                        color = Color(0xFFFFB7B7),
                                        fontSize = 13.sp
                                    )
                                    IconButton(onClick = onDismissError) {
                                        Icon(Icons.Default.Close, contentDescription = "Закрыть ошибку", tint = Color(0xFFFFB7B7))
                                    }
                                }
                            }
                        }

                        if (result == null && !message) {
                            Text(if (task == null) "Напиши запрос и нажми «Выполнить»."
                                else "«Выполнить» покажет строки. «Проверить» сверит ответ и зачтёт задачу.",
                                color = muted, style = MaterialTheme.typography.bodySmall)
                        }
                        if (result != null) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text("Результат", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                                if (result.columns.isNotEmpty()) {
                                    IconButton(onClick = { clipboard.setText(AnnotatedString(resultToTsv(result))) }) {
                                        Icon(Icons.Default.ContentCopy, "Копировать результат", tint = accent)
                                    }
                                    IconButton(onClick = { resultExpanded = !resultExpanded }) {
                                        Icon(if (resultExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                            if (resultExpanded) "Скрыть таблицу" else "Показать таблицу", tint = accent)
                                    }
                                }
                            }
                            Text("${result.message} · ${result.elapsedMs} мс · команд ${result.statementsExecuted}",
                                color = muted, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    if (result != null && resultExpanded && result.columns.isNotEmpty()) {
                        ResultGrid(result, modifier = Modifier.fillMaxWidth().heightIn(max = 220.dp))
                    }
                }
                Spacer(Modifier.height(4.dp))
            }
        }
        HorizontalDivider(color = Color(0xFF334154))
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            if (passed) {
                Button(onClick = onNextTask, enabled = !running, modifier = Modifier.fillMaxWidth()) {
                    Text(continueLabel)
                }
            } else {
                val compact = LocalDensity.current.fontScale > 1.2f
                OutlinedButton(onClick = { focus.clearFocus(); onRun() }, enabled = !running,
                    contentPadding = PaddingValues(6.dp), modifier = Modifier.weight(1f)) {
                    if (running) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    else if (!compact) Icon(Icons.Default.PlayArrow, null, Modifier.size(18.dp))
                    if (!compact || running) Spacer(Modifier.width(4.dp))
                    Text("Выполнить")
                }
                if (task != null) {
                    Button(onClick = { focus.clearFocus(); onCheck() }, enabled = !running,
                        modifier = Modifier.weight(1f), contentPadding = PaddingValues(6.dp)) {
                        if (!compact) {
                            Icon(Icons.AutoMirrored.Filled.FactCheck, null, Modifier.size(17.dp))
                            Spacer(Modifier.width(4.dp))
                        }
                        Text("Проверить")
                    }
                }
            }
        }
    }

    if (showSolution && task != null) {
        AlertDialog(
            onDismissRequest = { showSolution = false },
            title = { Text("Решение: ${task.title}") },
            text = {
                Column(Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState())) {
                    Text(task.expectedSql, fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = accent)
                    Spacer(Modifier.height(12.dp))
                    Text(task.explanation, fontSize = 13.sp)
                    Spacer(Modifier.height(8.dp))
                    Text("Попробуй написать запрос сам. Завтра задача появится в повторении.", fontSize = 11.sp, color = muted)
                }
            },
            confirmButton = { TextButton(onClick = { showSolution = false }) { Text("Закрыть") } }
        )
    }

    replacing?.let { query ->
        AlertDialog(
            onDismissRequest = { replacing = null },
            title = { Text("Заменить текущий запрос?") },
            text = { Text("Текст в редакторе будет заменён. Чтобы сохранить его, нажми «Отмена» и выбери «Запросы» → «Сохранить».") },
            confirmButton = { TextButton(onClick = { replacing = null; onHistory(query) }) { Text("Заменить") } },
            dismissButton = { TextButton(onClick = { replacing = null }) { Text("Отмена") } }
        )
    }

    deleting?.let { name ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Удалить запрос «$name»?") },
            text = { Text("Запрос исчезнет из списка «Мои SQL». Текст в редакторе останется.") },
            confirmButton = { TextButton(onClick = { deleting = null; onDeleteSaved(name) }) { Text("Удалить") } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Отмена") } }
        )
    }

    if (showSave) {
        val existing = savedQueries.any { it.name.equals(saveName.trim(), ignoreCase = true) }
        AlertDialog(
            onDismissRequest = { showSave = false },
            title = { Text("Сохранить SQL") },
            text = {
                OutlinedTextField(
                    value = saveName,
                    onValueChange = { saveName = it.take(60) },
                    label = { Text("Название запроса") },
                    supportingText = { if (existing) Text("Запрос с таким названием будет перезаписан.") },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(
                    enabled = saveName.trim().isNotEmpty() && sql.isNotBlank(),
                    onClick = { onSave(SavedQuery(saveName.trim(), sql)); showSave = false }
                ) { Text(if (existing) "Перезаписать" else "Сохранить") }
            },
            dismissButton = { TextButton(onClick = { showSave = false }) { Text("Отмена") } }
        )
    }

    if (showSaved) {
        AlertDialog(
            onDismissRequest = { showSaved = false },
            title = { Text("Мои SQL-запросы") },
            text = {
                Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                    if (savedQueries.isEmpty()) Text("Пока нет сохранённых запросов.", color = muted)
                    savedQueries.forEach { query ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = { showSaved = false; requestQuery(query.sql) }, modifier = Modifier.weight(1f)) {
                                Column(Modifier.fillMaxWidth()) {
                                    Text(query.name, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(query.sql.replace("\n", " ").take(50), color = muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            IconButton(onClick = { deleting = query.name }) {
                                Icon(Icons.Default.DeleteOutline, "Удалить ${query.name}", tint = muted)
                            }
                        }
                        HorizontalDivider()
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showSaved = false }) { Text("Закрыть") } }
        )
    }

    if (showHistory) {
        AlertDialog(
            onDismissRequest = { showHistory = false },
            title = { Text("История запросов") },
            text = {
                Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                    if (history.isEmpty()) Text("История пока пустая.", color = muted)
                    history.forEachIndexed { index, query ->
                        TextButton(
                            onClick = { showHistory = false; requestQuery(query) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("${index + 1}. " + query.replace("\n", " ").take(110), maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                        HorizontalDivider()
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showHistory = false }) { Text("Закрыть") } }
        )
    }

    if (showSchema) {
        AlertDialog(
            onDismissRequest = { showSchema = false },
            title = { Text("Таблицы и поля") },
            text = {
                Column(Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState())) {
                    if (schema.isEmpty()) Text("Список таблиц загружается…", color = muted)
                    schema.forEach { table ->
                        Text(table.name, color = accent, style = MaterialTheme.typography.titleSmall)
                        if (task != null || exampleLesson != null) tableHelp[table.name]?.let {
                            Text(it, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 4.dp))
                        }
                        Text(table.columns.joinToString(" · "), color = muted, fontFamily = FontFamily.Monospace,
                            style = MaterialTheme.typography.bodySmall)
                        HorizontalDivider(Modifier.padding(vertical = 11.dp))
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showSchema = false }) { Text("Готово") } }
        )
    }
}

@Composable
internal fun ResultGrid(result: QueryResult, modifier: Modifier = Modifier) {
    val cellWidth = 146.dp
    val fullWidth = cellWidth * result.columns.size.coerceAtLeast(1)
    Row(modifier.horizontalScroll(rememberScrollState())) {
        LazyColumn(Modifier.width(fullWidth)) {
            item {
                Surface(color = Color(0xFF273448)) {
                    Row {
                        result.columns.forEach { column ->
                            Text(
                                column,
                                modifier = Modifier.width(cellWidth).padding(8.dp),
                                color = accent, fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                    }
                }
            }
            items(result.rows) { row ->
                Row {
                    row.forEach { value ->
                        Text(
                            value ?: "NULL",
                            modifier = Modifier.width(cellWidth).padding(horizontal = 8.dp, vertical = 7.dp),
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                            color = if (value == null) muted else Color(0xFFE6EDF7)
                        )
                    }
                }
                HorizontalDivider(color = Color(0xFF2C3543))
            }
        }
    }
}

private fun resultToTsv(result: QueryResult): String {
    fun cell(value: String?): String = (value ?: "NULL").replace('\t', ' ').replace('\n', ' ')
    val header = result.columns.joinToString("\t", transform = ::cell)
    val rows = result.rows.joinToString("\n") { row -> row.joinToString("\t", transform = ::cell) }
    return header + "\n" + rows
}
