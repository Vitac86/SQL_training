package ru.sqltraining.app

import android.content.SharedPreferences
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** Portable between the standalone Preview package and the signed app. No SQL is transferred. */
internal data class StudyProgress(val solved: Set<Int>, val reviews: Map<Int, Review>, val labs: Set<String>) {
    fun encode(): String {
        val schedule = JSONArray()
        reviews.forEach { (id, review) ->
            schedule.put(JSONObject().put("task", id).put("day", review.dueDay).put("stage", review.stage))
        }
        return JSONObject().put("format", "sql-training/1")
            .put("solved", JSONArray(solved)).put("schedule", schedule).put("labs", JSONArray(labs)).toString()
    }

    companion object {
        fun decode(text: String, taskIds: Set<Int>): StudyProgress {
            val json = JSONObject(text)
            require(json.getString("format") == "sql-training/1")
            val completed = json.getJSONArray("solved")
            val solved = (0 until completed.length()).map(completed::getInt).filter { it in taskIds }.toSet()
            val labs = json.getJSONArray("labs")
            val labIds = (0 until labs.length()).map(labs::getString)
                .filter { it.toIntOrNull() in writeLabs.indices }.toSet()
            val schedule = json.getJSONArray("schedule")
            val reviews = mutableMapOf<Int, Review>()
            for (i in 0 until schedule.length()) {
                val row = schedule.getJSONObject(i)
                val id = row.getInt("task")
                val review = Review(row.getLong("day"), row.getInt("stage"))
                require(review.stage in 0..4 && review.dueDay in 0..100000L)
                if (id in taskIds) reviews[id] = review
            }
            return StudyProgress(solved, reviews, labIds)
        }
    }
}

@Composable
internal fun ProgressTransfer(
    prefs: SharedPreferences, tasks: List<PracticeTask>, solved: Set<Int>, reviews: Map<Int, Review>,
    onMerge: (StudyProgress) -> Unit
) {
    val resolver = LocalContext.current.contentResolver
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf("") }
    var candidate by remember { mutableStateOf<StudyProgress?>(null) }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch {
            val progress = StudyProgress(solved, reviews, prefs.getStringSet("labs", emptySet()).orEmpty())
            status = try {
                withContext(Dispatchers.IO) {
                    checkNotNull(resolver.openOutputStream(uri, "wt")).bufferedWriter().use { it.write(progress.encode()) }
                }
                "Прогресс сохранён"
            } catch (_: Exception) { "Не удалось записать файл" }
        }
    }
    val load = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            try {
                candidate = withContext(Dispatchers.IO) {
                    val text = checkNotNull(resolver.openInputStream(uri)).bufferedReader().use { reader ->
                        val buffer = CharArray(65536)
                        var n = 0
                        while (n < buffer.size) {
                            val count = reader.read(buffer, n, buffer.size - n)
                            if (count < 0) break
                            n += count
                        }
                        require(n < buffer.size)
                        String(buffer, 0, n)
                    }
                    StudyProgress.decode(text, tasks.map { it.id }.toSet())
                }
            } catch (_: Exception) { status = "Не удалось прочитать файл прогресса SQL Trainer" }
        }
    }
    Text("Перенос прогресса", style = MaterialTheme.typography.titleMedium)
    Text("В файл попадут зачёты задач и лабораторных работ, а также расписание повторений. Тексты запросов и база останутся на телефоне.",
        style = MaterialTheme.typography.bodySmall, color = Muted)
    TextButton(onClick = { save.launch("SQL_Progress.json") }) { Text("Сохранить прогресс в файл") }
    TextButton(onClick = { load.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }) { Text("Загрузить прогресс") }
    if (status.isNotBlank()) Text(status, color = Green)
    candidate?.let { incoming ->
        AlertDialog(onDismissRequest = { candidate = null }, title = { Text("Объединить прогресс?") },
            text = { Text("В файле решено задач — ${incoming.solved.size}, лабораторных — ${incoming.labs.size}. Твои отметки и текущие даты повторения сохранятся.") },
            confirmButton = {
                TextButton(onClick = {
                    val combined = prefs.getStringSet("labs", emptySet()).orEmpty() + incoming.labs
                    prefs.edit().putStringSet("labs", combined).apply()
                    onMerge(incoming)
                    candidate = null
                    status = "Прогресс объединён"
                }) { Text("Объединить") }
            },
            dismissButton = { TextButton(onClick = { candidate = null }) { Text("Отмена") } })
    }
}
