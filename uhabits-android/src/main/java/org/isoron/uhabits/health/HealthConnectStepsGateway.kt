/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.health

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.time.TimeRangeFilter

class HealthConnectStepsGateway(context: Context) : StepsGateway {
    private val context = context.applicationContext
    private val client by lazy { HealthConnectClient.getOrCreate(this.context) }

    override fun availability() = when (HealthConnectClient.getSdkStatus(context)) {
        HealthConnectClient.SDK_AVAILABLE -> StepsAvailability.AVAILABLE
        HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED -> StepsAvailability.UPDATE_REQUIRED
        else -> StepsAvailability.UNAVAILABLE
    }

    override suspend fun hasReadPermission() =
        client.permissionController.getGrantedPermissions().containsAll(READ_PERMISSIONS)

    override suspend fun aggregate(window: StepsWindow): StepsTotal {
        val result = client.aggregate(AggregateRequest(
            metrics = setOf(StepsRecord.COUNT_TOTAL),
            timeRangeFilter = TimeRangeFilter.between(window.start, window.end)
            // No origin filter: Health Connect applies Activity source priority/deduplication,
            // including built-in phone steps without hardcoding android or a device SPN.
        ))
        return StepsTotal(result[StepsRecord.COUNT_TOTAL])
    }

    companion object {
        val READ_PERMISSIONS = setOf(HealthPermission.getReadPermission(StepsRecord::class))
    }
}
