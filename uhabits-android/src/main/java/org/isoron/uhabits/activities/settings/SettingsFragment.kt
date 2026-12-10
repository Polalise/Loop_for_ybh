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

import android.app.backup.BackupManager
import android.content.Intent
import android.content.SharedPreferences
import android.content.SharedPreferences.OnSharedPreferenceChangeListener
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.Settings
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.preference.ListPreference
import androidx.preference.EditTextPreference
import androidx.preference.Preference
import androidx.preference.PreferenceCategory
import androidx.preference.PreferenceFragmentCompat
import androidx.recyclerview.widget.RecyclerView
import org.isoron.uhabits.activities.common.views.LoopA
import org.isoron.platform.time.DayOfWeek
import org.isoron.platform.time.JavaLocalDateFormatter
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.habits.list.RESULT_BUG_REPORT
import org.isoron.uhabits.activities.habits.list.RESULT_EXPORT_DB
import org.isoron.uhabits.activities.habits.list.RESULT_IMPORT_DATA
import org.isoron.uhabits.activities.habits.list.RESULT_REPAIR_DB
import org.isoron.uhabits.activities.today.PcConnectionActivity
import org.isoron.uhabits.core.preferences.Preferences
import org.isoron.uhabits.core.ui.NotificationTray
import org.isoron.uhabits.notifications.AndroidNotificationTray.Companion.createAndroidNotificationChannel
import org.isoron.uhabits.notifications.RingtoneManager
import org.isoron.uhabits.utils.StyledResources
import org.isoron.uhabits.utils.applyBottomInset
import org.isoron.uhabits.utils.startActivitySafely
import org.isoron.uhabits.widgets.WidgetUpdater
import java.util.Locale

