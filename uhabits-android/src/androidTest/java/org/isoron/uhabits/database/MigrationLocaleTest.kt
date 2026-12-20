/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.database

import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.isoron.platform.time.LocalDate
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.HabitsDatabaseOpener
import org.isoron.uhabits.core.DATABASE_VERSION
import org.isoron.uhabits.core.models.Entry
import org.isoron.uhabits.core.models.HabitType
import org.isoron.uhabits.core.models.sqlite.SQLModelFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Locale

class MigrationLocaleTest {
    private val context = ApplicationProvider.getApplicationContext<HabitsApplication>()
    private val app get() = context.component
    private val arabic = Locale.forLanguageTag("ar-u-nu-arab")

    @Test
    fun createsWithLatinDigits() = verifyCreation(Locale.US, "09")

    @Test
    fun createsWithArabicDigits() = verifyCreation(arabic, "٠٩")

    @Test
    fun restoresWithLatinDigits() = verifyRestore(Locale.US, "27")

    @Test
    fun restoresWithArabicDigits() = verifyRestore(arabic, "٢٧")

    private fun withLocale(locale: Locale, block: () -> Unit) {
        val original = Locale.getDefault(Locale.Category.FORMAT)
        try {
            Locale.setDefault(Locale.Category.FORMAT, locale)
            block()
        } finally {
            Locale.setDefault(Locale.Category.FORMAT, original)
        }
    }

    private fun withDatabase(name: String, version: Int, block: (SQLiteDatabase) -> Unit) {
        val opener = HabitsDatabaseOpener(context, name, version)
        try {
            block(opener.writableDatabase)
        } finally {
            opener.close()
        }
    }

    private fun verifyCreation(locale: Locale, digits: String) = withLocale(locale) {
        assertEquals(digits, "%02d".format(9))
        val assets = context.assets.list("migrations")!!.toSet()
        for (version in 9..DATABASE_VERSION) {
            val name = if (version == 9) "09.sql" else "$version.sql"
            assertTrue(name, name in assets)
        }
        val name = "migration-new.db"
        assertTrue(!context.getDatabasePath(name).exists())
        try {
            withDatabase(name, DATABASE_VERSION) {
                assertEquals(DATABASE_VERSION, it.version)
            }
        } finally {
            context.deleteDatabase(name)
        }
    }

    private fun verifyRestore(locale: Locale, digits: String) {
        val date = LocalDate(2026, 1, 7)
        val uuid = "16700000000040008000000000000001"
        val entries = listOf(Entry(date, 1250, "거리"), Entry(date.minus(1), 0, "영점"))
        val source = "migration-source.db"
        val backup = File(context.filesDir, "migration-backup.db")
        val existing = app.modelFactory.buildHabit().apply { name = "Existing" }
        val saved = Entry(date, Entry.SKIP, "기존 메모")
        app.habitList.add(existing)
        existing.originalEntries.add(saved)
        try {
            // Build the same v26 fixture independently of the locale under test.
            withLocale(Locale.US) {
                withDatabase(source, 26) {
                    val factory = SQLModelFactory(AndroidDatabase(it))
                    val habit = factory.buildHabit().apply {
                        this.uuid = uuid
                        name = "Distance"
                        type = HabitType.NUMERICAL
                        unit = "km"
                    }
                    factory.buildHabitList().add(habit)
                    entries.forEach(habit.originalEntries::add)
                }
            }
            context.getDatabasePath(source).copyTo(backup)
            val file = app.fileOpener().openUserFile(backup.name)
            withLocale(locale) {
                assertEquals(digits, "%02d".format(27))
                runBlocking {
                    assertTrue(app.genericImporter.canHandle(file))
                    app.genericImporter.importHabitsFromFile(file)
                }
            }
            SQLiteDatabase.openDatabase(backup.path, null, SQLiteDatabase.OPEN_READONLY).use {
                assertEquals(DATABASE_VERSION, it.version)
            }
            val restored = app.modelFactory.buildHabitList().getByUUID(uuid)!!
            assertEquals(HabitType.NUMERICAL, restored.type)
            assertEquals("km", restored.unit)
            assertEquals(entries, restored.originalEntries.getKnown())
        } finally {
            try {
                val reloaded = app.modelFactory.buildHabitList().getByUUID(existing.uuid)!!
                assertEquals(listOf(saved), reloaded.originalEntries.getKnown())
            } finally {
                app.habitList.getByUUID(uuid)?.let { app.habitList.remove(it) }
                app.habitList.remove(existing)
                context.deleteDatabase(source)
                backup.delete()
            }
        }
    }
}
