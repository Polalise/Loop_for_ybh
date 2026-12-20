/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.core.io

import kotlinx.coroutines.test.runTest
import org.isoron.platform.io.DatabaseOpener
import org.isoron.platform.io.FileOpener
import org.isoron.platform.io.ResourceFile
import org.isoron.platform.io.UserFile
import org.isoron.platform.io.getVersion
import org.isoron.platform.io.migrateTo
import org.isoron.platform.io.setVersion
import org.isoron.platform.io.withTestTempDir
import org.isoron.platform.time.LocalDate
import org.isoron.uhabits.core.BaseUnitTest
import org.isoron.uhabits.core.DATABASE_VERSION
import org.isoron.uhabits.core.models.Entry
import org.isoron.uhabits.core.models.sqlite.SQLModelFactory
import java.nio.file.NoSuchFileException
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class LoopDBImporterLocaleTest : BaseUnitTest() {
    @Test
    fun importsWithLatinDigits() = runTest {
        verifyMigrations(Locale.US, "09")
    }

    @Test
    fun importsWithArabicDigits() = runTest {
        verifyMigrations(Locale.forLanguageTag("ar-u-nu-arab"), "٠٩")
    }

    @Test
    fun missingMigrationLeavesExistingRecordsIntact() = runTest {
        val target = buildMemoryDatabase()
        try {
            val factory = SQLModelFactory(target)
            val habits = factory.buildHabitList()
            val existing = factory.buildHabit().apply { name = "Existing" }
            habits.add(existing)
            val saved = Entry(LocalDate(2015, 1, 20), Entry.SKIP, "original")
            existing.originalEntries.add(saved)
            val missing = object : FileOpener by fileOpener {
                override fun openResourceFile(path: String) = fileOpener.openResourceFile("missing/$path")
            }
            withBackup(26) { backup, source ->
                val importer = LoopDBImporter(habits, factory, source, commandRunner, StandardLogging(), missing)
                assertFailsWith<NoSuchFileException> { importer.importHabitsFromFile(backup) }
            }
            val reloaded = factory.buildHabitList().single()
            assertEquals(existing.uuid, reloaded.uuid)
            assertEquals(listOf(saved), reloaded.originalEntries.getKnown())
        } finally {
            target.close()
        }
    }

    private suspend fun verifyMigrations(locale: Locale, digits: String) = withBackup(8) { backup, source ->
        val paths = mutableListOf<String>()
        val resources = object : FileOpener by fileOpener {
            override fun openResourceFile(path: String): ResourceFile {
                paths.add(path)
                return fileOpener.openResourceFile(path)
            }
        }
        val importer = LoopDBImporter(habitList, modelFactory, source, commandRunner, StandardLogging(), resources)
        val original = Locale.getDefault(Locale.Category.FORMAT)
        try {
            Locale.setDefault(Locale.Category.FORMAT, locale)
            assertEquals(digits, "%02d".format(9))
            importer.importHabitsFromFile(backup)
            val expected = (9..DATABASE_VERSION).map { "migrations/%02d.sql".format(Locale.ROOT, it) }
            assertEquals(expected, paths)
        } finally {
            Locale.setDefault(Locale.Category.FORMAT, original)
        }
        val migrated = databaseOpener().open(backup.pathString)
        try {
            assertEquals(DATABASE_VERSION, migrated.getVersion())
        } finally {
            migrated.close()
        }
    }

    private suspend fun withBackup(version: Int, block: suspend (UserFile, DatabaseOpener) -> Unit) =
        withTestTempDir { dir ->
            val backup = dir.resolve("backup.db")
            val db = databaseOpener().open(backup.pathString)
            try {
                db.setVersion(8)
                db.migrateTo(version) {
                    val path = "migrations/%02d.sql".format(Locale.ROOT, it)
                    fileOpener.openResourceFile(path).lines().joinToString("\n")
                }
                block(backup, object : DatabaseOpener {
                    override fun open(path: String) = db
                })
            } finally {
                db.close()
            }
        }
}
