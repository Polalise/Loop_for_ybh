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
import androidx.preference.Preference
import androidx.preference.PreferenceCategory
import androidx.preference.PreferenceFragmentCompat
import androidx.recyclerview.widget.RecyclerView
import org.isoron.uhabits.activities.common.dialogs.ShowcaseDialogBuilder as MaterialAlertDialogBuilder
import org.isoron.platform.time.DayOfWeek
import org.isoron.platform.time.JavaLocalDateFormatter
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.about.AboutActivity
import org.isoron.uhabits.activities.habits.list.RESULT_BUG_REPORT
import org.isoron.uhabits.activities.habits.list.RESULT_EXPORT_CSV
import org.isoron.uhabits.activities.habits.list.RESULT_EXPORT_DB
import org.isoron.uhabits.activities.habits.list.RESULT_IMPORT_DATA
import org.isoron.uhabits.activities.habits.list.RESULT_REPAIR_DB
import org.isoron.uhabits.activities.today.PcConnectionActivity
import org.isoron.uhabits.core.preferences.Preferences
import org.isoron.uhabits.core.ui.NotificationTray
import org.isoron.uhabits.core.ui.ThemeSwitcher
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
    private var page = "main"
    private lateinit var intro: BacklogHeaderPreference
    private val mainKeys = setOf("appearanceTheme", "pref_short_toggle", "pref_skip_enabled")
    private fun route(target: String) {
        page = target
        buildPreferences()
        (findPreference("interfaceCategory") as PreferenceCategory).apply {
            title = if (page == "main") "표시 및 기록" else "고급 표시 설정"
            isVisible = page == "main" || page == "advanced"
            for (i in 0 until preferenceCount) getPreference(i).let { it.isVisible = (it.key in mainKeys) == (page == "main") }
        }
        findPreference("reminderCategory").isVisible = page == "main" || page == "advanced"
        findPreference("pref_sticky_notifications").isVisible = page == "advanced"
        findPreference("reminderCustomize").isVisible = page == "main"
        findPreference("reminderSound").isVisible = false
        findPreference("databaseCategory").isVisible = page == "data"
        findPreference("pref_key_debug").isVisible = page == "data"
        findPreference("linksCategory").isVisible = page == "advanced"
        findPreference("devCategory").isVisible = page == "advanced" && prefs.isDeveloper
        findPreference("navData").isVisible = page == "main"
        findPreference("navAdvanced").isVisible = page != "advanced"
        intro.page = page
        intro.refresh()
        requireActivity().findViewById<androidx.appcompat.widget.Toolbar>(R.id.toolbar)?.title = when(page) { "data" -> "데이터·백업"; "advanced" -> "고급 설정"; else -> "설정" }
        updateWeekdayPreference()
        updatePublicBackupFolderSummary()
        val themeValues=listOf(ThemeSwitcher.THEME_AUTOMATIC,ThemeSwitcher.THEME_LIGHT,ThemeSwitcher.THEME_DARK)
        findPreference("appearanceTheme").summary=resources.getStringArray(R.array.showcase_theme_names)[themeValues.indexOf(prefs.theme).coerceAtLeast(0)]
        listView?.scrollToPosition(0)
    }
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
        buildPreferences()
        page = savedInstanceState?.getString("backlogPage") ?: "main"
        requireActivity().onBackPressedDispatcher.addCallback(this, object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { if(page != "main") route("main") else { isEnabled=false;requireActivity().onBackPressedDispatcher.onBackPressed() } }
        })

    }

    private fun buildPreferences() {
        // A fresh Preference tree avoids the legacy adapter's invalid incremental visibility indices.
        setPreferencesFromResource(R.xml.preferences,null)
        fun styleRows(group: androidx.preference.PreferenceGroup) {
            for (index in 0 until group.preferenceCount) {
                val preference = group.getPreference(index)
                if (preference is androidx.preference.PreferenceGroup) {
                    styleRows(preference)
                } else {
                    preference.layoutResource = R.layout.preference_showcase
                    if(preference !is androidx.preference.SwitchPreferenceCompat)preference.widgetLayoutResource=R.layout.preference_backlog_chevron
                }
            }
        }
        styleRows(preferenceScreen)
        findPreference("pref_short_toggle").summary="한 번 눌러 완료 · 길게 눌러 상세 기록"
        findPreference("pref_skip_enabled").summary="제외한 날은 점수와 연속 기록에 영향이 없어요."
        findPreference("reminderCustomize").summary="소리·표시는 Android 알림 설정에서 변경해요."
        findPreference("databaseCategory").title="백업 및 내보내기"
        findPreference("exportDB").summary="전체 기록 백업 파일을 공유해요."
        findPreference("exportCSV").summary="스프레드시트용 CSV 파일을 만들어요."
        findPreference("importData").summary="지원되는 기록 파일에서 가져와요."
        for (key in listOf("interfaceCategory", "reminderCategory", "databaseCategory", "pref_key_debug", "linksCategory", "devCategory")) {
            val group = findPreference(key) as PreferenceCategory
            group.layoutResource = R.layout.preference_backlog_category
            for (i in 0 until group.preferenceCount) group.getPreference(i).apply {
                icon = androidx.appcompat.content.res.AppCompatResources.getDrawable(requireContext(), when (this.key) {
                    "appearanceTheme" -> R.drawable.ic_backlog_palette
                    "pref_short_toggle" -> R.drawable.ic_backlog_touch
                    "pref_skip_enabled", "pref_first_weekday" -> R.drawable.ic_showcase_calendar
                    "reminderCustomize", "pref_sticky_notifications" -> R.drawable.ic_backlog_bell
                    "pref_midnight_delay" -> R.drawable.ic_backlog_clock
                    "pref_pure_black" -> R.drawable.ic_showcase_settings
                    "exportDB" -> R.drawable.ic_backlog_share
                    "exportCSV" -> R.drawable.ic_backlog_csv
                    "publicBackupFolder" -> R.drawable.ic_backlog_folder
                    "bugReport" -> R.drawable.ic_backlog_report
                    "repairDB" -> R.drawable.ic_backlog_database
                    "importData" -> R.drawable.ic_showcase_restore
                    "pcConnection" -> R.drawable.ic_showcase_pc
                    else -> R.drawable.ic_showcase_info
                })
                val ui=org.isoron.uhabits.activities.common.views.BacklogUi(requireContext())
                title?.let {title=ui.phrases(it)}
                summary?.let {summary=ui.phrases(it)}
                isIconSpaceReserved = true
            }
        }
        intro = BacklogHeaderPreference(requireContext()).apply { order = -100; key = "backlogIntro" }
        preferenceScreen.addPreference(intro)
        listOf("navData" to "데이터·백업", "navAdvanced" to "고급 설정").forEach { (key, label) ->
            preferenceScreen.addPreference(Preference(requireContext()).apply {
                this.key = key; title = label; order = 100; layoutResource = R.layout.preference_showcase;widgetLayoutResource=R.layout.preference_backlog_chevron
                setIcon(if(key == "navData") R.drawable.ic_showcase_backup else R.drawable.ic_showcase_settings)
                onPreferenceClickListener = Preference.OnPreferenceClickListener { route(if(key == "navData") "data" else "advanced"); true }
            })
        }
        setResultOnPreferenceClick("importData", RESULT_IMPORT_DATA)
        setResultOnPreferenceClick("exportCSV", RESULT_EXPORT_CSV)
        setResultOnPreferenceClick("exportDB", RESULT_EXPORT_DB)
        setResultOnPreferenceClick("repairDB", RESULT_REPAIR_DB)
        setResultOnPreferenceClick("bugReport", RESULT_BUG_REPORT)
    }

    override fun onCreatePreferences(bundle: Bundle?, s: String?) {
        // NOP
    }

    override fun onDisplayPreferenceDialog(preference: Preference) {
        if (preference is androidx.preference.EditTextPreference || preference is ListPreference) {
            if (parentFragmentManager.findFragmentByTag("showcasePreference") != null) return
            ShowcasePreferenceDialog().apply {
                arguments = Bundle().apply { putString("key", preference.key) }
                setTargetFragment(this@SettingsFragment, 0)
            }.show(parentFragmentManager, "showcasePreference")
        } else super.onDisplayPreferenceDialog(preference)
    }

    override fun onPause() {
        sharedPrefs!!.unregisterOnSharedPreferenceChangeListener(this)
        super.onPause()
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val sr = StyledResources(context!!)
        view.setBackgroundColor(sr.getColor(R.attr.routineBackground))
        super.onViewCreated(view, savedInstanceState)
        listView.addItemDecoration(SettingsGroupDecoration())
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
            "appearanceTheme" -> {
                val labels = resources.getStringArray(R.array.showcase_theme_names)
                val values = intArrayOf(ThemeSwitcher.THEME_AUTOMATIC, ThemeSwitcher.THEME_LIGHT, ThemeSwitcher.THEME_DARK)
                MaterialAlertDialogBuilder(requireContext()).setTitle(R.string.showcase_theme)
                    .setSingleChoiceItems(labels, values.indexOf(prefs.theme)) { dialog, index ->
                        val changed = prefs.theme != values[index]
                        prefs.theme = values[index]
                        dialog.dismiss()
                        if (changed) requireActivity().recreate()
                    }.setNegativeButton(android.R.string.cancel, null).show()
                return true
            }
            "pcConnection" -> {
                startActivity(Intent(requireContext(), PcConnectionActivity::class.java))
                return true
            }
            "aboutApp" -> {
                startActivity(Intent(requireContext(), AboutActivity::class.java))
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
        updateWeekdayPreference()
        val themeValues = listOf(ThemeSwitcher.THEME_AUTOMATIC, ThemeSwitcher.THEME_LIGHT, ThemeSwitcher.THEME_DARK)
        findPreference("appearanceTheme").summary = resources.getStringArray(R.array.showcase_theme_names)[themeValues.indexOf(prefs.theme).coerceAtLeast(0)]
        updatePublicBackupFolderSummary()
        route(page)

        findPreference("reminderSound").isVisible = false
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState); outState.putString("backlogPage",page)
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
        if (key == "pref_pure_black") requireActivity().recreate()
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
