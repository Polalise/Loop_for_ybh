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
package org.isoron.uhabits.activities.settings

import android.app.Application
import android.os.Bundle
import android.view.LayoutInflater
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModelProvider
import org.isoron.uhabits.AndroidDirFinder
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.AndroidThemeSwitcher
import org.isoron.uhabits.activities.HabitsDirFinder
import org.isoron.uhabits.activities.common.views.LoopA
import org.isoron.uhabits.activities.common.views.LoopAScreen
import org.isoron.uhabits.core.models.PaletteColor
import org.isoron.uhabits.core.tasks.ExportCSVTask
import org.isoron.uhabits.databinding.SettingsActivityBinding
import org.isoron.uhabits.utils.applyRootViewInsets
import org.isoron.uhabits.utils.setupToolbar
import org.isoron.uhabits.utils.showMessage
import org.isoron.uhabits.utils.showSendFileScreen

class SettingsActivity : AppCompatActivity(), LoopAScreen {
    private val csvExport by lazy { ViewModelProvider(this)[CsvExport::class.java] }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val component = (application as HabitsApplication).component
        val themeSwitcher = AndroidThemeSwitcher(this, component.preferences)
        themeSwitcher.apply()

        val binding = SettingsActivityBinding.inflate(LayoutInflater.from(this))
        binding.root.setupToolbar(
            toolbar = binding.toolbar,
            title = resources.getString(R.string.settings),
            color = PaletteColor(11),
            theme = themeSwitcher.currentTheme
        )
        binding.root.applyRootViewInsets()
        LoopA.surface(binding.root)
        setContentView(binding.root)
        LoopA.window(this)

        csvExport.result.observe(this) { result ->
            if (result == null || isFinishing) return@observe
            // Consume the result before opening the share target so recreation cannot replay it.
            csvExport.result.value = null
            val filename = result.filename
            if (filename == null) {
                showMessage(getString(R.string.could_not_export))
            } else if (showSendFileScreen(filename)) {
                finish()
            }
        }
    }

    internal fun exportCsv() = csvExport.start()

    class CsvExport(application: Application) : AndroidViewModel(application) {
        data class Result(val filename: String?)

        private val app = (application as HabitsApplication).component
        private val dirFinder = HabitsDirFinder(AndroidDirFinder(application))
        private var exporting = false
        val result = MutableLiveData<Result?>()

        fun start() {
            if (exporting || result.value != null) return
            val outputDir = dirFinder.getCSVOutputDir()
            if (outputDir == null) {
                result.value = Result(null)
                return
            }
            val habitList = app.habitList
            exporting = true
            app.taskRunner.execute(ExportCSVTask(habitList, habitList.toList(), outputDir) { filename ->
                exporting = false
                result.value = Result(filename)
            })
        }
    }
}
