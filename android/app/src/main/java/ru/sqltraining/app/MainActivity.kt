package ru.sqltraining.app

import android.content.SharedPreferences
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.compose.ui.text.style.TextOverflow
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
import androidx.compose.ui.platform.LocalConfiguration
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

private const val DEFAULT_SQL = "SELECT ticker, name, currency\nFROM instruments\nORDER BY ticker;"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrainerApp(db: SqlDatabase, prefs: SharedPreferences, data: LearningData) {
    val tasks = data.tasks
    val scope = rememberCoroutineScope()
    val states = rememberSaveableStateHolder()
    var nav by rememberSaveable { mutableStateOf(StudyNavigation()) }
    val tab = nav.tab
    val page = nav.current
    val labs = page is Page.Labs
    val lesson = (page as? Page.LessonPage)?.let { MobileCurriculum.lesson(it.id) }
    val focus = (page as? Page.TaskList)?.lessonId
    val taskPage = nav.task
    val examplePage = nav.example
    val assigned = taskPage?.let { t -> tasks.first { it.id == t.id } }
    val active = assigned.takeIf { page is Page.Task }
    val reference = lesson != null && assigned != null
    val example = (page as? Page.Example)?.let { MobileCurriculum.lesson(it.lessonId) }
    val retry = taskPage?.review == true
    val canBack = nav.canBack
    val examples = remember { mutableStateMapOf<Int, QueryResult>() }
    var menu by remember { mutableStateOf(false) }
    var updates by remember { mutableStateOf(false) }
    var reset by remember { mutableStateOf(false) }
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
    var lastDraft by remember { mutableIntStateOf(prefs.getInt("last_draft", -1)) }
    var lastLesson by remember { mutableIntStateOf(prefs.getInt("last_lesson", -1)) }
    val resumeTask = tasks.firstOrNull { it.id == lastDraft && it.id !in solved && !drafts[it.id].isNullOrBlank() }
    val resumeLesson = MobileCurriculum.courseLessons().firstOrNull { it.id == lastLesson && it.id !in done }
    val freeSession = rememberEditorSession("free") { prefs.getString("editor_sql", DEFAULT_SQL) ?: DEFAULT_SQL }
    val taskSession = rememberEditorSession(taskPage) {
        if (assigned == null || retry) "" else drafts[assigned.id] ?: assigned.starter
    }
    val exampleSession = rememberEditorSession(examplePage) {
        if (examplePage == null || examplePage.blank) "" else data.content.syntax.getValue(examplePage.lessonId).androidSql
    }
    val session = when {
        example != null -> exampleSession
        active != null -> taskSession
        else -> freeSession
    }
    val editor = active != null || example != null || (page == null && tab == Tab.SQL)
    val ime = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val compactHeader = LocalConfiguration.current.screenWidthDp / LocalDensity.current.fontScale < 300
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
    // Flush pending edits when Android backgrounds the activity during the debounce window.
    val lifecycle = (LocalContext.current as? LifecycleOwner)?.lifecycle
    DisposableEffect(prefs, lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) PracticeDraftStore.save(prefs, drafts)
        }
        lifecycle?.addObserver(observer)
        onDispose {
            lifecycle?.removeObserver(observer)
            PracticeDraftStore.save(prefs, drafts)
        }
    }
    LaunchedEffect(lesson, reference) {
        if (lesson != null && !reference) {
            lastLesson = lesson.id
            prefs.edit().putInt("last_lesson", lesson.id).apply()
        }
    }

    fun edit(text: String) {
        if (text == session.sql || running) return
        session.sql = text
        session.clearOutput()
        if (active != null && !retry) {
            drafts = drafts + (active.id to text)
            if (lastDraft != active.id) {
                lastDraft = active.id
                prefs.edit().putInt("last_draft", lastDraft).apply()
            }
        } else if (session === freeSession) {
            prefs.edit().putString("editor_sql", text).apply()
        }
    }
    fun navigate(destination: StudyNavigation) {
        if (running || nav == destination) return
        if (nav.task != destination.task) states.removeState("task-editor-${nav.task?.id}")
        if (nav.example != destination.example) states.removeState("example-editor")
        nav = destination
    }
    fun go(destination: Tab) = navigate(StudyNavigation(destination))
    fun openLesson(unit: Lesson) = navigate(nav.push(Page.LessonPage(unit.id)))
    fun open(task: PracticeTask, review: Boolean = task.id in solved) =
        navigate(nav.practice(task.id, review))
    fun nextLesson(id: Int) {
        val next = MobileCurriculum.nextUnfinishedLesson(id, tasks, solved)
            ?: MobileCurriculum.firstUnfinishedLesson(tasks, solved)
        navigate(nav.advance(next?.id))
    }
    fun startExampleTasks(id: Int) {
        val material = nav.back()
        if (taskPage != null) {
            navigate(material.back())
            return
        }
        val next = MobileCurriculum.nextUnsolvedTaskOfLesson(id, tasks, solved)
        navigate(if (next == null) material.lessonTasks(id) else material.practice(next.id, false))
    }
    fun back() = navigate(nav.back())
    fun schedule(id: Int) { reviews = reviews + (id to Review.tomorrow(today)) }
    fun execute(check: Boolean) {
        if (running) return
        val submitted = session.sql
        running = true
        session.clearOutput()
        scope.launch {
            try {
                if (check && active != null) {
                    val assessment = db.assess(submitted, active.expectedSql)
                    session.result = assessment.actual
                    session.feedback = assessment.feedback
                    if (assessment.correct) {
                        val wasMastered = active.lessonId in done
                        solved = solved + active.id
                        reviews[active.id]?.let { reviews = reviews + (active.id to it.passed(today)) }
                        if (!wasMastered && active.lessonId in MobileCurriculum.masteredLessons(tasks, solved)) {
                            session.feedback = "Верно! Все основные задачи урока решены."
                        }
                    } else schedule(active.id)
                } else if (active != null || example != null) {
                    session.result = db.preview(submitted)
                } else {
                    session.result = db.run(submitted)
                    schema = db.schema()
                }
                history = (listOf(submitted) + history.filterNot { it == submitted }).take(50)
            } catch (e: Exception) {
                if (check && active != null) schedule(active.id)
                session.error = e.message ?: "Ошибка SQL"
            } finally { running = false }
        }
    }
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
                            active != null && compactHeader -> if (retry) "Повтор" else "Задача"
                            active != null -> if (retry) "Повторение" else "Практика"
                            example != null -> "Пример · урок ${example.number}"
                            focus != null -> "Задачи урока ${MobileCurriculum.number(focus)}"
                            tab == Tab.COURSE -> "SQL Trainer"
                            else -> tab.label
                        }, style = if (compactHeader) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                },
                navigationIcon = { if (canBack) IconButton(enabled = !running, onClick = ::back) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "Назад")
                } },
                actions = {
                    if (reference) TextButton(onClick = ::back) { Text("К задаче") }
                    if (active != null) TextButton(enabled = !running,
                        onClick = { openLesson(MobileCurriculum.lesson(active.lessonId)) }) { Text("К теории") }
                    Box {
                        IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "Настройки") }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(text = { Text("SQL Trainer ${BuildConfig.VERSION_NAME}" + if (BuildConfig.APPLICATION_ID.endsWith(".preview")) " · Preview" else "") },
                                enabled = false, onClick = {})
                            if (canBack) DropdownMenuItem(text = { Text("К программе курса") }, enabled = !running,
                                onClick = { menu = false; go(Tab.COURSE) })
                            if (!labs) DropdownMenuItem(text = { Text("Лаборатория изменений") }, enabled = !running,
                                onClick = { menu = false; navigate(nav.push(Page.Labs)) })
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
            if (!ime && page == null) {
                NavigationBar(containerColor = Panel) {
                    Tab.entries.forEachIndexed { index, dest ->
                        NavigationBarItem(selected = tab == dest, enabled = !running,
                            onClick = { if (tab != dest) go(dest) },
                            icon = { Icon(listOf(Icons.Default.School, Icons.Default.FitnessCenter, Icons.Default.Code,
                                Icons.Default.Insights)[index], null) },
                            label = { Text(dest.label, maxLines = 1, overflow = TextOverflow.Ellipsis) })
                    }
                }
            }
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)) {
            when {
                labs -> LabsScreen(prefs)
                lesson != null -> states.SaveableStateProvider(if (reference) "reference-${lesson.id}" else "lesson-${lesson.id}") {
                    LessonScreen(lesson, data.guides.getValue(lesson.id), data.content.detail.getValue(lesson.id),
                        data.content.syntax.getValue(lesson.id), MobileCurriculum.core(tasks, lesson.id), solved,
                        db, examples, if (reference) assigned else null,
                        onTry = { text -> navigate(nav.push(Page.Example(lesson.id, text.isBlank()))) },
                        onPractice = { task -> open(task) },
                        onList = { navigate(nav.lessonTasks(lesson.id)) }, onContinue = { nextLesson(lesson.id) })
                }
                editor -> states.SaveableStateProvider(when {
                    active != null -> "task-editor-${active.id}"
                    example != null -> "example-editor"
                    else -> "free-editor"
                }) {
                    val group = active?.let { PracticePath.forLesson(tasks, it.lessonId) }.orEmpty()
                    val position = group.indexOfFirst { it.id == active?.id }
                    val next = active?.let { MobileCurriculum.nextUnsolvedTaskOfLesson(it.lessonId, tasks, solved) }
                    val toOrigin = active != null && (retry || !active.required)
                    val origin = nav.beforeTask()
                    val continueLabel = when {
                        toOrigin && origin.current is Page.LessonPage -> "К уроку"
                        toOrigin && origin.fromList -> "К списку задач"
                        toOrigin && origin.tab == Tab.STATS -> "К прогрессу"
                        toOrigin || done.size == MobileCurriculum.courseLessons().size -> "К программе курса"
                        next != null -> "Следующая задача →"
                        else -> "Следующий урок →"
                    }
                    EditorScreen(
                        sql = session.sql, onSql = ::edit, result = session.result, error = session.error, onDismissError = { session.error = null },
                        running = running, history = history, task = active, exampleLesson = example, returnToTask = taskPage != null,
                        onReturnExampleLesson = ::back, onStartExampleTasks = { example?.let { startExampleTasks(it.id) } },
                        feedback = session.feedback, onDismissFeedback = { session.feedback = null },
                        schema = if (active != null || example != null) trainingSchema else schema,
                        savedQueries = saved, onSave = { query ->
                            saved = (listOf(query) + saved.filterNot { it.name.equals(query.name, true) }).take(100)
                        },
                        onDeleteSaved = { name -> saved = saved.filterNot { it.name == name } },
                        onHistory = ::edit, onRun = { execute(false) }, onCheck = { execute(true) },
                        onSolution = { active?.let { schedule(it.id) } },
                        onNextTask = {
                            when {
                                toOrigin -> navigate(origin)
                                next != null -> open(next)
                                active != null -> nextLesson(active.lessonId)
                            }
                        },
                        continueLabel = continueLabel,
                        previousTask = group.getOrNull(position - 1), nextTask = group.getOrNull(position + 1),
                        taskNumber = position + 1, taskCount = group.size,
                        onNavigateTask = { if (!running) open(it) },
                        onTaskList = { if (active != null) navigate(nav.taskList(active.lessonId)) }
                    )
                }
                focus != null || tab == Tab.TASKS -> states.SaveableStateProvider("list-$focus") {
                    PracticeScreen(tasks, solved, done, focus, { open(it) }, ::openLesson) {
                        states.removeState("list-null")
                        go(Tab.TASKS)
                    }
                }
                tab == Tab.COURSE -> states.SaveableStateProvider("course") {
                    CourseScreen(tasks, solved, done, reviews.values.count { it.dueDay <= today },
                        resumeTask, resumeLesson, { open(it) }, ::openLesson, { navigate(nav.lessonTasks(it)) },
                        { go(Tab.STATS) }, { navigate(nav.push(Page.Labs)) })
                }
                else -> states.SaveableStateProvider("progress") {
                    ProgressScreen(done, solved, tasks, reviews, today, ::openLesson, { open(it, true) }, {
                        solved = emptySet()
                        reviews = emptyMap()
                        history = emptyList()
                        lastDraft = -1
                        lastLesson = -1
                        prefs.edit().remove("labs").remove(LAST_LAB_INDEX).remove("last_draft").remove("last_lesson").apply()
                    }) {
                        ProgressTransfer(prefs, tasks, solved, reviews) { incoming ->
                            solved = solved + incoming.solved
                            reviews = incoming.reviews + reviews
                        }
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
                    freeSession.clearOutput()
                    scope.launch { snack.showSnackbar("База восстановлена") }
                } catch (e: Exception) { snack.showSnackbar(e.message ?: "Ошибка сброса") }
                finally { running = false }
            }
        }) { Text("Восстановить") } },
        dismissButton = { TextButton(onClick = { reset = false }) { Text("Отмена") } }
    )
}
