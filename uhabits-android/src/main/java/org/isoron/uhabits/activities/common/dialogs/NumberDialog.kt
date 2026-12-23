package org.isoron.uhabits.activities.common.dialogs

import android.app.Dialog
import android.content.DialogInterface
import android.os.Bundle
import android.provider.Settings
import android.text.method.DigitsKeyListener
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.Gravity
import android.view.inputmethod.EditorInfo
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.appcompat.app.AppCompatDialogFragment
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import org.isoron.platform.time.LocalDate
import org.isoron.platform.time.getToday
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.today.InteractionUi
import org.isoron.uhabits.core.commands.CreateRepetitionCommand
import org.isoron.uhabits.core.models.Entry
import org.isoron.uhabits.core.ui.callbacks.NumberPickerTarget
import org.isoron.uhabits.databinding.CheckmarkPopupBinding
import org.isoron.uhabits.utils.InterfaceUtils
import org.isoron.uhabits.utils.currentDialogFragment
import org.isoron.uhabits.utils.requestFocusWithKeyboard
import org.isoron.uhabits.utils.sres
import java.lang.ref.WeakReference
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.text.ParsePosition
import java.util.Locale
import kotlin.math.roundToInt

class NumberDialog : AppCompatDialogFragment() {

    var onToggle: (Double, String) -> Unit = { _, _ -> }
    var onDismiss: () -> Unit = {}

    private var dismissedViaSaveAction = false
    private var originalNotes: String = ""
    private var originalValue: Double = 0.0
    private lateinit var view: CheckmarkPopupBinding
    private lateinit var valueFormat: DecimalFormat
    private lateinit var valueLocale: Locale
    private var inputError = 0
    private var pendingInputError = 0
    private var explicitlyCancelled = false

    interface RestoredRecordOwner {
        fun onRestoredNumberPicked(target: NumberPickerTarget, value: Double, notes: String)
    }

    fun setRecordTarget(target: NumberPickerTarget?) {
        target ?: return
        requireArguments().putString("recordUuid", target.habitUuid)
        requireArguments().putInt("recordDay", target.date.daysSince2000)
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val appComponent = (requireActivity().application as HabitsApplication).component
        val prefs = appComponent.preferences
        val args = requireArguments()
        if (args.getString("recordUuid") != null && args.containsKey("recordDay")) {
            args.putBoolean("unifiedInputStyle", true)
            appComponent.habitList.getByUUID(args.getString("recordUuid")!!)?.let { habit ->
                args.putString("recordName", habit.name)
                args.putString("recordUnit", habit.unit)
            }
        }
        valueLocale = savedInstanceState?.getString("valueLocale")?.let(Locale::forLanguageTag) ?: Locale.getDefault()
        valueFormat = DecimalFormat("0.###", DecimalFormatSymbols.getInstance(valueLocale)).apply {
            isGroupingUsed = false
        }
        view = CheckmarkPopupBinding.inflate(LayoutInflater.from(android.view.ContextThemeWrapper(requireContext(), org.isoron.uhabits.activities.common.views.LoopAPopup.theme(requireContext()))))
        if (!prefs.isSkipEnabled) view.skipBtnNumber.visibility = View.GONE
        if (!prefs.areQuestionMarksEnabled) view.unknownBtnNumber.visibility = View.GONE
        view.numberButtons.visibility = View.VISIBLE
        view.numberStatus.visibility = View.VISIBLE
        val unit = args.getString("recordUnit") ?: args.getString("unit").orEmpty()
        view.valueLabel.text = (args.getString("recordName") ?: args.getString("habitName") ?: getString(R.string.loop_a_popup_record_value)) + if (unit.isBlank()) "" else " ($unit)"
        // Keep notes readable when a multiline validation message expands this dialog.
        view.notes.layoutParams = view.notes.layoutParams.apply { height = ViewGroup.LayoutParams.WRAP_CONTENT }
        view.notes.minimumHeight = (80 * resources.displayMetrics.density).roundToInt()
        fixDecimalSeparator(view)
        originalNotes = requireArguments().getString("notes")!!
        originalValue = requireArguments().getDouble("value")
        view.notes.setText(savedInstanceState?.getString("draftNotes") ?: originalNotes)
        view.value.setText(
            savedInstanceState?.getString("draftValue") ?: when (originalValue) {
                Entry.UNKNOWN.toDouble() / 1000, Entry.SKIP.toDouble() / 1000 -> "0"
                else -> valueFormat.format(originalValue)
            }
        )
        view.value.doAfterTextChanged {
            val wasInvalid = inputError != 0
            inputError = 0
            view.numberError.isVisible = false
            if (wasInvalid) view.value.post { view.value.requestRectangleOnScreen(android.graphics.Rect(0, 0, view.value.width, view.value.height), false) }
        }
        pendingInputError = savedInstanceState?.getInt("inputError") ?: 0
        if (savedInstanceState != null) {
            val uuid = requireArguments().getString("recordUuid")
            if (uuid != null && requireArguments().containsKey("recordDay")) {
                val target = NumberPickerTarget(uuid, LocalDate(requireArguments().getInt("recordDay")))
                onToggle = restored@{ value, notes ->
                    val habit = appComponent.habitList.getByUUID(target.habitUuid)
                    if (habit != null && habit.isNumerical && target.date <= getToday()) {
                        val owner = activity as? RestoredRecordOwner
                        if (owner != null) {
                            owner.onRestoredNumberPicked(target, value, notes)
                        } else {
                            val stored = Entry.pickerValueOrNull(value) ?: return@restored
                            appComponent.commandRunner.run(
                                CreateRepetitionCommand(appComponent.habitList, habit, target.date, stored, notes)
                            )
                        }
                    }
                }
            }
        }
        view.value.setOnKeyListener { _, keyCode, event ->
            if (event.action == MotionEvent.ACTION_DOWN && keyCode == KeyEvent.KEYCODE_ENTER) {
                save()
                return@setOnKeyListener true
            }
            return@setOnKeyListener false
        }
        view.skipBtnNumber.setOnClickListener {
            commitValue(Entry.SKIP.toDouble() / 1000)
        }

        view.unknownBtnNumber.setOnClickListener {
            commitValue(Entry.UNKNOWN.toDouble() / 1000)
        }

        view.notes.setOnEditorActionListener { v, actionId, event ->
            save()
            true
        }
        if (savedInstanceState?.getInt("focus") == R.id.notes) {
            view.notes.requestFocusWithKeyboard()
        } else {
            view.value.requestFocusWithKeyboard()
        }
        savedInstanceState?.let {
            view.value.setSelection(it.getInt("valueSelection", view.value.length()).coerceIn(0, view.value.length()))
            view.notes.setSelection(it.getInt("notesSelection", view.notes.length()).coerceIn(0, view.notes.length()))
        }
        val dialog = org.isoron.uhabits.activities.common.views.LoopAAlertDialogBuilder(requireContext())
            .setTitle(args.getString("recordTitle") ?: args.getString("recordName") ?: getString(R.string.loop_a_popup_record_title))
            .setMessage(args.getString("habitName"))
            .setView(ScrollView(requireContext()).apply { addView(view.root) })
            .setNegativeButton(R.string.loop_a_popup_close, null).setPositiveButton(R.string.save, null).create()
        dialog.setOnShowListener {
            dialog.getButton(DialogInterface.BUTTON_POSITIVE).apply { id = R.id.saveBtn; setOnClickListener { save() } }
        }
        return dialog
    }

