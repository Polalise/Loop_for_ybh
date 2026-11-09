/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.utils

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.sync.Mutex

/**
 * Habit models are shared caches over one SQLite connection, so screen writes and sync reads/applies take [lock].
 * Network waits never hold it: a check can be saved while the PC is slow or unreachable.
 */
object ModelAccess {
    val lock = Mutex()

    /** Saves run here instead of a screen's scope, so rotating or closing the screen cannot cancel a queued write. */
    val writes = CoroutineScope(SupervisorJob() + Dispatchers.IO)
}
