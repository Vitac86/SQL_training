package ru.sqltraining.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.random.Random

internal val Bg = Color(0xFF10151F)
internal val Panel = Color(0xFF1B2432)
internal val Green = Color(0xFF65D6AD)
internal val Muted = Color(0xFFB0BED0)
private val Teal = Color(0xFF173833)
private val Gold = Color(0xFFFFCF85)

@Composable
private fun PanelBox(color: Color = Panel, content: @Composable ColumnScope.() -> Unit) {
    Surface(color = color, shape = RoundedCornerShape(18.dp)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(9.dp), content = content)
    }
}

@Composable
private fun Meter(solved: Int, total: Int) {
    LinearProgressIndicator(
        progress = { solved.toFloat() / total.coerceAtLeast(1) },
        color = Green, trackColor = Color(0xFF354453),
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
fun CourseScreen(
    tasks: List<PracticeTask>, solved: Set<Int>, done: Set<Int>, due: Int,
    resumeTask: PracticeTask?, resumeLesson: Lesson?, onResume: (PracticeTask) -> Unit,
    onOpen: (Lesson) -> Unit, onPractice: (Int) -> Unit, onReview: () -> Unit, onLabs: () -> Unit
) {
    val next = MobileCurriculum.firstUnfinishedLesson(tasks, solved)
    val current = modules.indexOfFirst { next in it.units }.coerceAtLeast(0)
    var opened by rememberSaveable(current) { mutableIntStateOf(current) }
    val path = MobileCurriculum.courseLessons()
    val core = tasks.filter { it.required }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            PanelBox(Teal) {
                Text(if (next == null) "КУРС ПРОЙДЕН" else "УРОК ${next.number} ИЗ ${path.size}   /   ${modules[current].title.uppercase()}",
                    style = MaterialTheme.typography.labelMedium, color = Green)
                Text(next?.title ?: "Все основные задачи решены", style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold)
                Text(when {
                    next == null -> "Попробуй дополнительные задачи или перейди к работе с изменениями данных."
                    next.id == 0 && solved.isEmpty() && resumeTask == null -> "Всё готово для старта. Посмотри, как устроена таблица, запусти пример и напиши первый запрос."
                    else -> modules[current].goal
                }, style = MaterialTheme.typography.bodyMedium)
                Meter(core.count { it.id in solved }, core.size)
                Text("${done.size} из ${path.size} уроков  ·  ${core.count { it.id in solved }} из ${core.size} основных задач", color = Muted,
                    style = MaterialTheme.typography.bodySmall)
                Button(onClick = { if (next != null) onOpen(next) else onLabs() }, modifier = Modifier.fillMaxWidth()) {
                    Text(when { next == null -> "К лабораторным работам"
                        solved.isEmpty() && resumeTask == null && (resumeLesson == null || resumeLesson == next) -> "Начать с нуля"
                        else -> "Продолжить урок" })
                    Spacer(Modifier.width(8.dp))
                    Icon(Icons.Default.PlayArrow, null, Modifier.size(19.dp))
                }
            }
        }
        if (resumeTask != null) item(key = "resume-task") {
            OutlinedButton(onClick = { onResume(resumeTask) }, modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)) {
                Icon(Icons.Default.Edit, null, Modifier.size(19.dp))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("К черновику · #${resumeTask.id}")
                    Text(resumeTask.title, color = Muted, style = MaterialTheme.typography.bodySmall)
                }
                Icon(Icons.Default.ChevronRight, null)
            }
        } else if (resumeLesson != null && resumeLesson != next) item(key = "resume-lesson") {
            OutlinedButton(onClick = { onOpen(resumeLesson) }, modifier = Modifier.fillMaxWidth()) {
                Text("Вернуться к уроку ${resumeLesson.number} · ${resumeLesson.title}")
            }
        }
        if (due > 0) item {
            OutlinedButton(onClick = onReview, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Default.Refresh, null, Modifier.size(18.dp))
                Text("  Повторить сегодня · $due")
            }
        }
        item {
            Text("Программа", style = MaterialTheme.typography.titleLarge)
            Text("Для зачёта реши основные задачи. Дополнительные можно оставить на потом.",
                color = Muted, style = MaterialTheme.typography.bodySmall)
        }
        modules.forEachIndexed { index, module ->
            val count = module.units.count { it.id in done }
            item(key = "group$index") {
                Card(onClick = { opened = if (opened == index) -1 else index },
                    colors = CardDefaults.cardColors(containerColor = if (opened == index) Color(0xFF223448) else Panel)) {
                    Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text((index + 1).toString().padStart(2, '0'), color = Green, fontFamily = FontFamily.Monospace)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(module.title, fontWeight = FontWeight.SemiBold)
                            Text(module.goal, color = Muted, style = MaterialTheme.typography.bodySmall)
                        }
                        Spacer(Modifier.width(6.dp))
                        Text("$count/${module.units.size}", color = if (count == module.units.size) Green else Muted, fontSize = 13.sp)
                        Icon(if (opened == index) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null)
                    }
                }
            }
            if (opened == index) items(module.units, key = { it.id }) { unit ->
                val assigned = MobileCurriculum.core(tasks, unit.id)
                Card(onClick = { onOpen(unit) }, modifier = Modifier.padding(start = 10.dp),
                    colors = CardDefaults.cardColors(containerColor = if (unit == next) Teal else Color(0xFF151E2A))) {
                    Row(Modifier.fillMaxWidth().padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        if (unit.id in done) Icon(Icons.Default.CheckCircle, "Пройдено", tint = Green)
                        else Text("${unit.number}", color = if (unit == next) Green else Muted, modifier = Modifier.width(25.dp))
                        Text(unit.title, Modifier.weight(1f).padding(start = 8.dp), style = MaterialTheme.typography.bodyMedium)
                        TextButton(onClick = { onPractice(unit.id) }) {
                            Text("${assigned.count { it.id in solved }}/${assigned.size}")
                            Icon(Icons.Default.Code, "Задачи", Modifier.padding(start = 4.dp).size(18.dp))
                        }
                    }
                }
            }
        }
        item {
            OutlinedButton(onClick = onLabs, modifier = Modifier.fillMaxWidth()) { Text("Лаборатория · изменение данных") }
        }
    }
}

