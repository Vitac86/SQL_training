package ru.sqltraining.app

import android.content.SharedPreferences
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.time.LocalDate

class MainActivity : ComponentActivity() {
    private val db by lazy { SqlDatabase(applicationContext) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences("sql_trainer_state", MODE_PRIVATE)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(
                primary = Green, onPrimary = Bg, background = Bg, surface = Panel,
                onBackground = Color(0xFFEAF0F7), onSurface = Color(0xFFEAF0F7),
                secondary = Muted, surfaceVariant = Color(0xFF273244),
                secondaryContainer = Color(0xFF24483F), onSecondaryContainer = Green
            )) {
                val context = LocalContext.current.applicationContext
                val data by produceState<LearningData?>(null) {
                    value = withContext(Dispatchers.IO) {
                        LearningData(MobileCurriculum.tasks(PracticeCatalog.load(context)),
                            CourseContentStore.load(context), LessonGuides.load(context))
                    }
                }
                val course = data
                if (course == null) {
                    Surface(Modifier.fillMaxSize(), color = Bg) {
                        Box(contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                    }
                } else TrainerApp(db, prefs, course)
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        db.close()
    }
}

data class LearningData(val tasks: List<PracticeTask>, val content: CourseContent, val guides: Map<Int, LessonGuide>)

private enum class Tab(val label: String) { COURSE("Курс"), TASKS("Задачи"), SQL("SQL"), STATS("Прогресс") }
private const val DEFAULT_SQL = "SELECT ticker, name, currency\nFROM instruments\nORDER BY ticker;"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrainerApp(db: SqlDatabase, prefs: SharedPreferences, data: LearningData) {
    val tasks = data.tasks
    val scope = rememberCoroutineScope()
    val states = rememberSaveableStateHolder()
    var tab by rememberSaveable { mutableStateOf(Tab.COURSE) }
    var lessonId by rememberSaveable { mutableStateOf<Int?>(null) }
    var taskId by rememberSaveable { mutableStateOf<Int?>(null) }
    var exampleId by rememberSaveable { mutableStateOf<Int?>(null) }
    var focus by rememberSaveable { mutableStateOf<Int?>(null) }
    var retry by rememberSaveable { mutableStateOf(false) }
    var labs by rememberSaveable { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var updates by remember { mutableStateOf(false) }
    var reset by remember { mutableStateOf(false) }
    var sql by rememberSaveable { mutableStateOf(prefs.getString("editor_sql", DEFAULT_SQL) ?: DEFAULT_SQL) }
    var result by remember { mutableStateOf<QueryResult?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var feedback by remember { mutableStateOf<String?>(null) }
    var running by remember { mutableStateOf(false) }
    var schema by remember { mutableStateOf(emptyList<DatabaseObject>()) }
    var trainingSchema by remember { mutableStateOf(emptyList<DatabaseObject>()) }
    var saved by remember { mutableStateOf(SavedQueryStore.load(prefs)) }
    var drafts by remember { mutableStateOf(PracticeDraftStore.load(prefs)) }
    var history by remember { mutableStateOf(runCatching {
        val json = JSONArray(prefs.getString("history", "[]"))
        (0 until json.length()).map(json::getString)
    }.getOrDefault(emptyList())) }
    var solved by remember { mutableStateOf(prefs.getStringSet("completed_tasks", emptySet())
        .orEmpty().mapNotNull { it.toIntOrNull() }.toSet()) }
    var reviews by remember { mutableStateOf(ReviewStore.load(prefs)) }
    var today by remember { mutableLongStateOf(LocalDate.now().toEpochDay()) }
    val done = remember(solved, tasks) { MobileCurriculum.masteredLessons(tasks, solved) }
    val active = tasks.firstOrNull { it.id == taskId }
    val lesson = lessonId?.let(MobileCurriculum::lesson)
    val example = exampleId?.let(MobileCurriculum::lesson)
    val editor = active != null || example != null || tab == Tab.SQL
    val ime = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val snack = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        trainingSchema = db.trainingSchema()
        try { schema = db.schema() } catch (e: Exception) { snack.showSnackbar(e.message ?: "Ошибка схемы") }
    }
    LaunchedEffect(Unit) {
        while (true) {
            today = LocalDate.now().toEpochDay()
            delay(60_000)
        }
    }
    LaunchedEffect(solved) {
        prefs.edit().putStringSet("completed_tasks", solved.map(Int::toString).toSet()).apply()
    }
    LaunchedEffect(reviews) { ReviewStore.save(prefs, reviews) }
    LaunchedEffect(history) { prefs.edit().putString("history", JSONArray(history).toString()).apply() }
    LaunchedEffect(saved) { SavedQueryStore.save(prefs, saved) }
    LaunchedEffect(drafts) { delay(350); PracticeDraftStore.save(prefs, drafts) }
    DisposableEffect(prefs) {
        onDispose { PracticeDraftStore.save(prefs, drafts) }
    }

    fun clearOutput() { result = null; feedback = null; error = null }
    fun edit(text: String) {
        if (text == sql) return
        sql = text
        clearOutput()
        when {
            taskId != null && !retry -> drafts = drafts + (taskId!! to text)
            taskId == null && exampleId == null -> prefs.edit().putString("editor_sql", text).apply()
        }
    }
    fun go(destination: Tab) {
        tab = destination
        lessonId = null
        taskId = null
        exampleId = null
        focus = null
        labs = false
        retry = false
        sql = prefs.getString("editor_sql", DEFAULT_SQL) ?: DEFAULT_SQL
        clearOutput()
    }
    fun list(id: Int) { go(Tab.TASKS); focus = id }
    fun open(task: PracticeTask, review: Boolean = false) {
        val origin = tab
        go(if (review && origin == Tab.STATS) Tab.STATS else Tab.TASKS)
        taskId = task.id
        retry = review
        sql = if (review) "" else drafts[task.id] ?: task.starter
    }
    fun nextLesson(id: Int) {
        go(Tab.COURSE)
        lessonId = MobileCurriculum.nextUnfinishedLesson(id, tasks, solved)?.id
            ?: MobileCurriculum.firstUnfinishedLesson(tasks, solved)?.id
    }
    fun startTasks(id: Int) {
        val next = MobileCurriculum.nextUnsolvedTaskOfLesson(id, tasks, solved)
        if (next != null) open(next) else list(id)
    }
    fun back() {
        when {
            running -> Unit
            labs -> labs = false
            lessonId != null -> lessonId = null
            example != null -> { go(Tab.COURSE); lessonId = example.id }
            active != null -> if (retry && tab == Tab.STATS) go(Tab.STATS) else list(active.lessonId)
            focus != null -> go(Tab.TASKS)
            else -> go(Tab.COURSE)
        }
    }
    fun schedule(id: Int) { reviews = reviews + (id to Review.tomorrow(today)) }
    fun execute(check: Boolean) {
        if (running) return
        val submitted = sql
        running = true
        clearOutput()
        scope.launch {
            try {
                if (check && active != null) {
                    val assessment = db.assess(submitted, active.expectedSql)
                    result = assessment.actual
                    feedback = assessment.feedback
                    if (assessment.correct) {
                        val wasMastered = active.lessonId in done
                        solved = solved + active.id
                        reviews[active.id]?.let { reviews = reviews + (active.id to it.passed(today)) }
                        if (!wasMastered && active.lessonId in MobileCurriculum.masteredLessons(tasks, solved)) {
                            feedback = "Верно! Все основные задачи урока решены."
                        }
                    } else schedule(active.id)
                } else if (active != null || example != null) {
                    result = db.preview(submitted)
                } else {
                    result = db.run(submitted)
                    schema = db.schema()
                }
                history = (listOf(submitted) + history.filterNot { it == submitted }).take(50)
            } catch (e: Exception) {
                if (check && active != null) schedule(active.id)
                error = e.message ?: "Ошибка SQL"
            } finally { running = false }
        }
    }
    val canBack = labs || lesson != null || active != null || example != null || tab != Tab.COURSE
    BackHandler(enabled = canBack) { back() }
    Scaffold(
        containerColor = Bg,
        snackbarHost = { SnackbarHost(snack) },
        topBar = {
            if (!ime) TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (!canBack) {
                            Image(painterResource(R.drawable.sql_slime), null, Modifier.size(36.dp))
                            Spacer(Modifier.width(10.dp))
                        }
                        Text(when {
                            labs -> "Лаборатория"
                            lesson != null -> "Урок ${lesson.number}"
                            active != null -> if (retry) "Повторение" else "Практика"
                            example != null -> "Пример из урока"
                            tab == Tab.COURSE -> "SQL Trainer"
                            else -> tab.label
                        }, style = MaterialTheme.typography.titleLarge)
                    }
                },
                navigationIcon = { if (canBack) IconButton(enabled = !running, onClick = ::back) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "Назад")
                } },
                actions = {
                    if (!labs && active != null && lesson != null) TextButton(onClick = ::back) { Text("К задаче") }
                    if (!labs && active != null && lesson == null) TextButton(enabled = !running,
                        onClick = { lessonId = active.lessonId }) { Text("К теории") }
                    Box {
                        IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "Настройки") }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(text = { Text("SQL Trainer ${BuildConfig.VERSION_NAME}" + if (BuildConfig.APPLICATION_ID.endsWith(".preview")) " · Preview" else "") },
                                enabled = false, onClick = {})
                            if (!labs) DropdownMenuItem(text = { Text("Лаборатория изменений") }, enabled = !running,
                                onClick = { menu = false; labs = true })
                            DropdownMenuItem(text = { Text("Проверить обновления") }, onClick = { menu = false; updates = true })
                            DropdownMenuItem(text = { Text("Сбросить базу редактора") }, enabled = !running,
                                onClick = { menu = false; reset = true })
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Bg)
            )
        },
        bottomBar = {
            if (!ime && !labs && lesson == null && active == null && example == null) {
                NavigationBar(containerColor = Panel) {
                    Tab.entries.forEachIndexed { index, dest ->
                        NavigationBarItem(selected = tab == dest, enabled = !running,
                            onClick = { if (tab != dest || focus != null) go(dest) },
                            icon = { Icon(listOf(Icons.Default.School, Icons.Default.FitnessCenter, Icons.Default.Code,
                                Icons.Default.Insights)[index], null) },
                            label = { Text(dest.label) })
                    }
                }
            }
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when {
                labs -> LabsScreen(prefs)
                lesson != null -> states.SaveableStateProvider("lesson-${lesson.id}") {
                    LessonScreen(lesson, data.guides.getValue(lesson.id), data.content.detail.getValue(lesson.id),
                        data.content.syntax.getValue(lesson.id), MobileCurriculum.core(tasks, lesson.id), solved,
                        db,
                        onTry = { text ->
                            go(Tab.COURSE)
                            exampleId = lesson.id
                            sql = text
                        },
                        onPractice = { task -> open(task, task.id in solved) },
                        onList = { list(lesson.id) }, onContinue = { nextLesson(lesson.id) })
                }
                editor -> key(taskId, exampleId, retry) {
                    val group = active?.let { PracticePath.forLesson(tasks, it.lessonId) }.orEmpty()
                    val position = group.indexOfFirst { it.id == active?.id }
                    EditorScreen(
                        sql = sql, onSql = ::edit, result = result, error = error, onDismissError = { error = null },
                        running = running, history = history, task = active, exampleLesson = example,
                        onReturnExampleLesson = ::back, onStartExampleTasks = { example?.let { startTasks(it.id) } },
                        feedback = feedback, onDismissFeedback = { feedback = null },
                        schema = if (active != null || example != null) trainingSchema else schema,
                        savedQueries = saved, onSave = { query ->
                            saved = (listOf(query) + saved.filterNot { it.name.equals(query.name, true) }).take(100)
                        },
                        onDeleteSaved = { name -> saved = saved.filterNot { it.name == name } },
                        onHistory = ::edit, onRun = { execute(false) }, onCheck = { execute(true) },
                        onSolution = { active?.let { schedule(it.id) } },
                        onNextTask = {
                            if (active != null) {
                                val next = MobileCurriculum.nextUnsolvedTaskOfLesson(active.lessonId, tasks, solved)
                                when {
                                    retry && tab == Tab.STATS -> go(Tab.STATS)
                                    !active.required || retry -> list(active.lessonId)
                                    next != null -> open(next)
                                    else -> nextLesson(active.lessonId)
                                }
                            }
                        },
                        previousTask = group.getOrNull(position - 1), nextTask = group.getOrNull(position + 1),
                        taskNumber = position + 1, taskCount = group.size,
                        onNavigateTask = { if (!running) open(it) },
                        onTaskList = { if (!running && active != null) list(active.lessonId) }
                    )
                }
                tab == Tab.COURSE -> states.SaveableStateProvider("course") {
                    CourseScreen(tasks, solved, done, reviews.values.count { it.dueDay <= today },
                        { lessonId = it.id }, ::list, { go(Tab.STATS) }, { labs = true })
                }
                tab == Tab.TASKS -> states.SaveableStateProvider("list-$focus") {
                    PracticeScreen(tasks, solved, done, focus, { open(it, it.id in solved) }, { lessonId = it.id })
                }
                else -> ProgressScreen(done, solved, tasks, reviews, today,
                    { lessonId = it.id }, { open(it, true) }, {
                        solved = emptySet()
                        reviews = emptyMap()
                        history = emptyList()
                        prefs.edit().remove("labs").apply()
                    }) {
                    ProgressTransfer(prefs, tasks, solved, reviews) { incoming ->
                        solved = solved + incoming.solved
                        reviews = incoming.reviews + reviews
                    }
                }
            }
        }
    }
    if (updates) GithubUpdateDialog { updates = false }
    if (reset) AlertDialog(
        onDismissRequest = { reset = false }, title = { Text("Восстановить исходную базу?") },
        text = { Text("Изменения в свободном редакторе и созданные таблицы будут удалены. Прогресс и сохранённые запросы останутся.") },
        confirmButton = { TextButton(onClick = {
            reset = false
            running = true
            scope.launch {
                try {
                    db.reset()
                    schema = db.schema()
                    if (tab == Tab.SQL) clearOutput()
                    scope.launch { snack.showSnackbar("База восстановлена") }
                } catch (e: Exception) { snack.showSnackbar(e.message ?: "Ошибка сброса") }
                finally { running = false }
            }
        }) { Text("Восстановить") } },
        dismissButton = { TextButton(onClick = { reset = false }) { Text("Отмена") } }
    )
}
