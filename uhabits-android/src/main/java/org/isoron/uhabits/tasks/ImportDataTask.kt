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
package org.isoron.uhabits.tasks

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.withLock
import org.isoron.platform.io.UserFile
import org.isoron.platform.io.begin
import org.isoron.platform.io.commit
import org.isoron.platform.io.rollback
import org.isoron.uhabits.core.io.AbstractImporter
import org.isoron.uhabits.core.models.HabitList
import org.isoron.uhabits.core.models.ModelFactory
import org.isoron.uhabits.core.models.sqlite.SQLModelFactory
import org.isoron.uhabits.core.models.sqlite.SQLiteHabitList
import org.isoron.uhabits.core.tasks.Task
import org.isoron.uhabits.utils.ModelAccess

class ImportDataTask(
    private val importer: AbstractImporter,
    modelFactory: ModelFactory,
    private val habitList: HabitList,
    private val file: UserFile,
    private val listener: Listener
) : Task {
    private var result = 0
    private val modelFactory: SQLModelFactory = modelFactory as SQLModelFactory

    /** All or nothing: a half-imported file would otherwise stay and reach the PC on the next sync. */
    override suspend fun doInBackground() = ModelAccess.lock.withLock {
        val database = modelFactory.database
        database.begin()
        try {
            result = if (importer.canHandle(file)) {
                importer.importHabitsFromFile(file)
                SUCCESS
            } else {
                NOT_RECOGNIZED
            }
            database.commit()
        } catch (e: Exception) {
            result = FAILED
            Log.e("ImportDataTask", "Import failed; rolling back", e)
            try { database.rollback() } catch (rollbackError: Exception) { Log.e("ImportDataTask", "Rollback failed", rollbackError) }
            reloadModels()
            if (e is CancellationException) throw e
        }
    }

    /** The importer already changed cached habits and entries; rebuild them from the rolled-back database. */
    private fun reloadModels() {
        try {
            (habitList as? SQLiteHabitList)?.reload()
            habitList.forEach { it.recompute() }
            habitList.resort()
        } catch (e: Exception) {
            Log.e("ImportDataTask", "Reloading habits after rollback failed", e)
        }
    }

    override fun onPostExecute() {
        listener.onImportDataFinished(result)
    }

    fun interface Listener {
        fun onImportDataFinished(result: Int)
    }

    companion object {
        const val FAILED = 3
        const val NOT_RECOGNIZED = 2
        const val SUCCESS = 1
    }
}
