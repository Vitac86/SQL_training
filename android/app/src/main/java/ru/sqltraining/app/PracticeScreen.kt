package ru.sqltraining.app

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

private val progressOptions = listOf("Осталось", "Решено")
private val typeOptions = listOf("Основные", "Дополнительные")
private val difficultyOptions = listOf("Базовые", "Средние", "Сложные")

// A numeric search refers to the stable task ID, never the lesson number or numbers in its text.
internal fun PracticeTask.matchesSearch(input: String): Boolean {
    val query = input.trim()
    if (query.isEmpty()) return true
    if (query.startsWith("#") || query.startsWith("№")) return query.drop(1).trim().toIntOrNull() == id
    if (query.all(Char::isDigit)) return query.toIntOrNull() == id
    return title.contains(query, true) || description.contains(query, true) ||
        topic.contains(query, true) || MobileCurriculum.lesson(lessonId).title.contains(query, true)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FilterOptions(options: List<String>, selection: Int, onChange: (Int) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        options.forEachIndexed { index, label ->
            val selected = index + 1 == selection
            FilterChip(selected = selected, label = { Text(label) },
                onClick = { onChange(if (selected) 0 else index + 1) })
        }
    }
}

@Composable
fun PracticeScreen(
    tasks: List<PracticeTask>, completed: Set<Int>, completedLessons: Set<Int>,
    focusLessonId: Int?, onOpen: (PracticeTask) -> Unit, onOpenLesson: (Lesson) -> Unit,
    onAllTasks: () -> Unit
) {
    val focus = LocalFocusManager.current
    val state = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var search by rememberSaveable { mutableStateOf("") }
    var difficulty by rememberSaveable { mutableIntStateOf(0) }
    var progress by rememberSaveable { mutableIntStateOf(0) }
    var type by rememberSaveable { mutableIntStateOf(0) }
    var showFilters by rememberSaveable { mutableStateOf(false) }
    var showLessons by remember { mutableStateOf(false) }
    var selectedLesson by rememberSaveable { mutableIntStateOf(-1) }
    var expanded by rememberSaveable { mutableIntStateOf(focusLessonId ?: 0) }
    // A list reached from a lesson stays within it, even when filters are reset.
    val lessonFilter = focusLessonId ?: selectedLesson
    val filters = listOfNotNull(progressOptions.getOrNull(progress - 1), typeOptions.getOrNull(type - 1),
        difficultyOptions.getOrNull(difficulty - 1))
    val canReset = search.isNotEmpty() || filters.isNotEmpty() || selectedLesson >= 0
    val visible = remember(tasks, completed, search, lessonFilter, difficulty, progress, type) {
        tasks.filter { task ->
            (lessonFilter < 0 || task.lessonId == lessonFilter) &&
                (difficulty == 0 || task.difficulty == difficulty) &&
                (progress == 0 || (task.id in completed) == (progress == 2)) &&
                (type == 0 || task.required == (type == 1)) &&
                task.matchesSearch(search)
        }
    }
    val grouped = visible.groupBy { it.lessonId }
    val pending = visible.filterNot { it.id in completed }
    val next = pending.firstOrNull { it.required } ?: pending.firstOrNull()
    val lessons = MobileCurriculum.courseLessons()

    fun open(task: PracticeTask) {
        focus.clearFocus()
        onOpen(task)
    }

    Box(Modifier.fillMaxSize().imePadding()) {
        LazyColumn(state = state, modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 62.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)) {
            item(key = "search") {
                if (focusLessonId == null) {
                    Text("Решено ${tasks.count { it.id in completed }} из ${tasks.size}   ·   Уроки ${completedLessons.size}/${lessons.size}",
                        color = Muted, style = MaterialTheme.typography.bodyMedium)
                } else {
                    Text(MobileCurriculum.lesson(focusLessonId).title, color = Green,
                        style = MaterialTheme.typography.titleMedium)
                }
                OutlinedTextField(value = search, onValueChange = { search = it },
                    label = { Text("Задача, тема или номер") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
                    trailingIcon = {
                        if (search.isNotEmpty()) IconButton(onClick = { search = "" }) {
                            Icon(Icons.Default.Close, "Очистить")
                        }
                    })
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) {
                        OutlinedButton(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(6.dp),
                            onClick = {
                                focus.clearFocus()
                                if (focusLessonId == null) showLessons = true else onAllTasks()
                            }) {
                            if (focusLessonId != null) Text("Все задачи")
                            else {
                                Text(if (selectedLesson < 0) "Все уроки" else "Урок ${MobileCurriculum.number(selectedLesson)}")
                                Icon(Icons.Default.ArrowDropDown, null)
                            }
                        }
                        DropdownMenu(expanded = showLessons, onDismissRequest = { showLessons = false },
                            modifier = Modifier.widthIn(max = 290.dp).heightIn(max = 360.dp)) {
                            fun choose(id: Int) {
                                selectedLesson = id
                                showLessons = false
                            }
                            DropdownMenuItem(text = { Text("Все уроки") }, onClick = { choose(-1) })
                            lessons.forEach { lesson ->
                                DropdownMenuItem(text = { Text("${lesson.number}. ${lesson.title}") },
                                    onClick = { choose(lesson.id) })
                            }
                        }
                    }
                    OutlinedButton(modifier = Modifier.weight(1f), contentPadding = PaddingValues(6.dp),
                        onClick = { focus.clearFocus(); showFilters = !showFilters }) {
                        Text("Фильтры")
                        Icon(if (showFilters) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null)
                    }
                }
            }
            if (showFilters) item(key = "filters") {
                FilterOptions(progressOptions, progress) { progress = it }
                FilterOptions(typeOptions, type) { type = it }
                FilterOptions(difficultyOptions, difficulty) { difficulty = it }
            }
            item(key = "actions") {
                if (!showFilters && filters.isNotEmpty()) {
                    Text(filters.joinToString(" · "), color = Green, style = MaterialTheme.typography.bodySmall)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Найдено ${visible.size}", Modifier.weight(1f).padding(vertical = 6.dp),
                        style = MaterialTheme.typography.bodyMedium, color = Muted)
                    if (canReset) TextButton(onClick = {
                        focus.clearFocus()
                        search = ""
                        selectedLesson = -1
                        difficulty = 0
                        type = 0
                        progress = 0
                        showFilters = false
                        scope.launch { state.scrollToItem(0) }
                    }) { Text("Сбросить фильтры") }
                }
                if (visible.isEmpty()) {
                    Text(if (focusLessonId == null) "Совпадений нет. Проверь номер задачи или измени фильтры."
                        else "В этом уроке совпадений нет. Для поиска по курсу нажми «Все задачи».")
                } else {
                    if (visible.size > 1) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (next != null) Button(onClick = { open(next) }, modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(6.dp)) { Text("Продолжить") }
                            OutlinedButton(onClick = { open(pending.ifEmpty { visible }.random()) },
                                modifier = Modifier.weight(1f), contentPadding = PaddingValues(6.dp)) { Text("Случайная") }
                        }
                    }
                    if (visible.size != pending.size) {
                        Text("Решённые открываются с чистого листа", color = Muted, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            grouped.forEach { (id, current) ->
                val lesson = MobileCurriculum.lesson(id)
                val expandable = search.isBlank() && grouped.size > 1
                val isOpen = !expandable || expanded == id
                item(key = "group-$id") {
                    Surface(color = Panel, shape = RoundedCornerShape(12.dp)) {
                        val toggle = if (expandable) Modifier.clickable(
                            onClickLabel = if (isOpen) "Свернуть задачи урока" else "Развернуть задачи урока"
                        ) { expanded = if (isOpen) -1 else id } else Modifier
                        Row(Modifier.fillMaxWidth().then(toggle).padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("${lesson.number}. ${lesson.title}", style = MaterialTheme.typography.titleSmall)
                                Text("Решено ${current.count { it.id in completed }} из ${current.size}" +
                                    if (id in completedLessons) " · урок пройден" else "",
                                    color = Muted, style = MaterialTheme.typography.bodySmall)
                            }
                            IconButton(onClick = { focus.clearFocus(); onOpenLesson(lesson) }) {
                                Icon(Icons.AutoMirrored.Filled.MenuBook, "Открыть теорию", tint = Green)
                            }
                            if (expandable) Icon(if (isOpen) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null)
                        }
                    }
                }
                if (isOpen) items(current, key = { it.id }) { task ->
                    Card(onClick = { open(task) }, modifier = Modifier.padding(start = 8.dp),
                        shape = RoundedCornerShape(12.dp), colors = CardDefaults.cardColors(containerColor = Bg)) {
                        Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("#${task.id}  ·  ${if (task.required) "Основная ${task.core}" else "Дополнительная"}  ·  ${task.difficultyName}",
                                    color = if (task.required) Green else Muted, style = MaterialTheme.typography.labelSmall)
                                Text(task.title, style = MaterialTheme.typography.titleSmall)
                                Text(task.description, color = Muted, style = MaterialTheme.typography.bodySmall,
                                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                            if (task.id in completed) Icon(Icons.Default.CheckCircle, "Решено", tint = Green)
                            else Icon(Icons.Default.ChevronRight, null, tint = Muted)
                        }
                        HorizontalDivider()
                    }
                }
            }
        }
        val showTop by remember { derivedStateOf { state.firstVisibleItemIndex > 2 } }
        if (showTop) SmallFloatingActionButton(onClick = { scope.launch { state.animateScrollToItem(0) } },
            modifier = Modifier.align(Alignment.BottomEnd).padding(end = 10.dp, bottom = 6.dp),
            containerColor = Panel, contentColor = Green) {
            Icon(Icons.Default.KeyboardArrowUp, "К началу списка")
        }
    }
}
