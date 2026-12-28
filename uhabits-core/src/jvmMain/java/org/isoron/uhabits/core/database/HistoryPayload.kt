/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.core.database

import org.isoron.uhabits.core.models.RoutineHistory.Check
import org.isoron.uhabits.core.models.RoutineHistory.Version

/** Detached exchange data. Reuse storage invariants without opening or upgrading a database. */
data class HistoryPayload(
    val uuid: String,
    val versions: List<Version>,
    val checks: Map<Check, Reference>
) {
    data class Reference(val version: String, val checked: Boolean)

    internal fun validated(): StoredHistory {
        val stored = StoredHistory(versions, checks.mapValues { StoredCheck(it.value.version, it.value.checked) })
        stored.model(uuid) { error("Read only") }
        return stored
    }

    init {
        validated()
    }
}

internal fun StoredHistory.payload(uuid: String) = HistoryPayload(
    uuid, versions, checks.mapValues { HistoryPayload.Reference(it.value.version, it.value.checked) }
)
