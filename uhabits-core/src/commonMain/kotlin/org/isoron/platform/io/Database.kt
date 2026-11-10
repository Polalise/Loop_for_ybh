package org.isoron.platform.io

import org.isoron.uhabits.core.database.SQLParser

enum class StepResult { ROW, DONE }

interface PreparedStatement {
    fun step(): StepResult
    fun getInt(index: Int): Int
    fun getLong(index: Int): Long
    fun getReal(index: Int): Double
    fun getText(index: Int): String
    fun getIntOrNull(index: Int): Int?
    fun getLongOrNull(index: Int): Long?
    fun getRealOrNull(index: Int): Double?
    fun getTextOrNull(index: Int): String?
    fun bindInt(index: Int, value: Int)
    fun bindLong(index: Int, value: Long)
    fun bindReal(index: Int, value: Double)
    fun bindText(index: Int, value: String)
    fun bindNull(index: Int)
    fun reset()
    fun finalize()
}

interface Database {
    fun prepareStatement(sql: String): PreparedStatement
    fun close()

    /**
     * Runs one INSERT and returns its row ID. A platform whose database is shared by several threads
     * overrides this so another thread's insert can never be read back as this one's ID.
     */
    fun insert(sql: String, bind: (PreparedStatement) -> Unit): Long = withStatement(sql) { stmt ->
        bind(stmt)
        stmt.step()
        queryLong("SELECT last_insert_rowid()")
    }
}

interface DatabaseOpener {
    fun open(path: String): Database
}

/**
 * Runs [block] with a statement that belongs to this call only, and always finalizes it.
 * Statements are never shared: background tasks and the main thread may use the same database.
 */
inline fun <T> Database.withStatement(sql: String, block: (PreparedStatement) -> T): T {
    val stmt = prepareStatement(sql)
    try {
        return block(stmt)
    } finally {
        stmt.finalize()
    }
}

fun Database.run(sql: String) {
    withStatement(sql) { it.step() }
}

fun Database.run(sql: String, bind: PreparedStatement.() -> Unit) {
    withStatement(sql) { stmt ->
        stmt.bind()
        stmt.step()
    }
}

fun Database.queryInt(sql: String): Int = withStatement(sql) { stmt ->
    stmt.step()
    stmt.getInt(0)
}

fun Database.queryLong(sql: String): Long = withStatement(sql) { stmt ->
    stmt.step()
    stmt.getLong(0)
}

fun Database.getVersion(): Int {
    return queryInt("PRAGMA user_version")
}

fun Database.setVersion(v: Int) {
    run("PRAGMA user_version = $v")
}

fun Database.begin() {
    run("BEGIN")
}

fun Database.commit() {
    run("COMMIT")
}

fun Database.rollback() {
    run("ROLLBACK")
}

inline fun Database.query(
    sql: String,
    vararg params: String,
    block: (PreparedStatement) -> Unit
) {
    withStatement(sql) { stmt ->
        for (i in params.indices) {
            stmt.bindText(i + 1, params[i])
        }
        while (stmt.step() == StepResult.ROW) {
            block(stmt)
        }
    }
}

inline fun <T> Database.querySingle(
    sql: String,
    vararg params: String,
    block: (PreparedStatement) -> T
): T? = withStatement(sql) { stmt ->
    for (i in params.indices) {
        stmt.bindText(i + 1, params[i])
    }
    if (stmt.step() == StepResult.ROW) block(stmt) else null
}

suspend fun Database.migrateTo(targetVersion: Int, loadMigrationSQL: suspend (Int) -> String) {
    val currentVersion = getVersion()
    if (currentVersion >= targetVersion) return
    for (v in (currentVersion + 1)..targetVersion) {
        val commands = SQLParser.parse(loadMigrationSQL(v))
        for (cmd in commands) run(cmd)
        setVersion(v)
    }
}
