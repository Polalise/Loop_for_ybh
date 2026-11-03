/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.activities.common.views

import android.content.Context
import android.view.ViewGroup
import androidx.appcompat.app.AppCompatDialog

/** Full-screen in-app destination, distinct from the bottom-sheet window owner. */
class LoopMotionDialog(context: Context, theme: Int) : AppCompatDialog(context, theme) {
    private var closing = false
    override fun onStart() {
        super.onStart()
        closing = false
        window?.setWindowAnimations(0)
        window?.decorView?.findViewById<ViewGroup>(android.R.id.content)?.getChildAt(0)?.let { LoopMotion.arrive(it) }
    }
    fun dismissImmediately() {
        closing = false
        window?.decorView?.let { LoopMotion.finishTree(it) }
        super.dismiss()
    }
    override fun dismiss() {
        if (closing) return
        val body = window?.decorView?.findViewById<ViewGroup>(android.R.id.content)?.getChildAt(0)
        val activity = LoopMotion.activity(context)
        if (!isShowing || body == null || !LoopMotion.enabled(body) || activity?.isFinishing == true || activity?.isDestroyed == true) {
            dismissImmediately(); return
        }
        closing = true
        // Only remove the presented window here. Saving never waits for this callback.
        LoopMotion.depart(body) { super.dismiss(); closing = false }
    }
    override fun onStop() {
        window?.decorView?.let { LoopMotion.finishTree(it) }
        super.onStop()
    }
}
