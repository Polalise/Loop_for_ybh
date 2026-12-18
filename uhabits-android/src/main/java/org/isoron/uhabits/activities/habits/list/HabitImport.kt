/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.activities.habits.list

import android.app.Activity
import android.content.Intent
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.appcompat.app.AppCompatActivity
import org.isoron.platform.io.JavaUserFile
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.R
import org.isoron.uhabits.tasks.ImportDataTask
import org.isoron.uhabits.tasks.ImportDataTaskFactory
import org.isoron.uhabits.utils.showMessage
import java.io.File
import java.io.IOException

internal class HabitImport(
    private val activity: AppCompatActivity,
    private val onImported: () -> Unit
) {
    private val app get() = (activity.application as HabitsApplication).component

    fun registerPicker() = activity.registerForActivityResult(StartActivityForResult()) { result ->
        onDocumentResult(result.resultCode, result.data)
    }

    fun onDocumentResult(resultCode: Int, data: Intent?) {
        if (resultCode != Activity.RESULT_OK) return
        val uri = data?.data ?: return
        try {
            val input = activity.contentResolver.openInputStream(uri)
                ?: throw IOException("Could not open import document")
            val tempFile = input.use {
                File.createTempFile("import", "", activity.externalCacheDir).also { file ->
                    try {
                        file.outputStream().use { output -> it.copyTo(output) }
                    } catch (e: IOException) {
                        file.delete()
                        throw e
                    }
                }
            }
            importFile(tempFile)
        } catch (e: IOException) {
            activity.showMessage(activity.getString(R.string.could_not_import))
            e.printStackTrace()
        }
    }

    private fun importFile(file: File) {
        val factory = ImportDataTaskFactory(app.genericImporter, app.modelFactory, app.habitList)
        app.taskRunner.execute(
            factory.create(JavaUserFile(file.toPath())) { result ->
                val message = when (result) {
                    ImportDataTask.SUCCESS -> {
                        onImported()
                        R.string.habits_imported
                    }
                    ImportDataTask.NOT_RECOGNIZED -> R.string.file_not_recognized
                    else -> R.string.could_not_import
                }
                activity.showMessage(activity.getString(message))
                file.delete()
            }
        )
    }
}
