/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.activities.common.dialogs

import android.app.DatePickerDialog
import android.content.Context

/** Keep the native calendar, date callback and accessibility navigation. */
class ShowcaseDatePickerDialog(context: Context, listener: OnDateSetListener, year: Int, month: Int, day: Int) :
    DatePickerDialog(ShowcasePopups.nativePickerContext(context), listener, year, month, day) {
    init { setOnShowListener { ShowcasePopups.styleNativePicker(this) } }
    override fun onStart() { super.onStart(); ShowcasePopups.styleNativePicker(this) }
    override fun show() {
        super.show()
        ShowcasePopups.styleNativePicker(this)
        window?.decorView?.post { ShowcasePopups.styleNativePicker(this) }
    }
}
