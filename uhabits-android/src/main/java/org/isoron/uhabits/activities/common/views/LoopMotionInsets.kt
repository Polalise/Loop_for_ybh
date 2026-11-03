/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.activities.common.views

import android.os.Build
import android.view.View
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsAnimationCompat
import androidx.core.view.WindowInsetsCompat
import org.isoron.uhabits.R

/** Only install on existing edge-to-edge roots whose listener already applies IME bottom insets. */
object LoopMotionInsets {
    fun install(root: View) {
        if (Build.VERSION.SDK_INT < 30 || root.getTag(R.id.loop_motion_insets) == true) return
        root.setTag(R.id.loop_motion_insets, true)
        ViewCompat.setWindowInsetsAnimationCallback(root, object : WindowInsetsAnimationCompat.Callback(WindowInsetsAnimationCompat.Callback.DISPATCH_MODE_CONTINUE_ON_SUBTREE) {
            private var initialBottom = root.paddingBottom
            private var tracking = false
            private var active: WindowInsetsAnimationCompat? = null
            override fun onPrepare(animation: WindowInsetsAnimationCompat) {
                if (animation.typeMask and WindowInsetsCompat.Type.ime() == 0 || !LoopMotion.enabled(root)) return
                active = animation; tracking = true; initialBottom = root.paddingBottom
            }
            override fun onStart(animation: WindowInsetsAnimationCompat, bounds: WindowInsetsAnimationCompat.BoundsCompat): WindowInsetsAnimationCompat.BoundsCompat {
                // The native listener measured the final geometry. Restore the starting inset
                // before first draw, then follow actual platform progress, never a guessed height.
                if (tracking && active === animation) root.setPadding(root.paddingLeft, root.paddingTop, root.paddingRight, initialBottom)
                return bounds
            }
            override fun onProgress(insets: WindowInsetsCompat, runningAnimations: MutableList<WindowInsetsAnimationCompat>): WindowInsetsCompat {
                if (tracking && runningAnimations.any { it.typeMask and WindowInsetsCompat.Type.ime() != 0 }) {
                    // Installed roots use the safe inset as their entire bottom padding.
                    // Deriving an offset from a partially animated padding on reversal
                    // would accumulate a false keyboard-height offset.
                    val bottom = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime()).bottom.coerceAtLeast(0)
                    root.setPadding(root.paddingLeft, root.paddingTop, root.paddingRight, bottom)
                }
                return insets
            }
            override fun onEnd(animation: WindowInsetsAnimationCompat) {
                if (active === animation) {
                    active = null; tracking = false
                    ViewCompat.requestApplyInsets(root)
                }
            }
        })
    }
}