class SettingsFragment : PreferenceFragmentCompat(), OnSharedPreferenceChangeListener {
    private var sharedPrefs: SharedPreferences? = null
    private var ringtoneManager: RingtoneManager? = null
    private lateinit var prefs: Preferences
    private var widgetUpdater: WidgetUpdater? = null

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        when (requestCode) {
            RINGTONE_REQUEST_CODE -> {
                ringtoneManager!!.update(data)
                updateRingtoneDescription()
                return
            }
            PUBLIC_BACKUP_REQUEST_CODE -> {
                val uri = data?.data ?: return
                val flags =
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                requireContext().contentResolver.takePersistableUriPermission(uri, flags)
                sharedPrefs?.edit()?.putString("publicBackupFolder", uri.toString())?.apply()
                updatePublicBackupFolderSummary()
                return
            }
        }
        super.onActivityResult(requestCode, resultCode, data)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        addPreferencesFromResource(R.xml.preferences)
        val appContext = requireContext().applicationContext
        if (appContext is HabitsApplication) {
            prefs = appContext.component.preferences
            widgetUpdater = appContext.component.widgetUpdater
        }
        setResultOnPreferenceClick("importData", RESULT_IMPORT_DATA)
        findPreference("exportCSV").setOnPreferenceClickListener {
            (requireActivity() as SettingsActivity).exportCsv()
            true
        }
        setResultOnPreferenceClick("exportDB", RESULT_EXPORT_DB)
        setResultOnPreferenceClick("repairDB", RESULT_REPAIR_DB)
        setResultOnPreferenceClick("bugReport", RESULT_BUG_REPORT)
    }

    @Suppress("DEPRECATION")
    override fun onDisplayPreferenceDialog(preference: Preference) {
        if (preference is EditTextPreference && preference.key in listOf("pref_sync_base_url", "pref_sync_key", "pref_encryption_key")) {
            val tag = "androidx.preference.PreferenceFragment.DIALOG"
            if (parentFragmentManager.findFragmentByTag(tag) != null) return
            LoopAEditTextPreferenceDialog().apply {
                arguments = Bundle().apply { putString("key", preference.key) }
                setTargetFragment(this@SettingsFragment, 0)
            }.show(parentFragmentManager, tag)
        } else super.onDisplayPreferenceDialog(preference)
    }

    override fun onCreatePreferences(bundle: Bundle?, s: String?) {
        // NOP
    }

    override fun onPause() {
        sharedPrefs!!.unregisterOnSharedPreferenceChangeListener(this)
        super.onPause()
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val sr = StyledResources(requireContext())
        view.setBackgroundColor(sr.getColor(R.attr.contrast0))
        super.onViewCreated(view, savedInstanceState)
        fun releaseIconSpace(group: androidx.preference.PreferenceGroup) {
            for (index in 0 until group.preferenceCount) {
                val item = group.getPreference(index); item.isIconSpaceReserved = false
                if (item is androidx.preference.PreferenceGroup) releaseIconSpace(item)
            }
        }
        releaseIconSpace(preferenceScreen)
        setDivider(android.graphics.drawable.ColorDrawable(sr.getColor(R.attr.routineOutline)))
        setDividerHeight(LoopA.dp(requireContext(), 1))
        val recycler = listView
        fun preferenceAtPosition(group: androidx.preference.PreferenceGroup, position: Int): androidx.preference.Preference? {
            val positions = recycler.adapter as? androidx.preference.PreferenceGroup.PreferencePositionCallback ?: return null
            for (index in 0 until group.preferenceCount) {
                val item = group.getPreference(index)
                if (positions.getPreferenceAdapterPosition(item) == position) return item
                if (item is androidx.preference.PreferenceGroup) preferenceAtPosition(item, position)?.let { return it }
            }
            return null
        }
        recycler.clipToPadding = false
        recycler.setPadding(LoopA.dp(requireContext(), 24), LoopA.dp(requireContext(), 12), LoopA.dp(requireContext(), 24), 0)
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(recycler) { target, insets ->
            val bars = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars())
            target.setPadding(LoopA.dp(requireContext(), 24), LoopA.dp(requireContext(), 12), LoopA.dp(requireContext(), 24), bars.bottom)
            insets
        }
        androidx.core.view.ViewCompat.requestApplyInsets(recycler)
        recycler.addOnChildAttachStateChangeListener(object : RecyclerView.OnChildAttachStateChangeListener {
            override fun onChildViewAttachedToWindow(row: View) {
                val position = recycler.getChildAdapterPosition(row)
                if (position == RecyclerView.NO_POSITION) return
                val item = preferenceAtPosition(preferenceScreen, position)
                val section = item is PreferenceCategory
                row.setPadding(0, LoopA.dp(requireContext(), if (section) 26 else 16), 0, LoopA.dp(requireContext(), if (section) 12 else 16))
                row.minimumHeight = LoopA.dp(requireContext(), if (section) 48 else 64)
                LoopA.rules(row, sr.getColor(R.attr.routineOutline), bottom = !section)
                val titleView = if (section && row is android.widget.TextView) row else row.findViewById<android.widget.TextView>(android.R.id.title)
                titleView?.let { title ->
                    // The preference template pads its text container as well as its root.
                    if (!section) (title.parent as? View)?.setPadding(0, 0, 0, 0)
                    title.textSize = if (section) 20f else 15f; LoopA.text(title, 600)
                    title.setTextColor(sr.getColor(R.attr.routineText))
                }
                row.findViewById<androidx.appcompat.widget.SwitchCompat>(androidx.preference.R.id.switchWidget)?.let { toggle ->
                    toggle.thumbDrawable = androidx.appcompat.content.res.AppCompatResources.getDrawable(requireContext(), R.drawable.loop_a_switch_thumb)
                    toggle.trackDrawable = androidx.appcompat.content.res.AppCompatResources.getDrawable(requireContext(), R.drawable.loop_a_switch_track)
                    toggle.thumbTintList = null; toggle.trackTintList = null
                    toggle.switchMinWidth = LoopA.dp(requireContext(), 44); toggle.splitTrack = false
                    toggle.minimumHeight = LoopA.dp(requireContext(), 48)
                }
                row.findViewById<android.widget.TextView>(android.R.id.summary)?.let { summary ->
                    summary.textSize = 12f; LoopA.text(summary); LoopA.lineHeight(summary, 1.7f)
                    (summary.layoutParams as? android.view.ViewGroup.MarginLayoutParams)?.let { params -> params.topMargin = LoopA.dp(requireContext(), 5); summary.layoutParams = params }
                    summary.setTextColor(sr.getColor(R.attr.routineMuted))
                }
            }
            override fun onChildViewDetachedFromWindow(row: View) = Unit
        })
        LoopA.surface(view)
    }

    override fun onCreateRecyclerView(
        inflater: LayoutInflater?,
        parent: ViewGroup?,
        savedInstanceState: Bundle?
    ): RecyclerView? {
        return super.onCreateRecyclerView(inflater, parent, savedInstanceState)
            .also { it.applyBottomInset() }
    }

    override fun onPreferenceTreeClick(preference: Preference): Boolean {
        val key = preference.key ?: return false
        when (key) {
            "aboutApp" -> {
                val app = requireContext().applicationContext as HabitsApplication
                startActivity(app.component.intentFactory.startAboutActivity(requireContext()))
                return true
            }
            "pcConnection" -> {
                startActivity(Intent(requireContext(), PcConnectionActivity::class.java))
                return true
            }
            "reminderSound" -> {
                showRingtonePicker()
                return true
            }
            "reminderCustomize" -> {
                createAndroidNotificationChannel(requireContext())
                val intent = Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                intent.putExtra(Settings.EXTRA_APP_PACKAGE, requireContext().packageName)
                intent.putExtra(Settings.EXTRA_CHANNEL_ID, NotificationTray.REMINDERS_CHANNEL_ID)
                startActivity(intent)
                return true
            }
            "rateApp" -> {
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(getString(R.string.playStoreURL)))
                activity?.startActivitySafely(intent)
                return true
            }
            "publicBackupFolder" -> {
                val intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
                intent.addFlags(
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or
                        Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                        Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
                )
                startActivityForResult(intent, PUBLIC_BACKUP_REQUEST_CODE)
                return true
            }
        }
        return super.onPreferenceTreeClick(preference)
    }

    override fun onResume() {
        super.onResume()
        ringtoneManager = RingtoneManager(requireActivity())
        sharedPrefs = preferenceManager.sharedPreferences
        sharedPrefs!!.registerOnSharedPreferenceChangeListener(this)
        if (!prefs.isDeveloper) {
            val devCategory = findPreference("devCategory") as PreferenceCategory
            devCategory.isVisible = false
        }
        updateWeekdayPreference()
        updatePublicBackupFolderSummary()

        findPreference("reminderSound").isVisible = false
    }

    private fun updateWeekdayPreference() {
        val weekdayPref = findPreference("pref_first_weekday") as ListPreference
        val currentFirstWeekday = prefs.firstWeekday.daysSinceSunday + 1
        val dayNames = JavaLocalDateFormatter(Locale.getDefault()).longWeekdayNames(DayOfWeek.SATURDAY)
        val dayValues = arrayOf("7", "1", "2", "3", "4", "5", "6")
        weekdayPref.entries = dayNames
        weekdayPref.entryValues = dayValues
        weekdayPref.setDefaultValue(currentFirstWeekday.toString())
        weekdayPref.summary = dayNames[currentFirstWeekday % 7]
    }

    override fun onSharedPreferenceChanged(
        sharedPreferences: SharedPreferences,
        key: String?
    ) {
        if (key == "pref_widget_opacity" && widgetUpdater != null) {
            Log.d("SettingsFragment", "updating widgets")
            widgetUpdater!!.updateWidgets()
        }
        BackupManager.dataChanged(requireContext().packageName)
        updateWeekdayPreference()
    }

    private fun setResultOnPreferenceClick(key: String, result: Int) {
        val pref = findPreference(key)
        pref.onPreferenceClickListener =
            Preference.OnPreferenceClickListener {
                requireActivity().setResult(result)
                requireActivity().finish()
                true
            }
    }

    private fun showRingtonePicker() {
        val existingRingtoneUri = ringtoneManager!!.getURI()
        val defaultRingtoneUri = Settings.System.DEFAULT_NOTIFICATION_URI
        val intent = Intent(android.media.RingtoneManager.ACTION_RINGTONE_PICKER)
        intent.putExtra(
            android.media.RingtoneManager.EXTRA_RINGTONE_TYPE,
            android.media.RingtoneManager.TYPE_NOTIFICATION
        )
        intent.putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
        intent.putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, true)
        intent.putExtra(
            android.media.RingtoneManager.EXTRA_RINGTONE_DEFAULT_URI,
            defaultRingtoneUri
        )
        intent.putExtra(
            android.media.RingtoneManager.EXTRA_RINGTONE_EXISTING_URI,
            existingRingtoneUri
        )
        startActivityForResult(intent, RINGTONE_REQUEST_CODE)
    }

    private fun updateRingtoneDescription() {
        val ringtoneName = ringtoneManager!!.getName() ?: return
        val ringtonePreference = findPreference("reminderSound")
        ringtonePreference.summary = ringtoneName
    }

    private fun updatePublicBackupFolderSummary() {
        val pref = findPreference("publicBackupFolder")
        val uriString = sharedPrefs?.getString("publicBackupFolder", null)
        if (uriString == null) {
            pref.summary = getString(R.string.no_public_backup_folder_selected)
            return
        }
        val uri = Uri.parse(uriString)
        val path = fullPathFor(uri)
        pref.summary = path ?: uriString
    }

    private fun fullPathFor(uri: Uri): String? {
        return when (uri.scheme) {
            "content" -> {
                val docId = DocumentsContract.getTreeDocumentId(uri)
                val (type, rel) = docId.split(":", limit = 2).let {
                    it[0] to it.getOrElse(1) { "" }
                }
                val base = if (type.equals("primary", true)) {
                    Environment.getExternalStorageDirectory().absolutePath
                } else {
                    "/storage/$type"
                }
                if (rel.isEmpty()) base else "$base/$rel"
            }
            "file" -> java.io.File(uri.path!!).absolutePath
            else -> null
        }
    }

    companion object {
        private const val RINGTONE_REQUEST_CODE = 1
        private const val PUBLIC_BACKUP_REQUEST_CODE = 2
    }
}
