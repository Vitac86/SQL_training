package ru.sqltraining.app

import android.content.Context
import android.database.Cursor
import android.database.SQLException
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.os.CancellationSignal
import android.os.Handler
import android.os.Looper
import android.os.OperationCanceledException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class QueryResult(
    val columns: List<String>,
    val rows: List<List<String?>>,
    val message: String,
    val elapsedMs: Long,
    val statementsExecuted: Int = 1
)

data class DatabaseObject(val name: String, val columns: List<String>)

data class AssessmentResult(
    val actual: QueryResult,
    val correct: Boolean,
    val feedback: String
)

class SqlDatabase(context: Context) : SQLiteOpenHelper(context, "sql_trainer.db", null, 1) {
    private val app = context.applicationContext
    private val seed by lazy { assetStatements("seed.sql") }
    private val variant by lazy { assetStatements("assessment_variant.sql") }
    private val timer = Handler(Looper.getMainLooper())

    // Both assets contain one statement per line. No user SQL enters this loader.
    private fun assetStatements(name: String) = app.assets.open(name).bufferedReader().useLines { lines ->
        lines.map(String::trim).filter { it.isNotEmpty() && !it.startsWith("--") }.toList()
    }

    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        db.setForeignKeyConstraintsEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) = createFixture(db)

    private fun createFixture(db: SQLiteDatabase) {
        createTables(db)
        populate(db, seed)
    }

    private fun createTables(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE instruments(instrument_id INTEGER PRIMARY KEY,ticker TEXT NOT NULL UNIQUE,name TEXT NOT NULL,asset_class TEXT NOT NULL,currency TEXT NOT NULL)")
        db.execSQL("CREATE TABLE accounts(account_id INTEGER PRIMARY KEY,account_name TEXT NOT NULL UNIQUE,strategy TEXT NOT NULL,risk_limit_rub NUMERIC NOT NULL CHECK(risk_limit_rub>0))")
        db.execSQL("CREATE TABLE trades(trade_id INTEGER PRIMARY KEY,trade_date TEXT NOT NULL,account_id INTEGER NOT NULL REFERENCES accounts(account_id),instrument_id INTEGER NOT NULL REFERENCES instruments(instrument_id),side TEXT NOT NULL CHECK(side IN ('BUY','SELL')),quantity INTEGER NOT NULL CHECK(quantity>0),price NUMERIC NOT NULL CHECK(price>0),commission NUMERIC NOT NULL CHECK(commission>=0))")
        db.execSQL("CREATE TABLE daily_prices(price_date TEXT NOT NULL,instrument_id INTEGER NOT NULL REFERENCES instruments(instrument_id),close_price NUMERIC NOT NULL CHECK(close_price>0),volume INTEGER NOT NULL CHECK(volume>=0),PRIMARY KEY(price_date,instrument_id))")
        db.execSQL("CREATE TABLE liquidity(price_date TEXT NOT NULL,instrument_id INTEGER NOT NULL REFERENCES instruments(instrument_id),turnover_rub NUMERIC NOT NULL CHECK(turnover_rub>=0),trades_count INTEGER NOT NULL CHECK(trades_count>=0),bid_ask_spread_bps NUMERIC NOT NULL CHECK(bid_ask_spread_bps>=0),PRIMARY KEY(price_date,instrument_id))")
    }

    private fun populate(db: SQLiteDatabase, statements: List<String>) {
        db.beginTransaction()
        try {
            statements.forEach(db::execSQL)
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {}

    suspend fun schema(): List<DatabaseObject> = withContext(Dispatchers.IO) {
        schemaOf(readableDatabase)
    }

    /** Independent of any tables edited or deleted in the sandbox. */
    suspend fun trainingSchema(): List<DatabaseObject> = withContext(Dispatchers.IO) {
        SQLiteDatabase.create(null).use { db ->
            createTables(db)
            schemaOf(db)
        }
    }

    private fun schemaOf(db: SQLiteDatabase): List<DatabaseObject> {
        val objects = mutableListOf<String>()
        db.rawQuery(
            "SELECT name FROM sqlite_master WHERE type IN ('table','view') AND name NOT LIKE 'sqlite_%' AND name <> 'android_metadata' ORDER BY name",
            null
        ).use { cursor ->
            while (cursor.moveToNext()) objects.add(cursor.getString(0))
        }
        return objects.map { name ->
            val safe = name.replace("\"", "\"\"")
            val columns = mutableListOf<String>()
            db.rawQuery("PRAGMA table_info(\"$safe\")", null).use { cursor ->
                val nameIndex = cursor.getColumnIndexOrThrow("name")
                while (cursor.moveToNext()) columns.add(cursor.getString(nameIndex))
            }
            DatabaseObject(name, columns)
        }
    }

    suspend fun run(raw: String): QueryResult = withContext(Dispatchers.IO) {
        val started = System.nanoTime()
        val statements = SqlScriptParser.split(TsqlLiteAdapter.prepare(raw)).map(TsqlLiteAdapter::convert)
        require(statements.isNotEmpty()) { "Введите SQL-запрос." }
        val db = writableDatabase
        var columns = emptyList<String>()
        var rows = emptyList<List<String?>>()
        var message = "Команда выполнена."
        var count = 0
        try {
            for (sql in statements) {
                val first = Regex("""^[A-Za-z]+""").find(sql)?.value?.uppercase() ?: ""
                when (first) {
                    "BEGIN" -> {
                        require(!db.inTransaction()) { "Вложенные транзакции не поддерживаются." }
                        db.beginTransaction()
                        message = "Транзакция начата."
                        columns = emptyList(); rows = emptyList()
                    }
                    "COMMIT", "END" -> {
                        require(db.inTransaction()) { "Нет транзакции для COMMIT." }
                        db.setTransactionSuccessful()
                        db.endTransaction()
                        message = "Транзакция зафиксирована."
                        columns = emptyList(); rows = emptyList()
                    }
                    "ROLLBACK" -> {
                        require(db.inTransaction()) { "Нет транзакции для ROLLBACK." }
                        db.endTransaction()
                        message = "Транзакция отменена."
                        columns = emptyList(); rows = emptyList()
                    }
                    "SELECT", "WITH", "PRAGMA", "EXPLAIN", "VALUES" -> {
                        val result = query(db, sql).result(started)
                        columns = result.columns
                        rows = result.rows
                        message = result.message
                    }
                    else -> {
                        db.execSQL(sql)
                        columns = emptyList(); rows = emptyList()
                        message = "Команда выполнена."
                    }
                }
                count++
            }
            if (db.inTransaction()) {
                db.endTransaction()
                message = "Незавершённая транзакция автоматически отменена. Добавь COMMIT или ROLLBACK."
            }
            QueryResult(columns, rows, message, (System.nanoTime() - started) / 1_000_000, count)
        } catch (error: Exception) {
            if (db.inTransaction()) db.endTransaction()
            if (error is SQLException) throw IllegalArgumentException(SqlErrors.explain(error.message.orEmpty()), error)
            throw error
        }
    }

    /** Read-only exercises and examples share the exact same disposable data. */
    private suspend fun <T> onTrainingCopy(block: (SQLiteDatabase) -> T): T = withContext(Dispatchers.IO) {
        SQLiteDatabase.create(null).use { db ->
            db.setForeignKeyConstraintsEnabled(true)
            createFixture(db)
            db.execSQL("PRAGMA query_only=ON")
            try {
                block(db)
            } catch (error: SQLException) {
                throw IllegalArgumentException(SqlErrors.explain(error.message.orEmpty()), error)
            }
        }
    }

    suspend fun preview(raw: String): QueryResult {
        val sql = SqlScriptParser.readOnlyStatement(raw)
        return onTrainingCopy { db ->
            val started = System.nanoTime()
            query(db, sql).result(started)
        }
    }

    suspend fun assess(userSql: String, expectedSql: String): AssessmentResult {
        val submitted = SqlScriptParser.readOnlyStatement(userSql)
        val reference = SqlScriptParser.readOnlyStatement(expectedSql)
        return onTrainingCopy { db ->
            val started = System.nanoTime()
            val actual = query(db, submitted)
            val result = actual.result(started)
            fun checkAnswer(table: SqlTable): String? {
                if (table.rows.size > MAX_ROWS) {
                    return "Запрос вернул больше $MAX_ROWS строк. Проверь отбор строк и условия соединения таблиц."
                }
                return SqlGrader.difference(query(db, reference), table, reference, submitted)
            }
            val issue = checkAnswer(actual)
            if (issue != null) return@onTrainingCopy AssessmentResult(result, false, issue)

            // A query that returns a memorized count or a single known inactive
            // account must also work when the data changes. For an unordered
            // LIMIT there is no uniquely defined sample to check a second time.
            if (SqlScriptParser.checkOnVariant(reference)) {
                db.execSQL("PRAGMA query_only=OFF")
                populate(db, variant)
                db.execSQL("PRAGMA query_only=ON")
                val difference = checkAnswer(query(db, submitted))
                if (difference != null) {
                    return@onTrainingCopy AssessmentResult(
                        result, false, "На исходных данных ответ верный. На другом наборе с новыми счетами " +
                            "и сделками есть расхождение. $difference"
                    )
                }
            }
            AssessmentResult(result, true, "Верно! Результат совпадает с эталоном.")
        }
    }

    /** Android's SQLiteCursor can compute the full count even for the first row.
     * Cancel expensive sorts, accidental Cartesian products and runaway CTEs. */
    private fun query(db: SQLiteDatabase, sql: String): SqlTable {
        val signal = CancellationSignal()
        val cancel = Runnable { signal.cancel() }
        timer.postDelayed(cancel, 5_000L)
        try {
            return db.rawQuery(sql, null, signal).use { cursor ->
                val columns = (0 until cursor.columnCount).map(cursor::getColumnName)
                val rows = ArrayList<List<Any?>>()
                while (rows.size <= MAX_ROWS && cursor.moveToNext()) {
                    rows += columns.indices.map { i ->
                        when (cursor.getType(i)) {
                            Cursor.FIELD_TYPE_NULL -> null
                            Cursor.FIELD_TYPE_INTEGER -> cursor.getLong(i)
                            Cursor.FIELD_TYPE_FLOAT -> cursor.getDouble(i)
                            Cursor.FIELD_TYPE_STRING -> cursor.getString(i)
                            else -> throw IllegalArgumentException("Двоичные данные можно вывести через hex(поле).")
                        }
                    }
                }
                SqlTable(columns, rows)
            }
        } catch (error: OperationCanceledException) {
            throw IllegalArgumentException(
                "Запрос остановлен через 5 секунд. Проверь условия JOIN и завершение рекурсии. Попробуй ограничить выборку.",
                error
            )
        } catch (error: SQLException) {
            // Older Android releases can ship a SQLite build without OVER.
            // Diagnose only a failed query, so syntax mistakes on recent builds
            // still show the original SQLite error.
            if (SqlScriptParser.usesWindow(sql) && !supportsWindows(db)) {
                throw IllegalArgumentException(
                    "SQLite на этом устройстве не поддерживает оконные функции. " +
                        "Для OVER нужен SQLite 3.25 или новее. Пример для SQL Server можно выполнить в SSMS.",
                    error
                )
            }
            throw error
        } finally {
            timer.removeCallbacks(cancel)
        }
    }

    private fun supportsWindows(db: SQLiteDatabase): Boolean = try {
        db.rawQuery("SELECT ROW_NUMBER() OVER ()", null).use { it.moveToFirst() }
    } catch (_: SQLException) {
        false
    }

    private fun SqlTable.result(started: Long) = QueryResult(
        columns = columns,
        rows = rows.take(MAX_ROWS).map { row -> row.map { it?.toString() } },
        message = if (rows.size > MAX_ROWS) "Показаны первые $MAX_ROWS строк." else "Получено строк: ${rows.size}",
        elapsedMs = (System.nanoTime() - started) / 1_000_000
    )

    private companion object {
        const val MAX_ROWS = 500
    }

    suspend fun reset() = withContext(Dispatchers.IO) {
        close()
        if (app.getDatabasePath("sql_trainer.db").exists()) {
            check(app.deleteDatabase("sql_trainer.db")) { "Не удалось удалить учебную базу." }
        }
        writableDatabase
    }
}
