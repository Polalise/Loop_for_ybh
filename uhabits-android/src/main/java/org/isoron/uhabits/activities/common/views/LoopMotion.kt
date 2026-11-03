/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.activities.common.views

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.os.Bundle
import android.provider.Settings
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.PathInterpolator
import android.widget.TextView
import androidx.core.view.doOnPreDraw
import androidx.dynamicanimation.animation.DynamicAnimation
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import org.isoron.uhabits.R
import java.util.WeakHashMap

/** Peer destinations fade; hierarchy destinations retain the directional transition. */
interface LoopMotionPeer

/** Presentation only. No domain operation is scheduled from an animation completion. */
object LoopMotion {
    val completionGate = LoopCompletionGate()
    const val PRESS = 80L
    const val STATE = 180L
    const val CONTENT = 220L
    const val DISCLOSURE = 260L
    const val NAVIGATION = 320L
    val enter = PathInterpolator(.16f, 1f, .3f, 1f)
    val standard = PathInterpolator(.2f, 0f, 0f, 1f)
    val exit = PathInterpolator(.4f, 0f, 1f, 1f)
    private val running = WeakHashMap<View, MutableMap<String, ValueAnimator>>()
    private val springs = WeakHashMap<View, MutableMap<String, SpringAnimation>>()
    private val contentGhosts = WeakHashMap<View, Pair<ViewGroup, android.graphics.drawable.Drawable>>()
    private val heightVelocities = WeakHashMap<View, Float>()
    private val disclosureGenerations = WeakHashMap<View, Int>()
    private class Indicator(val host: ViewGroup) : android.graphics.drawable.Drawable() {
        val rect = android.graphics.RectF()
        var radius = 0f
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        var generation = 0
        override fun draw(canvas: android.graphics.Canvas) { canvas.drawRoundRect(rect, radius, radius, paint) }
        override fun setAlpha(alpha: Int) { paint.alpha = alpha; invalidateSelf() }
        override fun setColorFilter(filter: android.graphics.ColorFilter?) { paint.colorFilter=filter }
        @Deprecated("Drawable API") override fun getOpacity() = android.graphics.PixelFormat.TRANSLUCENT
    }

    fun indicator(host: ViewGroup, selected: View, color: Int, radiusDp: Int = 0) {
        val indicator = (host.getTag(R.id.loop_motion_indicator) as? Indicator) ?: Indicator(host).also {
            host.setTag(R.id.loop_motion_indicator,it); host.background = it
        }
        val generation = ++indicator.generation
        host.doOnPreDraw {
            if (generation != indicator.generation || selected.parent == null) return@doOnPreDraw
            val rect = android.graphics.Rect(); selected.getDrawingRect(rect); host.offsetDescendantRectToMyCoords(selected,rect)
            val target = android.graphics.RectF(rect)
            if (radiusDp == 0) target.top = target.bottom - LoopA.dp(host.context,2)
            indicator.paint.color=color; indicator.radius=LoopA.dp(host.context,radiusDp).toFloat()
            val from = android.graphics.RectF(indicator.rect)
            if (from.isEmpty || from == target) { cancel(host,"indicator");indicator.rect.set(target);indicator.invalidateSelf();return@doOnPreDraw }
            value(host,"indicator",0f,1f,STATE,{ t ->
                indicator.rect.set(from.left+(target.left-from.left)*t,from.top+(target.top-from.top)*t,from.right+(target.right-from.right)*t,from.bottom+(target.bottom-from.bottom)*t)
                indicator.invalidateSelf()
            })
        }
    }
    private data class FieldPresentation(val selector: android.graphics.drawable.StateListDrawable, var color: Int, val stroke: android.graphics.drawable.GradientDrawable)
    private val fields = WeakHashMap<android.widget.EditText, FieldPresentation>()

    fun enabled(view: View): Boolean = ValueAnimator.areAnimatorsEnabled() && view.isAttachedToWindow

