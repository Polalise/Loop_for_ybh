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
            inputError = 0
            view.numberError.isVisible = false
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
        if (requireArguments().getBoolean("interactionStyle")) return interactionDialog()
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

        if (!requireArguments().getBoolean("interactionStyle") && !dismissedViaSaveAction && !changingConfiguration) {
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

    /** Reuses the existing parser, restoration and record-target callbacks. */
    private fun interactionDialog(): Dialog {
        val ui = InteractionUi(requireContext())
        val panel = ui.column().apply { setPadding(ui.dp(20), ui.dp(8), ui.dp(20), ui.dp(12)) }
        val name = requireArguments().getString("recordName").orEmpty()
        val unit = requireArguments().getString("recordUnit").orEmpty()
        val date = LocalDate(requireArguments().getInt("recordDay"))
        val dateText = java.text.SimpleDateFormat("M월 d일 EEEE", Locale.KOREAN).apply {
            timeZone = java.util.TimeZone.getTimeZone("UTC")
        }.format(java.util.Date(date.unixTime))
        val heading = LinearLayout(ui.context).apply { gravity = Gravity.CENTER_VERTICAL }
        heading.addView(ui.text(if (name.endsWith("기록")) name else "$name 기록", 22f, true), LinearLayout.LayoutParams(0, -2, 1f))
        heading.addView(ui.close("수치 입력 닫기") { dialog?.cancel() })
        panel.addView(heading)
        panel.addView(ui.text("$dateText · $name", 13f, muted = true))
        val fields = ui.column().apply { setPadding(0, ui.dp(10), 0, 0) }
        fields.addView(ui.text(name, 14f, true))
        val valueBox = LinearLayout(ui.context).apply {
            gravity = Gravity.CENTER_VERTICAL; setPadding(ui.dp(12), 0, ui.dp(16), 0)
            minimumHeight = ui.dp(56); setBackgroundResource(R.drawable.bg_li_input)
        }
        listOf(view.value, view.notes, view.numberError, view.saveBtn).forEach { (it.parent as? ViewGroup)?.removeView(it) }
        view.value.apply {
            background = null; textSize = 30f; gravity = Gravity.START or Gravity.CENTER_VERTICAL
            textAlignment = View.TEXT_ALIGNMENT_GRAVITY
            setTextColor(ui.color(R.attr.loopInteractionText)); setPadding(0, 0, 0, 0)
            minimumHeight = ui.dp(56); contentDescription = "$name, 값, $unit"
            setOnFocusChangeListener { _, focused -> valueBox.isActivated = focused }
        }
        valueBox.addView(view.value, LinearLayout.LayoutParams(0, -2, 1f))
        valueBox.addView(ui.text(unit, 18f, muted = true))
        fields.addView(valueBox, LinearLayout.LayoutParams(-1, -2).apply { topMargin = ui.dp(4) })
        fields.addView(ui.text("메모 · 선택", 13f, muted = true).apply { setPadding(0, ui.dp(8), 0, ui.dp(4)) })
        view.notes.apply {
            background = ui.context.getDrawable(R.drawable.bg_li_input); textSize = 14f
            gravity = Gravity.START or Gravity.CENTER_VERTICAL; minimumHeight = ui.dp(48); maxLines = 3
            setPadding(ui.dp(12), ui.dp(8), ui.dp(12), ui.dp(8))
            setTextColor(ui.color(R.attr.loopInteractionText)); setHintTextColor(ui.color(R.attr.loopInteractionMuted))
            contentDescription = "수치 기록 메모"
            hint = "짧은 메모를 남겨 보세요"
        }
        fields.addView(view.notes, LinearLayout.LayoutParams(-1, -2))
        view.numberError.apply { maxWidth = Int.MAX_VALUE; setTextColor(ui.color(R.attr.loopInteractionError)) }
        fields.addView(view.numberError, LinearLayout.LayoutParams(-1, -2))
        // Record-state commands remain in Today's state menu; no invisible button hints.
        view.skipBtnNumber.visibility = View.GONE; view.unknownBtnNumber.visibility = View.GONE
        panel.addView(ScrollView(ui.context).apply { addView(fields) }, LinearLayout.LayoutParams(-1, -2, 1f))
        val actions = LinearLayout(ui.context).apply { setPadding(0, ui.dp(12), 0, 0) }
        actions.addView(ui.button("취소") { dialog?.cancel() }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = ui.dp(8) })
        view.saveBtn.apply {
            gravity = Gravity.CENTER; textSize = 16f; minimumHeight = ui.dp(52)
            text = "저장"; isAllCaps = false
            setTextColor(ui.context.getColorStateList(R.color.li_primary_text))
            background = ui.context.getDrawable(R.drawable.bg_li_button_primary)
            setPadding(ui.dp(12), ui.dp(8), ui.dp(12), ui.dp(8)); isFocusable = true
        }
        actions.addView(view.saveBtn, LinearLayout.LayoutParams(0, -2, 1f)); panel.addView(actions)
        return ui.sheet(requireActivity() as androidx.appcompat.app.AppCompatActivity, panel)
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
    }

    private fun commitValue(value: Double) {
        dismissedViaSaveAction = true
        val notes = view.notes.text.toString().trim()
        onToggle(value, notes)
        requireDialog().dismiss()
    }
}
