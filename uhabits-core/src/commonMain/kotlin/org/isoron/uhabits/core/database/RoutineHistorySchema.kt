/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.core.database

import org.isoron.platform.io.Database
import org.isoron.platform.io.getVersion
import org.isoron.platform.io.run
import org.isoron.platform.io.setVersion

// Private format for isolated copies only. Never register in the app migration list.
internal const val HISTORY_FORMAT = 28

internal fun Database.prepareHistoryCopy() = historyTransaction {
    when (getVersion()) {
        HISTORY_FORMAT -> return@historyTransaction
        27 -> Unit
        else -> throw IllegalArgumentException("Unsupported history format")
    }
    run(
        """CREATE TABLE RoutineVersions (
            uuid TEXT NOT NULL, version TEXT NOT NULL, sequence INTEGER NOT NULL,
            parent TEXT, effective TEXT, weekdays TEXT NOT NULL, description TEXT NOT NULL,
            introduction TEXT NOT NULL, sections TEXT NOT NULL, rowCount INTEGER NOT NULL,
            PRIMARY KEY(uuid, version), UNIQUE(uuid, sequence),
            FOREIGN KEY(uuid, parent) REFERENCES RoutineVersions(uuid, version))"""
    )
    run(
        """CREATE TABLE RoutineRows (
            uuid TEXT NOT NULL, version TEXT NOT NULL, exercise TEXT NOT NULL, position INTEGER NOT NULL,
            source TEXT NOT NULL, name TEXT NOT NULL, prescription TEXT NOT NULL, guidance TEXT, rest TEXT,
            PRIMARY KEY(uuid, version, exercise), UNIQUE(uuid, version, position),
            FOREIGN KEY(uuid, version) REFERENCES RoutineVersions(uuid, version))"""
    )
    run(
        """CREATE TABLE RoutineChecks (
            uuid TEXT NOT NULL, day TEXT NOT NULL, exercise TEXT NOT NULL, version TEXT NOT NULL,
            checked INTEGER NOT NULL CHECK(checked IN (0,1)), PRIMARY KEY(uuid, day, exercise),
            FOREIGN KEY(uuid, version, exercise) REFERENCES RoutineRows(uuid, version, exercise))"""
    )
    setVersion(HISTORY_FORMAT)
}

// A savepoint also works inside the restore transaction on a dedicated connection.
internal inline fun <T> Database.historyTransaction(block: () -> T): T {
    run("SAVEPOINT routine_history")
    try {
        val result = block()
        run("RELEASE routine_history")
        return result
    } catch (failure: Throwable) {
        run("ROLLBACK TO routine_history")
        run("RELEASE routine_history")
        throw failure
    }
}