    override fun onDismiss(dialog: DialogInterface) {
        val changingConfiguration = activity?.isChangingConfigurations == true
        super.onDismiss(dialog)

        if (!requireArguments().getBoolean("interactionStyle") && !explicitlyCancelled && !dismissedViaSaveAction && !changingConfiguration) {
            val currentNotes = view.notes.text.toString().trim()
            if (currentNotes != originalNotes) {
                onToggle(originalValue, currentNotes)
            }
        }
        if (!changingConfiguration) onDismiss()
        if (currentDialogFragment.get() === this) currentDialogFragment = WeakReference(null)
    }

    override fun onStart() {
        super.onStart()
        currentDialogFragment = WeakReference(this)
        when (pendingInputError) {
            1 -> showInputError(false)
            2 -> showInputError(true)
        }
        pendingInputError = 0
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("draftValue", view.value.text.toString())
        outState.putString("draftNotes", view.notes.text.toString())
        outState.putString("valueLocale", valueLocale.toLanguageTag())
        outState.putInt("focus", dialog?.currentFocus?.id ?: view.root.findFocus()?.id ?: View.NO_ID)
        outState.putInt("valueSelection", view.value.selectionStart)
        outState.putInt("notesSelection", view.notes.selectionStart)
        outState.putInt("inputError", inputError)
    }

    private fun fixDecimalSeparator(view: CheckmarkPopupBinding) {
        // https://stackoverflow.com/a/34256139
        val separator = valueFormat.decimalFormatSymbols.decimalSeparator
        view.value.keyListener = DigitsKeyListener.getInstance("0123456789$separator")

        // https://github.com/flutter/flutter/issues/61175
        val currKeyboard = Settings.Secure.getString(
            requireContext().contentResolver,
            Settings.Secure.DEFAULT_INPUT_METHOD
        )
        if (currKeyboard.orEmpty().contains("swiftkey") || currKeyboard.orEmpty().contains("samsung")) {
            view.value.inputType = EditorInfo.TYPE_CLASS_TEXT
        }
    }

    private fun usesInputSheet() = requireArguments().getBoolean("interactionStyle") || requireArguments().getBoolean("unifiedInputStyle")

    fun save() {
        val text = view.value.text.toString()
        if (text.isEmpty()) {
            commitValue(Entry.UNKNOWN.toDouble() / 1000)
            return
        }
        val position = ParsePosition(0)
        val parsed = valueFormat.parse(text, position)?.toDouble()
        if (parsed == null || position.index != text.length || parsed !in 0.0..Entry.MAX_NUMERIC_AMOUNT) {
            showInputError(false)
            return
        }
        if (Entry.numericValueOrNull(parsed) == null) {
            showInputError(true)
            return
        }
        commitValue(parsed)
    }

    private fun showInputError(reserved: Boolean) {
        inputError = if (reserved) 2 else 1
        val message = if (reserved) {
            getString(R.string.numeric_amount_unavailable_error) +
                if (view.skipBtnNumber.isVisible) " " + getString(R.string.numeric_amount_skip_hint, view.skipBtnNumber.text) else ""
        } else {
            getString(R.string.numeric_amount_range_error, valueFormat.format(Entry.MAX_NUMERIC_AMOUNT))
        }
        // TextView.error uses an external popup which can be clipped by this small window.
        view.numberError.text = message
        view.numberError.isVisible = true
        if (usesInputSheet()) view.numberError.post {
            view.numberError.requestRectangleOnScreen(android.graphics.Rect(0, 0, view.numberError.width, view.numberError.height), false)
        }
    }

    private fun commitValue(value: Double) {
        dismissedViaSaveAction = true
        val notes = view.notes.text.toString().trim()
        onToggle(value, notes)
        requireDialog().dismiss()
    }
}