    private fun watch(view: View) {
        if (view.getTag(R.id.loop_motion_cleanup) == true) return
        view.setTag(R.id.loop_motion_cleanup, true)
        view.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) = Unit
            override fun onViewDetachedFromWindow(v: View) { finish(v) }
        })
    }

    /** Replacement cancels from the current value; a cancelled callback never commits a target. */
    fun value(view: View, channel: String, from: Float, to: Float, duration: Long = STATE, update: (Float) -> Unit, settled: (() -> Unit)? = null, curve: android.animation.TimeInterpolator? = null, delay: Long = 0L) {
        running[view]?.remove(channel)?.cancel()
        if (!enabled(view) || from == to) { update(to); settled?.invoke(); return }
        watch(view)
        val animator = ValueAnimator.ofFloat(from, to)
        running.getOrPut(view) { mutableMapOf() }[channel] = animator
        animator.duration = duration
        animator.interpolator = curve ?: when (channel) { "arrival" -> enter; "departure" -> exit; else -> standard }
        animator.startDelay = delay
        var cancelled = false
        animator.addUpdateListener { update(it.animatedValue as Float) }
        animator.addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationCancel(animation: Animator) { cancelled = true }
            override fun onAnimationEnd(animation: Animator) {
                if (running[view]?.get(channel) === animator) {
                    running[view]?.remove(channel)
                    if (running[view].isNullOrEmpty()) running.remove(view)
                }
                if (!cancelled) { update(to); settled?.invoke() }
            }
        })
        animator.start()
    }

    fun finish(view: View) {
        // end() settles presentation only, never a save/navigation callback.
        running.remove(view)?.values?.toList()?.forEach { it.end() }
        springs.remove(view)?.values?.toList()?.forEach { it.cancel() }
        contentGhosts.remove(view)?.let { (parent, ghost) -> parent.overlay.remove(ghost) }
        heightVelocities.remove(view)
        if (view.getTag(R.id.loop_motion_transform) == true) {
            view.alpha = 1f; view.translationX = 0f; view.translationY = 0f; view.scaleX = 1f; view.scaleY = 1f
        }
    }

    fun finishTree(view: View) {
        finish(view)
        if (view is ViewGroup) for (i in 0 until view.childCount) finishTree(view.getChildAt(i))
    }

    fun cancel(view: View, channel: String) { running[view]?.remove(channel)?.cancel() }

    fun field(input: android.widget.EditText) {
        if (input.getTag(R.id.loop_motion_field_bound) == true) return
        input.setTag(R.id.loop_motion_field_bound, true)
        val previous = input.onFocusChangeListener
        input.onFocusChangeListener = View.OnFocusChangeListener { v, focused ->
            previous?.onFocusChange(v, focused)
            val current = fields[input]
            val original = current?.selector ?: (input.background as? android.graphics.drawable.StateListDrawable) ?: return@OnFocusChangeListener
            val error = (input.parent as? ViewGroup)?.findViewWithTag<View>("loop-a-field-error")?.visibility == View.VISIBLE
            if (error || !enabled(input)) return@OnFocusChangeListener
            val from = current?.color ?: LoopA.color(input.context, if (focused) R.attr.loopAFieldOutline else R.attr.routinePrimary)
            val to = LoopA.color(input.context, if (focused) R.attr.routinePrimary else R.attr.loopAFieldOutline)
            val shape = LoopA.shape(input.context, LoopA.color(input.context, R.attr.routineSurface), 10)
            val presentation = FieldPresentation(original, from, shape)
            fields[input] = presentation
            shape.setStroke(LoopA.dp(input.context, if (focused) 2 else 1), from)
            input.background = shape
            value(input, "field", 0f, 1f, 120L, { t ->
                presentation.color = androidx.core.graphics.ColorUtils.blendARGB(from, to, t)
                shape.setStroke(LoopA.dp(input.context, if (focused) 2 else 1), presentation.color)
            }, {
                if (fields[input] === presentation) {
                    if (input.background === shape) { input.background = original; original.state = input.drawableState }
                    fields.remove(input)
                }
            })
        }
    }

    fun ripple(view: View) {
        if (view is com.google.android.material.button.MaterialButton || view.background is android.graphics.drawable.RippleDrawable) return
        if (view is android.widget.Button || view is android.widget.CheckedTextView) {
            val tint = androidx.core.graphics.ColorUtils.setAlphaComponent(LoopA.color(view.context, R.attr.routinePrimary), 30)
            view.background = android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(tint), view.background, LoopA.shape(view.context, android.graphics.Color.WHITE, 12))
        }
    }

    private fun transformed(view: View) { watch(view); view.setTag(R.id.loop_motion_transform, true) }

    fun activity(context: Context): Activity? = when (context) {
        is Activity -> context
        is ContextWrapper -> if (context.baseContext !== context) activity(context.baseContext) else null
        else -> null
    }

    fun dismissImmediately(dialog: android.app.Dialog?) {
        if (dialog is LoopMotionDialog) dialog.dismissImmediately() else dialog?.dismiss()
    }

    fun depart(view: View, removeWindow: () -> Unit) {
        running[view]?.remove("arrival")?.cancel()
        running[view]?.remove("content")?.cancel()
        val start = view.alpha
        val x = view.translationX
        value(view, "departure", start, 0f, 240L, { a ->
            view.alpha = a
            val p = if (start > 0f) 1 - a / start else 1f
            view.translationX = x + LoopA.dp(view.context, 24) * p
        }, removeWindow)
    }

    fun arrive(view: View, distanceDp: Int = 24, duration: Long = NAVIGATION) {
        view.doOnPreDraw {
            if (!enabled(view) || !view.isShown) return@doOnPreDraw
            transformed(view)
            view.alpha = 0f; view.translationX = LoopA.dp(view.context, distanceDp).toFloat()
            value(view, "arrival", 0f, 1f, duration, { t ->
                val p = t
                view.alpha = p; view.translationX = LoopA.dp(view.context, distanceDp) * (1 - p)
            })
        }
    }

    /** Bind actual data first. First bind and identical refreshes do not replay entrances. */
    fun contentChanged(view: View, stateKey: Any, distanceDp: Int = 8, duration: Long = CONTENT, oldView: View? = null) {
        val previous = view.getTag(R.id.loop_motion_content_key)
        view.setTag(R.id.loop_motion_content_key, stateKey)
        val before = oldView ?: view
        if (previous == null || previous == stateKey || !enabled(before) || !before.isShown) return
        transformed(view)
        contentGhosts.remove(view)?.let { (parent, ghost) -> parent.overlay.remove(ghost) }
        val parent = if (oldView != null) activity(oldView.context)?.window?.decorView as? ViewGroup else view.parent as? ViewGroup
        val picture = android.graphics.Picture()
        val oldAlpha = before.alpha
        if (parent != null && before.width > 0 && before.height > 0) {
            before.draw(picture.beginRecording(before.width, before.height)); picture.endRecording()
        }
        var clip: android.graphics.Rect? = null
        val ghost = object : android.graphics.drawable.Drawable() {
            private var opacity = 255
            override fun draw(canvas: android.graphics.Canvas) {
                val save = canvas.save()
                clip?.let { canvas.clipRect(it) }
                val layer = canvas.saveLayerAlpha(bounds.left.toFloat(), bounds.top.toFloat(), bounds.right.toFloat(), bounds.bottom.toFloat(), opacity)
                canvas.translate(bounds.left.toFloat(), bounds.top.toFloat()); canvas.drawPicture(picture)
                canvas.restoreToCount(layer)
                canvas.restoreToCount(save)
            }
            override fun setAlpha(alpha: Int) { opacity = alpha; invalidateSelf() }
            override fun setColorFilter(filter: android.graphics.ColorFilter?) = Unit
            @Deprecated("Drawable API") override fun getOpacity() = android.graphics.PixelFormat.TRANSLUCENT
        }
        if (oldView != null && parent != null) {
            val a = IntArray(2); val b = IntArray(2); before.getLocationOnScreen(a);parent.getLocationOnScreen(b)
            ghost.setBounds(a[0]-b[0],a[1]-b[1],a[0]-b[0]+before.width,a[1]-b[1]+before.height)
            // A scrolled body's full height extends behind fixed chrome. Preserve the real old viewport clip.
            clip = android.graphics.Rect().also { before.getGlobalVisibleRect(it); it.offset(-b[0],-b[1]) }
        } else ghost.setBounds(view.left, view.top, view.right, view.bottom)
        if (parent != null) { parent.overlay.add(ghost); contentGhosts[view] = parent to ghost }
        view.doOnPreDraw {
            if (!view.isAttachedToWindow) return@doOnPreDraw
            view.alpha = 0f
            view.translationY = LoopA.dp(view.context, distanceDp).toFloat()
            value(view, "content", 0f, 1f, duration, { t ->
                view.alpha = t; view.translationY = LoopA.dp(view.context, distanceDp) * (1 - t)
                ghost.alpha = (255 * oldAlpha * (1 - t)).toInt()
                parent?.invalidate()
            }, {
                if (contentGhosts[view]?.second === ghost) {
                    parent?.overlay?.remove(ghost); contentGhosts.remove(view)
                }
            })
        }
    }

    fun enterRow(view: View) {
        view.doOnPreDraw {
            if (!enabled(view)) return@doOnPreDraw
            transformed(view)
            value(view, "row", 0f, 1f, 200L, { t ->
                view.alpha = t; view.translationY = LoopA.dp(view.context, 8) * (1-t)
            })
        }
    }

    /** FLIP only retained siblings: layout/data commit immediately, visual position settles locally. */
    fun moveRows(host: ViewGroup, previous: Map<View, Float>) {
        host.doOnPreDraw {
            previous.forEach { (view, top) ->
                if (view.parent !== host || !enabled(view)) return@forEach
                val offset = top - view.top
                val startAlpha = view.alpha
                if (offset == 0f && startAlpha == 1f) return@forEach
                transformed(view)
                value(view,"row",0f,1f,200L,{ t ->
                    view.translationY = offset * (1-t); view.alpha = startAlpha+(1-startAlpha)*t
                })
            }
        }
    }

    fun removeRow(view: View) {
        val parent = view.parent as? ViewGroup ?: return
        // Snapshot before detaching; the actual row and its hit/a11y nodes leave immediately.
        if (enabled(view)) {
            val picture = android.graphics.Picture()
            view.draw(picture.beginRecording(view.width.coerceAtLeast(1), view.height.coerceAtLeast(1))); picture.endRecording()
            val x = view.left.toFloat(); val y = view.top.toFloat()
            var progress = 0f
            val ghost = object : android.graphics.drawable.Drawable() {
                override fun draw(canvas: android.graphics.Canvas) {
                    val n = canvas.saveLayerAlpha(0f, 0f, parent.width.toFloat(), parent.height.toFloat(), (255*(1-progress)).toInt())
                    canvas.translate(x, y - LoopA.dp(view.context, 4)*progress); canvas.drawPicture(picture); canvas.restoreToCount(n)
                }
                override fun setAlpha(alpha: Int) = Unit
                override fun setColorFilter(filter: android.graphics.ColorFilter?) = Unit
                @Deprecated("Drawable API") override fun getOpacity() = android.graphics.PixelFormat.TRANSLUCENT
            }
            ghost.setBounds(0,0,parent.width,parent.height); parent.overlay.add(ghost)
            value(parent, "row-remove-${System.identityHashCode(view)}", 0f,1f,180L,{ progress=it; ghost.invalidateSelf() },{ parent.overlay.remove(ghost) })
        }
        parent.removeView(view)
    }

    fun text(view: TextView, value: CharSequence, duration: Long = STATE) {
        if (view.text.toString() == value.toString()) return
        val hadText = view.text.isNotEmpty()
        if (hadText) {
            view.setTag(R.id.loop_motion_content_key, "text-before")
            contentChanged(view, value.toString(), 0, duration)
        }
        view.text = value
    }

    fun isExpanded(view: View): Boolean = (view.getTag(R.id.loop_motion_expanded) as? Boolean) ?: (view.visibility == View.VISIBLE)

    /** Accessibility/scroll presentation waits for actual measured disclosure, never for a timer. */
    fun whenSettled(view: View, action: () -> Unit) {
        val generation = disclosureGenerations[view]
        fun ready() { view.doOnPreDraw { if (generation == disclosureGenerations[view] && view.isShown && isExpanded(view)) action() } }
        val animator = running[view]?.get("height")
        if (animator == null) ready() else animator.addListener(object : AnimatorListenerAdapter() {
            private var cancelled = false
            override fun onAnimationCancel(animation: Animator) { cancelled = true }
            override fun onAnimationEnd(animation: Animator) { if (!cancelled) ready() }
        })
    }

    /** Only the changed panel is measured. Text scale and the outer content grid stay fixed. */
    fun reveal(view: View, expanded: Boolean, duration: Long = DISCLOSURE, marginDp: Int? = null) {
        disclosureGenerations[view] = (disclosureGenerations[view] ?: 0) + 1
        view.setTag(R.id.loop_motion_expanded, expanded)
        val parent = view.parent as? View ?: run { view.visibility = if (expanded) View.VISIBLE else View.GONE; return }
        val from = if (view.visibility == View.GONE) 0 else view.height
        if (!enabled(view) || parent.width == 0) {
            running[view]?.remove("height")?.cancel()
            view.visibility = if (expanded) View.VISIBLE else View.GONE
            view.layoutParams = view.layoutParams.apply {
                height = ViewGroup.LayoutParams.WRAP_CONTENT
                if (marginDp != null && this is ViewGroup.MarginLayoutParams) topMargin = if (expanded) LoopA.dp(view.context, marginDp) else 0
            }
            return
        }
        val width = (view.width.takeIf { it > 0 } ?: (parent.width - parent.paddingLeft - parent.paddingRight)).coerceAtLeast(1)
        view.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        val naturalHeight = view.measuredHeight
        val target = if (expanded) naturalHeight else 0
        val startMargin = (view.layoutParams as? ViewGroup.MarginLayoutParams)?.topMargin ?: 0
        val targetMargin = if (expanded) marginDp?.let { LoopA.dp(view.context, it) } ?: startMargin else 0
        val velocity = heightVelocities[view] ?: 0f
        var lastTime = android.os.SystemClock.uptimeMillis()
        var lastHeight = from.toFloat()
        view.visibility = View.VISIBLE
        view.layoutParams = view.layoutParams.apply { height = from }
        // Retarget with the current derivative, including the short reversal; clip only at natural bounds.
        val tangent = (velocity * duration / 1000f).coerceIn(-3f * naturalHeight, 3f * naturalHeight)
        value(view, "height", 0f, 1f, duration, { t ->
            val n = ((2*t*t*t - 3*t*t + 1)*from + (t*t*t - 2*t*t + t)*tangent + (-2*t*t*t + 3*t*t)*target).coerceIn(0f, maxOf(from,naturalHeight).toFloat())
            val now = android.os.SystemClock.uptimeMillis()
            if (now > lastTime) heightVelocities[view] = (n - lastHeight) * 1000f / (now - lastTime)
            lastTime = now; lastHeight = n
            view.layoutParams = view.layoutParams.apply {
                height = n.toInt()
                if (marginDp != null && this is ViewGroup.MarginLayoutParams) topMargin = (startMargin + (targetMargin-startMargin) * t).toInt()
            }
        }, {
            heightVelocities.remove(view)
            view.visibility = if (expanded) View.VISIBLE else View.GONE
            view.layoutParams = view.layoutParams.apply { height = ViewGroup.LayoutParams.WRAP_CONTENT }
        }, curve = android.view.animation.LinearInterpolator())
    }

    fun error(caption: TextView) {
        if (!enabled(caption)) return
        transformed(caption)
        value(caption, "error", .5f, 1f, STATE, { caption.alpha = it })
    }

    /** Animate the art inside a stationary hit target, never shrink its 48dp bounds. */
    fun press(art: View, event: MotionEvent) {
        if (!enabled(art)) { finish(art); return }
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                transformed(art)
                cancel(art, "milestone")
                springs[art]?.values?.toList()?.forEach { it.cancel() }
                if (art.translationY != 0f) spring(art, "artY", DynamicAnimation.TRANSLATION_Y, 0f, 900f, .9f)
                value(art, "press", art.scaleX, .985f, PRESS, { art.scaleX = it; art.scaleY = it })
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                running[art]?.remove("press")?.cancel()
                spring(art, "scaleX", DynamicAnimation.SCALE_X, 1f, 900f, .9f)
                spring(art, "scaleY", DynamicAnimation.SCALE_Y, 1f, 900f, .9f)
            }
        }
    }

    fun cancelSheet(view: View) { springs[view]?.remove("sheetY")?.cancel() }

    fun sheet(view: View, target: Float, velocity: Float = 0f, onUpdate: ((Float) -> Unit)? = null) {
        spring(view, "sheetY", DynamicAnimation.TRANSLATION_Y, target, 500f, 1f, onUpdate, velocity)
    }

    private fun spring(view: View, key: String, property: DynamicAnimation.ViewProperty, target: Float, stiffness: Float, damping: Float, onUpdate: ((Float) -> Unit)? = null, velocity: Float = 0f) {
        transformed(view)
        if (!enabled(view)) { property.setValue(view, target); onUpdate?.invoke(target); return }
        val existing = springs[view]?.get(key)
        if (existing?.isRunning == true) { existing.animateToFinalPosition(target); return }
        val scale = Settings.Global.getFloat(view.context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f).coerceAtLeast(.1f)
        val animation = SpringAnimation(view, property).apply {
            setStartVelocity(velocity)
            spring = SpringForce(target).apply { this.stiffness = stiffness / (scale * scale); dampingRatio = damping }
            addUpdateListener { anim, position, _ ->
                onUpdate?.invoke(position)
                if (!ValueAnimator.areAnimatorsEnabled()) { anim.cancel(); property.setValue(view, target); onUpdate?.invoke(target) }
            }
            addEndListener { _, _, _, _ ->
                if (springs[view]?.get(key) === this) { springs[view]?.remove(key); if (springs[view].isNullOrEmpty()) springs.remove(view) }
            }
        }
        springs.getOrPut(view) { mutableMapOf() }[key] = animation
        animation.start()
    }

    fun milestone(art: View) {
        if (!enabled(art) || !art.isShown) return
        transformed(art)
        running[art]?.remove("press")?.cancel()
        springs[art]?.values?.toList()?.forEach { it.cancel() }
        // A bounded impulse followed by a damped return; visual work starts after commit.
        val startScale = art.scaleX
        val startY = art.translationY
        value(art, "milestone", 0f, 1f, 80L, { t ->
            art.scaleX = startScale + (1.025f - startScale) * t; art.scaleY = art.scaleX
            art.translationY = startY + (-LoopA.dp(art.context, 4) - startY) * t
        }, {
            spring(art, "scaleX", DynamicAnimation.SCALE_X, 1f, 280f, .86f)
            spring(art, "scaleY", DynamicAnimation.SCALE_Y, 1f, 280f, .86f)
            spring(art, "artY", DynamicAnimation.TRANSLATION_Y, 0f, 280f, .86f)
        }, delay = 140L)
    }

    /** App-owned activity content only. Native system windows and return-from-IME do not replay. */
    fun register(application: Application) {
        application.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            private val fresh = java.util.Collections.newSetFromMap(WeakHashMap<Activity, Boolean>())
            override fun onActivityCreated(a: Activity, state: Bundle?) { if (state == null && (a is LoopAScreen || a is LoopMotionPeer) && a.javaClass.simpleName != "TodayActivity") fresh.add(a) }
            override fun onActivityStarted(a: Activity) {
                if (fresh.remove(a) && a.window.decorView.getTag(R.id.loop_motion_sheet) != true) {
                    if (android.os.Build.VERSION.SDK_INT >= 34) a.overrideActivityTransition(Activity.OVERRIDE_TRANSITION_OPEN, 0, 0)
                    else { @Suppress("DEPRECATION") a.overridePendingTransition(0, 0) }
                    a.findViewById<ViewGroup>(android.R.id.content)?.getChildAt(0)?.let { arrive(it, if (a is LoopMotionPeer) 0 else 24, if (a is LoopMotionPeer) 260L else NAVIGATION) }
                }
            }
            override fun onActivityPaused(a: Activity) {
                if (a.isFinishing) LoopMotionSheets.depart(a)
                // Predictive Back belongs to the OS on modern Android; do not add a second exit.
                if (android.os.Build.VERSION.SDK_INT < 34 && a.isFinishing && (a is LoopAScreen || a is LoopMotionPeer) && a.window.decorView.getTag(R.id.loop_motion_sheet) != true) {
                    @Suppress("DEPRECATION") a.overridePendingTransition(0, if (ValueAnimator.areAnimatorsEnabled()) (if (a is LoopMotionPeer) R.anim.loop_motion_peer_out else R.anim.loop_motion_activity_out) else 0)
                }
            }
            override fun onActivityStopped(a: Activity) { a.findViewById<View>(android.R.id.content)?.let { finishTree(it) } }
            override fun onActivityResumed(a: Activity) { LoopMotionSheets.resumed(a) }
            override fun onActivitySaveInstanceState(a: Activity, state: Bundle) = Unit
            override fun onActivityDestroyed(a: Activity) { fresh.remove(a); LoopMotionSheets.destroyed(a) }
        })
    }
}
