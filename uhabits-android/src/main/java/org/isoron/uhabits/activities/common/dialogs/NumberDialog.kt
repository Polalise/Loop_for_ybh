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
        view = CheckmarkPopupBinding.inflate(LayoutInflater.from(context))
        arrayOf(view.yesBtn).forEach {
            it.setTextColor(requireArguments().getInt("color"))
        }
        arrayOf(view.noBtn, view.unknownBtnNumber).forEach {
            it.setTextColor(view.root.sres.getColor(R.attr.contrast60))
        }
        arrayOf(view.yesBtn, view.noBtn, view.unknownBtnNumber).forEach {
            it.typeface = InterfaceUtils.getFontAwesome(requireContext())
        }
        if (!prefs.isSkipEnabled) view.skipBtnNumber.visibility = View.GONE
        if (!prefs.areQuestionMarksEnabled) view.unknownBtnNumber.visibility = View.GONE
        view.numberButtons.visibility = View.VISIBLE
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
                onToggle = { value, notes ->
                    val habit = appComponent.habitList.getByUUID(target.habitUuid)
                    if (habit != null && habit.isNumerical && target.date <= getToday()) {
                        val owner = activity as? RestoredRecordOwner
                        if (owner != null) {
                            owner.onRestoredNumberPicked(target, value, notes)
                        } else {
                            appComponent.commandRunner.run(
                                CreateRepetitionCommand(appComponent.habitList, habit, target.date, (value * 1000).roundToInt(), notes)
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
        view.saveBtn.setOnClickListener {
            save()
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
        if (usesInputSheet()) return interactionDialog()
        val dialog = Dialog(requireContext())
        dialog.setContentView(view.root)
        dialog.window?.apply {
            setBackgroundDrawableResource(android.R.color.transparent)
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
        if (currKeyboard.contains("swiftkey") || currKeyboard.contains("samsung")) {
            view.value.inputType = EditorInfo.TYPE_CLASS_TEXT
        }
    }

    private fun usesInputSheet() = requireArguments().getBoolean("interactionStyle") || requireArguments().getBoolean("unifiedInputStyle")

    /** Every record entry point shares #015; parser, target and restoration stay unchanged. */
    private fun interactionDialog(): Dialog {
        val name = requireArguments().getString("recordName").orEmpty().ifBlank { "수치" }
        val unit = requireArguments().getString("recordUnit").orEmpty()
        val date = LocalDate(requireArguments().getInt("recordDay"))
        val dateText = java.text.SimpleDateFormat(if (date.year == getToday().year) "M월 d일 EEEE" else "yyyy년 M월 d일 EEEE", Locale.KOREAN).apply {
            timeZone = java.util.TimeZone.getTimeZone("UTC")
        }.format(java.util.Date(date.unixTime))
        val sheet = ValueInputDialog(requireActivity() as androidx.appcompat.app.AppCompatActivity,
            if (name.endsWith("기록") || name.length > 8) name else "$name 기록",
            if (name.length > 8) dateText else "$dateText · $name")
        view.value.contentDescription = "$name, 값, $unit"
        sheet.input(name, view.value, unit, large = true)
        (view.numberError.parent as? ViewGroup)?.removeView(view.numberError)
        view.numberError.apply { maxWidth = Int.MAX_VALUE; setTextColor(sheet.ui.color(R.attr.loopInteractionError)) }
        sheet.body.addView(view.numberError, LinearLayout.LayoutParams(-1, -2))
        view.notes.apply { maxLines = 3; contentDescription = "수치 기록 메모"; hint = "짧은 메모를 남겨 보세요" }
        sheet.input("메모 · 선택", view.notes, optional = true)
        sheet.onExplicitCancel = { explicitlyCancelled = true }
        if (!requireArguments().getBoolean("interactionStyle")) {
            // Calendar/list/widget users retain their existing skip/unknown commands.
            val states = LinearLayout(sheet.ui.context)
            if (view.skipBtnNumber.visibility == View.VISIBLE) states.addView(sheet.ui.button(getString(R.string.skip_day)) {
                view.skipBtnNumber.performClick()
            }.apply { id = R.id.skipBtnNumber }, LinearLayout.LayoutParams(0, -2, 1f))
            if (view.unknownBtnNumber.visibility == View.VISIBLE) states.addView(sheet.ui.button("미기록") {
                view.unknownBtnNumber.performClick()
            }.apply { id = R.id.unknownBtnNumber }, LinearLayout.LayoutParams(0, -2, 1f))
            if (states.childCount > 0) {
                if (states.childCount == 2) (states.getChildAt(0).layoutParams as LinearLayout.LayoutParams).marginEnd = sheet.ui.dp(8)
                sheet.alternateActions.visibility = View.VISIBLE
                sheet.alternateActions.addView(states, LinearLayout.LayoutParams(-1, -2))
            }
        }
        sheet.positive.id = R.id.saveBtn
        sheet.positive.setOnClickListener { save() }
        return sheet
    }

    fun save() {
        val text = view.value.text.toString()
        if (text.isEmpty()) {
            commitValue(Entry.UNKNOWN.toDouble() / 1000)
            return
        }
        val position = ParsePosition(0)
        val parsed = valueFormat.parse(text, position)?.toDouble()
        if (parsed == null || position.index != text.length || !parsed.isFinite() ||
            parsed < 0 || parsed > Int.MAX_VALUE / 1000.0
        ) {
            showInputError(false)
            return
        }
        if ((parsed * 1000).roundToInt() == Entry.SKIP) {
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
            getString(R.string.numeric_amount_range_error, valueFormat.format(Int.MAX_VALUE / 1000.0))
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
