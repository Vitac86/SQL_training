package ru.sqltraining.app

import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable

/** Keep the task, lesson example and free SQL independent, including their last checks. */
internal class EditorSession(initialSql: String) {
    var sql by mutableStateOf(initialSql)
    var result by mutableStateOf<QueryResult?>(null)
    var error by mutableStateOf<String?>(null)
    var feedback by mutableStateOf<String?>(null)

    fun clearOutput() {
        result = null
        feedback = null
        error = null
    }

    companion object {
        // Never put potentially large result tables in Android's saved-state bundle.
        val saver = listSaver<EditorSession, String>(
            save = { listOf(it.sql, it.feedback.orEmpty(), it.error.orEmpty()) },
            restore = { values ->
                EditorSession(values[0]).apply {
                    feedback = values[1].ifEmpty { null }
                    error = values[2].ifEmpty { null }
                }
            }
        )
    }
}

@Composable
internal fun rememberEditorSession(route: Any?, initial: () -> String): EditorSession =
    // The saved key must include the route. Android can save the new navigation
    // state before Compose has rendered the destination's editor.
    key(route) { rememberSaveable(saver = EditorSession.saver) { EditorSession(initial()) } }
