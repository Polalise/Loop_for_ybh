/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.acceptance

import android.content.Context
import android.database.DatabaseErrorHandler
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteFullException
import android.database.sqlite.SQLiteOpenHelper
import android.os.Looper
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import org.isoron.uhabits.meals.MealPayload

// SQLiteOpenHelper has close() on API 28 but does not implement AutoCloseable there.
internal inline fun SQLiteOpenHelper.withTrialDatabase(block: (SQLiteDatabase) -> Unit) {
    try {
        block(writableDatabase)
    } finally {
        close()
    }
}

/** One owner, private synthetic files only. Never accepts an arbitrary path or opens meals.db. */
internal class MealV3Trial private constructor(
    private val context: Context,
    private val largeFixture: Boolean,
    name: String?,
) {
    constructor(context: Context, largeFixture: Boolean = false) : this(context, largeFixture, null)

    companion object {
        fun restart(context: Context, name: String) = MealV3Trial(context, false, name)

        // Never let Android delete a corrupt file, even for diagnostic read-only opens.
        private val preserve = DatabaseErrorHandler { error("Keep the damaged fixture for inspection") }
        // Keep recovery on the same journal mode. Android 9 otherwise enables compatibility WAL.
        val options: SQLiteDatabase.OpenParams = SQLiteDatabase.OpenParams.Builder()
            .setJournalMode("DELETE")
            .setErrorHandler(preserve)
            .build()

        fun readOnly(file: File): SQLiteDatabase =
            SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY, preserve)
    }

    enum class Point { DAY_COLUMN, PHOTO_INSERT, LAST_UPDATE, BEFORE_COMMIT, COMMITTED, REOPENED }
    enum class Recovery { CHECK_CURRENT_COPY, REVIEW_CHANGES, VERIFIED_OLD_COPY }

    init {
        check(context.packageName == "org.isoron.uhabits.quality")
        check(Looper.myLooper() != Looper.getMainLooper())
    }
    val dir: File = if (name == null) {
        Files.createTempDirectory(context.noBackupFilesDir.toPath(), "meal-test-").toFile()
    } else {
        require(name.matches(Regex("meal-test-[0-9]+")))
        File(context.noBackupFilesDir, name).also {
            check(it.isDirectory && it.canonicalFile.parentFile == context.noBackupFilesDir.canonicalFile)
        }
    }
    val current = File(dir, "trial.db")
    val before = File(dir, "original.db")
    private val fresh = File(dir, "new-install")
    private val previous = File(dir, "previous")
    private val opened = File(dir, "reopened")
    private val held = File(dir, "blocked")
    private val drilled = File(dir, "rehearsed")
    private val retired = File(dir, "retired")
    var fault: (Point) -> Unit = {}
    var available: () -> Long = { dir.usableSpace }
    var extraPages: Int? = null
    var fullAt: String? = null
        private set
    var differences: MealV3Rows.Differences? = null
        private set

    private fun closed(file: File) {
        for (suffix in listOf("-wal", "-shm", "-journal")) check(!File(file.path + suffix).exists())
    }

    private fun digest(file: File): ByteArray {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { input ->
            val bytes = ByteArray(65536)
            while (true) {
                val read = input.read(bytes)
                if (read == -1) break
                digest.update(bytes, 0, read)
            }
        }
        return digest.digest()
    }

    private fun copy(source: File, target: File) {
        closed(source)
        closed(target)
        check(target.createNewFile())
        source.inputStream().use { input -> target.outputStream().use { out ->
            input.copyTo(out)
            out.fd.sync()
        } }
        check(digest(source).contentEquals(digest(target)))
    }

    private fun record(file: File, bytes: ByteArray) {
        check(file.createNewFile())
        file.outputStream().use { it.write(bytes); it.fd.sync() }
    }

    private fun read(file: File): SQLiteDatabase {
        closed(file)
        check(file.isFile && file.length() > 0)
        return readOnly(file).apply {
            setForeignKeyConstraintsEnabled(true)
        }
    }

    private fun original(): SQLiteDatabase {
        check(previous.isFile && previous.readBytes().contentEquals(digest(before)))
        return read(before)
    }

    // Crash recovery is restricted to an interrupted trial with a verified, independent original.
    // Never copy a database with an outstanding journal, or remove a journal ourselves.
    private fun recoverJournal() {
        check(!File(current.path + "-wal").exists() && !File(current.path + "-shm").exists())
        check(!opened.exists() && !fresh.exists() && current.isFile)
        original().use { old ->
            check(old.version in 1..2)
            MealV3Rows.verify(old, old.version, largeFixture)
            SQLiteDatabase.openDatabase(current, options).use { db ->
                db.setForeignKeyConstraintsEnabled(true)
                check(db.version == old.version || db.version == 3)
                MealV3Rows.verify(db, db.version, largeFixture, old)
                if (db.version != 3) requireSpace()
            }
        }
    }

    private fun requireSpace() {
        check(available() > Math.addExact(Math.multiplyExact(current.length(), 5L), 4L * 1024 * 1024))
    }

    private fun prepare() {
        closed(current)
        if (!current.exists()) {
            check(!before.exists() && !previous.exists() && !opened.exists())
            check(fresh.createNewFile())
            return
        }
        read(current).use { source ->
            val version = source.version
            MealV3Rows.verify(source, version, largeFixture)
            if (version == 3) {
                if (!fresh.exists() && !retired.exists()) {
                    check(previous.isFile && before.isFile)
                    check(previous.readBytes().contentEquals(digest(before)))
                }
                return
            }
            check(!opened.exists() && !fresh.exists())
            requireSpace()
        }
        if (!before.exists()) {
            check(!previous.exists())
            copy(current, before)
        }
        read(before).use { old ->
            read(current).use { source ->
                check(source.version == old.version && old.version in 1..2)
                MealV3Rows.verify(old, old.version, largeFixture, source)
            }
        }
        if (!previous.exists()) record(previous, digest(before))
        check(previous.readBytes().contentEquals(digest(before)))
    }

    private inner class TrialHelper : SQLiteOpenHelper(context, current.path, 3, options) {
        override fun onConfigure(db: SQLiteDatabase) {
            db.setForeignKeyConstraintsEnabled(true)
            // Bound only this connection to exercise SQLite's own SQLITE_FULL rollback.
            extraPages?.let { extra ->
                val pages = db.compileStatement("PRAGMA page_count").use { it.simpleQueryForLong() }
                check(db.setMaximumSize((pages + extra) * db.pageSize) == (pages + extra) * db.pageSize)
            }
        }

        override fun onCreate(db: SQLiteDatabase) {
            check(fresh.isFile && !previous.exists() && !before.exists() && !opened.exists())
            with(MealV3Rows) {
                db.execSQL(parents)
                db.execSQL(days)
                db.execSQL(meta)
                db.execSQL(children)
                verify(db, 3, largeFixture)
            }
        }

        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
            check(db.inTransaction() && db.version == oldVersion && oldVersion in 1..2 && newVersion == 3)
            original().use { old ->
                check(old.version == oldVersion)
                with(MealV3Rows) {
                    verify(db, oldVersion, largeFixture, old)
                    if (oldVersion == 1) {
                        db.execSQL("ALTER TABLE meals ADD COLUMN day TEXT")
                        fault(Point.DAY_COLUMN)
                        forEachId(db, activeOnly = true) { id ->
                            update(db, "day", parent(db, id).getString("date"), id)
                        }
                        db.execSQL(days)
                    }
                    db.execSQL(children)
                    forEachId(db, activeOnly = true) { id ->
                        val source = parent(db, id)
                        val parts = MealPayload.split(source)
                        if (parts.photo != null) {
                            db.compileStatement("INSERT INTO meal_photos(meal_id,photo) VALUES(?,?)").use { statement ->
                                statement.bindString(1, id)
                                statement.bindString(2, requireNotNull(parts.photo))
                                write("photo") {
                                    check(statement.executeInsert() != -1L)
                                }
                            }
                            fault(Point.PHOTO_INSERT)
                            update(db, "payload", requireNotNull(parts.payload).toString(), id)
                            compare(source, requireNotNull(MealPayload.join(parent(db, id), photo(db, id))))
                        }
                    }
                    fault(Point.LAST_UPDATE)
                    verify(db, 3, largeFixture, old)
                    fault(Point.BEFORE_COMMIT)
                }
            }
        }
    }

    private fun update(db: SQLiteDatabase, column: String, value: String, id: String) {
        db.compileStatement("UPDATE meals SET $column=? WHERE id=?").use {
            it.bindString(1, value)
            it.bindString(2, id)
            write(column) { check(it.executeUpdateDelete() == 1) }
        }
    }

    // A failed ROLLBACK can mask the original SQLiteFullException on older Android versions.
    private inline fun write(field: String, action: () -> Unit) {
        try {
            action()
        } catch (failure: SQLiteFullException) {
            fullAt = field
            throw failure
        }
    }

    /** The only entry point for the fixture. An error blocks implicit retries and all writes. */
    @Synchronized
    fun open(retry: Boolean = false, use: (SQLiteDatabase) -> Unit = {}) {
        check(Looper.myLooper() != Looper.getMainLooper())
        val restarting = held.exists()
        if (restarting) check(retry) else check(held.createNewFile())
        if (restarting && File(current.path + "-journal").exists()) {
            // A non-hot journal can survive a read. Reuse the verified snapshot instead of
            // copying again, and let the next SQLite write transaction handle that journal.
            recoverJournal()
        } else {
            prepare()
        }
        TrialHelper().withTrialDatabase { check(it.version == 3) }
        closed(current)
        fault(Point.COMMITTED)
        TrialHelper().withTrialDatabase { db ->
            check(db.version == 3)
            check(db.compileStatement("PRAGMA foreign_keys").use { it.simpleQueryForLong() } == 1L)
            if (!opened.exists() && (before.exists() || previous.exists())) {
                original().use { old -> MealV3Rows.verify(db, 3, largeFixture, old) }
            } else {
                MealV3Rows.verify(db, 3, largeFixture)
            }
            if (!opened.exists()) record(opened, digest(current))
            check(opened.length() == 32L)
            fault(Point.REOPENED)
            use(db)
        }
        check(held.delete())
    }

    /** Practice reconstruction on new files only. The failed and pre-upgrade files stay in place. */
    @Synchronized
    fun rehearse(noExternalEffectsProven: Boolean): Recovery {
        differences = null
        if (!held.exists()) check(held.createNewFile())
        val attempt = Files.createTempDirectory(dir.toPath(), "recovery-").toFile()
        val latest = File(attempt, "latest.db")
        copy(current, latest)
        read(latest).use { db -> MealV3Rows.verify(db, db.version, largeFixture) }
        if (!before.isFile || !previous.isFile || !previous.readBytes().contentEquals(digest(before))) {
            return Recovery.CHECK_CURRENT_COPY
        }
        if (!noExternalEffectsProven || !opened.isFile || !opened.readBytes().contentEquals(digest(latest))) {
            original().use { old ->
                MealV3Rows.verify(old, old.version, largeFixture)
                read(latest).use { db -> differences = MealV3Rows.differences(old, db, largeFixture) }
            }
            return Recovery.REVIEW_CHANGES
        }
        original().use { old ->
            read(latest).use { db -> MealV3Rows.verify(db, db.version, largeFixture, old) }
            val restored = File(attempt, "restored.db")
            copy(before, restored)
            val legacy = object : SQLiteOpenHelper(context, restored.path, old.version, options) {
                override fun onConfigure(db: SQLiteDatabase) = db.setForeignKeyConstraintsEnabled(true)
                override fun onCreate(db: SQLiteDatabase) = error("Expected an existing copy")
                override fun onUpgrade(db: SQLiteDatabase, from: Int, to: Int) = error("No version changes")
            }
            legacy.withTrialDatabase { candidate ->
                check(candidate.version == old.version)
                MealV3Rows.verify(candidate, candidate.version, largeFixture, old)
            }
            closed(restored)
            closed(latest)
            Files.move(restored.toPath(), latest.toPath(), StandardCopyOption.REPLACE_EXISTING)
            read(latest).use { db ->
                check(db.version == old.version)
                MealV3Rows.verify(db, db.version, largeFixture, old)
            }
            if (!drilled.exists()) record(drilled, digest(current))
        }
        return Recovery.VERIFIED_OLD_COPY
    }

    /** Only the disposable fixture can simulate the user's approval to end the recovery period. */
    @Synchronized
    fun retireOriginal(approved: Boolean, unresolved: Boolean) {
        check(approved && !unresolved && !held.exists())
        closed(current)
        check(opened.isFile && drilled.isFile && drilled.readBytes().contentEquals(digest(current)))
        original().use { old -> read(current).use { db -> MealV3Rows.verify(db, 3, largeFixture, old) } }
        check(before.delete())
        check(retired.createNewFile())
    }
}
