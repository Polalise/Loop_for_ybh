/*
 * Copyright (C) 2016-2025 Álinson Santos Xavier <git@axavier.org>
 *
 * This file is part of Loop Habit Tracker.
 *
 * Loop Habit Tracker is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by the
 * Free Software Foundation, either version 3 of the License, or (at your
 * option) any later version.
 *
 * Loop Habit Tracker is distributed in the hope that it will be useful, but
 * WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY
 * or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for
 * more details.
 *
 * You should have received a copy of the GNU General Public License along
 * with this program. If not, see <http://www.gnu.org/licenses/>.
 */
package org.isoron.uhabits.utils

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.util.Log
import androidx.documentfile.provider.DocumentFile
import org.isoron.platform.time.DateFormats.Companion.getBackupDateFormat
import org.isoron.uhabits.HabitsApplication.Companion.isTestMode
import org.isoron.uhabits.HabitsDatabaseOpener
import org.isoron.uhabits.core.DATABASE_FILENAME
import org.isoron.uhabits.core.DATABASE_VERSION
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.text.SimpleDateFormat

object DatabaseUtils {
    private var opener: HabitsDatabaseOpener? = null

    @JvmStatic
    fun getDatabaseFile(context: Context): File {
        val databaseFilename = databaseFilename
        val root = context.filesDir.path
        return File("$root/../databases/$databaseFilename")
    }

    private val databaseFilename: String
        get() {
            var databaseFilename: String = DATABASE_FILENAME
            if (isTestMode()) databaseFilename = "test.db"
            return databaseFilename
        }

    fun initializeDatabase(context: Context?) {
        opener = HabitsDatabaseOpener(
            context!!,
            databaseFilename,
            DATABASE_VERSION
        )
    }

    @JvmStatic
    @Throws(IOException::class)
    fun saveDatabaseCopy(context: Context, dir: File): String {
        val dateFormat: SimpleDateFormat = getBackupDateFormat()
        val date = dateFormat.format(System.currentTimeMillis())
        val namedCopy = File(dir, "Loop Habits Backup $date.db")
        val dbCopy = if (namedCopy.createNewFile()) namedCopy else File.createTempFile("Loop Habits Backup $date-", ".db", dir)
        try {
            withStableDatabase(context) { source -> source.copyTo(dbCopy, overwrite = true) }
        } catch (e: Exception) {
            dbCopy.delete()
            throw e
        }
        return dbCopy.absolutePath
    }

    @JvmStatic
    @Throws(IOException::class)
    fun saveDatabaseCopy(context: Context, dir: DocumentFile): String {
        val dateFormat: SimpleDateFormat = getBackupDateFormat()
        val date = dateFormat.format(System.currentTimeMillis())
        val file = dir.createFile("application/octet-stream", "Loop Habits Backup $date.db")
            ?: throw IOException("Unable to create backup file")
        Log.i("DatabaseUtils", "Writing: ${file.uri}")
        try {
            withStableDatabase(context) { db ->
                FileInputStream(db).use { input ->
                    val outputStream = context.contentResolver.openOutputStream(file.uri)
                        ?: throw IOException("Unable to open backup output stream")
                    outputStream.use { output -> input.copyTo(output) }
                }
            }
        } catch (e: Exception) {
            file.delete()
            throw e
        }
        return file.uri.toString()
    }

    private fun withStableDatabase(context: Context, copy: (File) -> Unit) {
        val database = openDatabase()
        // WAL is disabled by HabitsDatabaseOpener. Holding the writer lock keeps
        // the main database file stable until the export stream is closed.
        database.beginTransaction()
        try {
            copy(getDatabaseFile(context))
            database.setTransactionSuccessful()
        } finally {
            database.endTransaction()
        }
    }

    fun openDatabase(): SQLiteDatabase {
        checkNotNull(opener)
        return opener!!.writableDatabase
    }
}