@Composable
internal fun CodeBlock(sql: String) {
    Surface(shape = RoundedCornerShape(12.dp), color = Color(0xFF0C121B)) {
        SelectionContainer {
            Text(sql, Modifier.fillMaxWidth().padding(12.dp),
                fontFamily = FontFamily.Monospace, fontSize = 13.sp, color = Green, lineHeight = 20.sp)
        }
    }
}

@Composable
private fun QuickQuiz(guide: LessonGuide) {
    var chosen by rememberSaveable(guide.id) { mutableIntStateOf(-1) }
    val choices = remember(guide) { guide.choices.indices.shuffled(Random(guide.id * 97 + 17)) }
    PanelBox {
        Text("Проверь себя", color = Green, style = MaterialTheme.typography.titleMedium)
        Text(guide.question)
        choices.forEach { index ->
            OutlinedButton(onClick = { chosen = index }, modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp), contentPadding = PaddingValues(10.dp)) {
                Text(guide.choices[index], Modifier.weight(1f), color = when {
                    chosen == index && index != 0 -> Gold
                    chosen == index -> Green
                    else -> Color.White
                })
                if (index == chosen) Icon(if (index == 0) Icons.Default.CheckCircle else Icons.Default.Close, null,
                    tint = if (index == 0) Green else Gold)
            }
        }
        if (chosen >= 0) {
            Text(if (chosen == 0) "Верно" else "Попробуй ещё раз", color = if (chosen == 0) Green else Gold)
            Text(guide.answer, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
fun LessonScreen(
    lesson: Lesson, guide: LessonGuide, detail: DetailedLesson, dialect: LessonSyntax,
    core: List<PracticeTask>, solved: Set<Int>, db: SqlDatabase,
    examples: MutableMap<Int, QueryResult>, returnTask: PracticeTask?,
    onTry: (String) -> Unit, onPractice: (PracticeTask) -> Unit, onList: () -> Unit, onContinue: () -> Unit
) {
    val pending = core.filterNot { it.id in solved }
    var reading by rememberSaveable { mutableStateOf(false) }
    var dialectOpen by rememberSaveable { mutableStateOf(false) }
    // Cache a preview only while shown. On recreation rerun just the read-only lesson query.
    var showResult by rememberSaveable { mutableStateOf(false) }
    val output = examples[lesson.id].takeIf { showResult }
    var loading by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(showResult) {
        if (showResult && output == null) {
            loading = true
            message = null
            try { examples[lesson.id] = db.preview(dialect.androidSql) }
            catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
            catch (e: Exception) {
                message = e.message ?: "Не удалось выполнить пример"
                showResult = false
            } finally { loading = false }
        }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(13.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Основные задачи   ${core.size - pending.size} / ${core.size}", color = Green,
                style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
            if (returnTask == null && pending.isNotEmpty()) {
                TextButton(onClick = { onPractice(pending.first()) }) { Text("К практике →") }
            }
        }
        Text(lesson.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
        Text(guide.what)
        Text(guide.why, color = Muted)
        if (guide.metrics.isNotEmpty()) {
            Text("Запусти запрос и сравни показатели на диаграмме. Под ней можно открыть таблицу.",
                color = Green, style = MaterialTheme.typography.bodyMedium)
        }
        PanelBox {
            Text("Пример · SQLite", color = Green, style = MaterialTheme.typography.labelLarge)
            CodeBlock(dialect.androidSql)
            Button(modifier = Modifier.fillMaxWidth(), enabled = !loading, onClick = {
                showResult = !showResult
                if (!showResult) examples.remove(lesson.id)
            }) { Text(when { loading -> "Выполняю…"; output != null -> "Скрыть результат"; else -> "Запустить пример" }) }
            message?.let { Text(it, color = Gold) }
            output?.let {
                Text(it.message, color = Muted, fontSize = 13.sp)
                if (guide.metrics.isEmpty()) {
                    ResultGrid(it, Modifier.fillMaxWidth().heightIn(max = 230.dp))
                } else {
                    MetricExplorer(it, guide.metrics)
                }
            }
            TextButton(onClick = { onTry(dialect.androidSql) }) { Text("Изменить в редакторе →") }
        }
        Text("Как это работает", style = MaterialTheme.typography.titleMedium)
        guide.steps.forEachIndexed { index, step ->
            Row {
                Text("${index + 1}.  ", color = Green)
                Text(step, Modifier.weight(1f))
            }
        }
        PanelBox(Color(0xFF302B25)) {
            Text("Частая ошибка", color = Gold, style = MaterialTheme.typography.labelLarge)
            Text(guide.pitfall, style = MaterialTheme.typography.bodyMedium)
        }
        TextButton(onClick = { reading = !reading }) {
            Text(if (reading) "− Свернуть разбор" else "+ Подробный разбор и примеры")
        }
        if (reading) LessonReadingSections(detail)
        HorizontalDivider()
        TextButton(onClick = { dialectOpen = !dialectOpen }) {
            Text(if (dialectOpen) "− Свернуть сравнение" else "+ Как это пишется в SQL Server")
        }
        if (dialectOpen) {
            Text(dialect.summary)
            if (dialect.serverSql.isNotBlank()) CodeBlock(dialect.serverSql)
            Text(dialect.warning, color = Gold)
        }
        QuickQuiz(guide)
        Text("Самостоятельная работа", style = MaterialTheme.typography.titleMedium)
        Text(if (pending.isEmpty()) "Основные задачи решены. Можно повторить тему с чистого листа."
            else "Напиши запросы сам. Подсказки и разбор доступны в каждой задаче.",
            color = Muted, style = MaterialTheme.typography.bodyMedium)
        if (returnTask == null && pending.isEmpty()) {
            Button(onClick = onContinue, modifier = Modifier.fillMaxWidth()) { Text("Дальше по курсу →") }
        }
        if (returnTask != null) {
            Button(onClick = { onPractice(returnTask) }, modifier = Modifier.fillMaxWidth()) {
                Text("Вернуться к задаче #${returnTask.id}")
            }
        } else if (core.isNotEmpty()) {
            Button(onClick = { onPractice(pending.firstOrNull() ?: core.first()) }, modifier = Modifier.fillMaxWidth()) {
                Text(if (pending.isEmpty()) "Повторить первую задачу" else "Решить задачу ${pending.first().core} из ${core.size}")
            }
        }
        OutlinedButton(onClick = onList, modifier = Modifier.fillMaxWidth()) { Text("Все задачи урока") }
        TextButton(onClick = { onTry("") }) { Text("Написать запрос самому") }
        Spacer(Modifier.height(18.dp))
    }
}

@Composable
fun ProgressScreen(
    done: Set<Int>, solved: Set<Int>, tasks: List<PracticeTask>, reviews: Map<Int, Review>, today: Long,
    onOpen: (Lesson) -> Unit, onRetry: (PracticeTask) -> Unit, onReset: () -> Unit, transfer: @Composable () -> Unit
) {
    var reset by remember { mutableStateOf(false) }
    val due = tasks.filter { (reviews[it.id]?.dueDay ?: Long.MAX_VALUE) <= today }
    val core = tasks.filter { it.required }
    val extra = tasks.filterNot { it.required }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Text("Мой прогресс", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(12.dp))
            PanelBox {
                Text("${done.size} из ${MobileCurriculum.courseLessons().size} уроков", color = Green, style = MaterialTheme.typography.titleLarge)
                Text("Основные задачи   ${core.count { it.id in solved }} / ${core.size}")
                Meter(core.count { it.id in solved }, core.size)
                Text("Дополнительные   ${extra.count { it.id in solved }} / ${extra.size}")
                Meter(extra.count { it.id in solved }, extra.size)
            }
        }
        item {
            Text("Повторить сегодня · ${due.size}", style = MaterialTheme.typography.titleMedium)
            Text("После ошибки или просмотра решения задача вернётся завтра. После успешного повторения интервалы растут до 3, 7, 14 и 30 дней.",
                color = Muted, style = MaterialTheme.typography.bodySmall)
            if (due.isEmpty()) {
                val next = reviews.values.minOfOrNull { it.dueDay }
                Text(if (next == null) "Пока нечего повторять." else "Ближайшее повторение через ${next - today} дн.", color = Green)
            }
        }
        items(due, key = { it.id }) { task ->
            OutlinedButton(onClick = { onRetry(task) }, modifier = Modifier.fillMaxWidth()) { Text(task.title) }
        }
        item { Text("По разделам", style = MaterialTheme.typography.titleMedium) }
        items(modules) { module ->
            val remaining = module.units.firstOrNull { it.id !in done }
            Card(onClick = { onOpen(remaining ?: module.units.first()) }, colors = CardDefaults.cardColors(containerColor = Panel)) {
                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    Text("${module.title}   ${module.units.count { it.id in done }}/${module.units.size}")
                    Meter(module.units.count { it.id in done }, module.units.size)
                    Text(remaining?.title ?: "Пройдено", color = Muted, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        item { Column { transfer() } }
        item { TextButton(onClick = { reset = true }) { Text("Сбросить статистику") } }
    }
    if (reset) AlertDialog(
        onDismissRequest = { reset = false }, title = { Text("Сбросить статистику?") },
        text = { Text("Зачёты задач и лабораторных, расписание повторений и история будут очищены. База, черновики и сохранённые запросы останутся.") },
        confirmButton = { TextButton(onClick = { reset = false; onReset() }) { Text("Сбросить") } },
        dismissButton = { TextButton(onClick = { reset = false }) { Text("Отмена") } }
    )
}
