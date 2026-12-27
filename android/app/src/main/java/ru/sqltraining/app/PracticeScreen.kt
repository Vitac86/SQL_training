package ru.sqltraining.app

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
fun PracticeScreen(
    tasks: List<PracticeTask>, completed: Set<Int>, completedLessons: Set<Int>,
    focusLessonId: Int?, onOpen: (PracticeTask) -> Unit, onOpenLesson: (Lesson) -> Unit
) {
    var search by rememberSaveable { mutableStateOf("") }
    var difficulty by rememberSaveable { mutableIntStateOf(0) }
    var status by rememberSaveable { mutableIntStateOf(0) }
    var lessonFilter by rememberSaveable { mutableIntStateOf(focusLessonId ?: -1) }
    var expanded by rememberSaveable { mutableIntStateOf(focusLessonId ?: 0) }
    val visible = remember(tasks, completed, search, lessonFilter, difficulty, status) {
        tasks.filter { task ->
            (lessonFilter < 0 || task.lessonId == lessonFilter) &&
            (difficulty == 0 || task.difficulty == difficulty) &&
            when (status) {
                1 -> task.id !in completed
                2 -> task.id in completed
                3 -> task.required
                4 -> !task.required
                else -> true
            } && (search.isBlank() || listOf(task.title, task.description, task.topic, task.id.toString(),
                MobileCurriculum.lesson(task.lessonId).title).any { it.contains(search.trim().removePrefix("#"), true) })
        }
    }
    val grouped = visible.groupBy { it.lessonId }
    val next = visible.firstOrNull { it.required && it.id !in completed } ?: visible.firstOrNull { it.id !in completed }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp)) {
        item {
            Text("Решено ${tasks.count { it.id in completed }} из ${tasks.size}   ·   Уроки ${completedLessons.size}/${MobileCurriculum.courseLessons().size}",
                color = Muted, style = MaterialTheme.typography.bodyMedium)
            OutlinedTextField(value = search, onValueChange = { search = it },
                label = { Text("Задача, тема или номер") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                trailingIcon = { if (search.isNotBlank()) IconButton(onClick = { search = "" }) { Icon(Icons.Default.Close, "Очистить") } })
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (lessonFilter >= 0) FilterChip(selected = true, onClick = { lessonFilter = -1 },
                    label = { Text("Урок ${MobileCurriculum.number(lessonFilter)} ×") })
                listOf("Все", "Осталось", "Решено", "Основные", "Дополнительные").forEachIndexed { i, label ->
                    FilterChip(selected = status == i, onClick = { status = i }, label = { Text(label) })
                }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("Любая сложность", "Базовые", "Средние", "Сложные").forEachIndexed { i, label ->
                    FilterChip(selected = difficulty == i, onClick = { difficulty = i }, label = { Text(label) })
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { next?.let(onOpen) }, enabled = next != null, modifier = Modifier.weight(1f)) {
                    Text("Продолжить")
                }
                OutlinedButton(onClick = {
                    visible.filterNot { it.id in completed }.ifEmpty { visible }.randomOrNull()?.let(onOpen)
                }, enabled = visible.isNotEmpty()) { Text("Случайная") }
            }
            Text("Найдено ${visible.size}  ·  Решённые открываются с чистого листа",
                Modifier.padding(vertical = 8.dp), style = MaterialTheme.typography.bodySmall, color = Muted)
        }
        grouped.forEach { (id, current) ->
            val lesson = MobileCurriculum.lesson(id)
            val isOpen = expanded == id || search.isNotBlank() || grouped.size == 1
            item(key = "group-$id") {
                Card(onClick = { expanded = if (isOpen) -1 else id }, colors = CardDefaults.cardColors(containerColor = Panel)) {
                    Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("${lesson.number}. ${lesson.title}", style = MaterialTheme.typography.titleSmall)
                            Text("${current.count { it.id in completed }}/${current.size} в выборке" +
                                if (id in completedLessons) " · урок пройден" else "",
                                color = Muted, style = MaterialTheme.typography.bodySmall)
                        }
                        IconButton(onClick = { onOpenLesson(lesson) }) { Icon(Icons.AutoMirrored.Filled.MenuBook, "Открыть теорию", tint = Green) }
                        if (search.isBlank() && grouped.size > 1)
                            Icon(if (isOpen) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null)
                    }
                }
            }
            if (isOpen) items(current, key = { it.id }) { task ->
                Card(onClick = { onOpen(task) }, modifier = Modifier.padding(start = 12.dp),
                    shape = RoundedCornerShape(12.dp), colors = CardDefaults.cardColors(containerColor = Bg)) {
                    Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("${if (task.required) "Основная · ${task.core}" else "Дополнительная"}  /  ${task.difficultyName}  /  #${task.id}",
                                color = if (task.required) Green else Muted, style = MaterialTheme.typography.labelSmall)
                            Text(task.title, style = MaterialTheme.typography.titleSmall)
                            Text(task.description, color = Muted, style = MaterialTheme.typography.bodySmall, maxLines = 2)
                        }
                        if (task.id in completed) Icon(Icons.Default.CheckCircle, "Решено", tint = Green)
                        else Icon(Icons.Default.ChevronRight, null, tint = Muted)
                    }
                    HorizontalDivider()
                }
            }
        }
        if (visible.isEmpty()) item {
            TextButton(onClick = { search = ""; lessonFilter = -1; difficulty = 0; status = 0 }) { Text("Сбросить фильтры") }
        }
    }
}
