/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.activities.common.views

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.Window
import android.widget.FrameLayout
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.doOnPreDraw
import org.isoron.uhabits.R

/** Scrim alpha is independent of the moving surface; insets and geometry are unchanged. */
open class LoopMotionScrimLayout(context: Context, val tint: Int) : FrameLayout(context) {
    private val paint = Paint()
    var dimFraction = 1f
        set(value) { field = value.coerceIn(0f, 1f); invalidate() }
    init { setWillNotDraw(false) }
    override fun onDraw(canvas: Canvas) {
        paint.color = tint
        paint.alpha = (android.graphics.Color.alpha(tint) * dimFraction).toInt()
        canvas.drawRect(0f, paddingTop.toFloat(), width.toFloat(), (height - paddingBottom).toFloat(), paint)
    }
}

object LoopMotionSheets {
    private val activities = mutableListOf<java.lang.ref.WeakReference<android.app.Activity>>()
    private val bindings = java.util.WeakHashMap<Window, java.lang.ref.WeakReference<Binding>>()
    private val departures = java.util.WeakHashMap<View, android.graphics.drawable.Drawable>()
    fun resumed(activity: android.app.Activity) {
        activities.removeAll { it.get() == null || it.get() === activity }
        activities.add(java.lang.ref.WeakReference(activity))
    }
    fun destroyed(activity: android.app.Activity) { activities.removeAll { it.get() == null || it.get() === activity } }
    fun depart(activity: android.app.Activity) { bindings[activity.window]?.get()?.depart() }

    private class Binding(val body: View, val root: LoopMotionScrimLayout, val window: Window?) {
        private val location = IntArray(2)
        private val rootLocation = IntArray(2)
        private var departed = false
        private var picture: android.graphics.Picture? = null
        var dirty = true
        fun locate() {
            body.getLocationOnScreen(location); root.getLocationOnScreen(rootLocation)
            if (!dirty || !LoopMotion.enabled(body) || body.width <= 0 || body.height <= 0) return
            // Record while every child still has AttachInfo. Drawing a detached ScrollView is invalid on API28.
            val frame = android.graphics.Picture()
            body.draw(frame.beginRecording(body.width,body.height)); frame.endRecording()
            picture = frame; dirty = false
        }
        fun depart() {
            if (departed || !android.animation.ValueAnimator.areAnimatorsEnabled() || body.width <= 0 || body.height <= 0) return
            departed = true
            val owner = LoopMotion.activity(root.context)
            val host = if (owner?.window !== window) owner else activities.asReversed().mapNotNull { it.get() }
                .firstOrNull { it !== owner && !it.isFinishing && !it.isDestroyed && it.window.decorView.isAttachedToWindow && it.window.decorView.isShown }
            val decor = host?.window?.decorView as? android.view.ViewGroup ?: return
            if (!decor.isAttachedToWindow || host.isFinishing || host.isDestroyed) return
            clearDeparture(decor)
            val origin = IntArray(2); decor.getLocationOnScreen(origin)
            val picture = picture ?: return
            val x = (location[0]-origin[0]).toFloat(); val y = (location[1]-origin[1]).toFloat()
            val top = (rootLocation[1]-origin[1]+root.paddingTop).toFloat()
            val bottom = (rootLocation[1]-origin[1]+root.height-root.paddingBottom).toFloat()
            val height = body.height.toFloat()
            val initialDim = root.dimFraction
            var travel = 0f; var dim = initialDim
            val ghost = object : android.graphics.drawable.Drawable() {
                private val paint = Paint()
                override fun draw(canvas: Canvas) {
                    paint.color = root.tint; paint.alpha = (android.graphics.Color.alpha(root.tint)*dim).toInt()
                    canvas.drawRect(0f,top,decor.width.toFloat(),bottom,paint)
                    val save = canvas.save(); canvas.clipRect(0f,top,decor.width.toFloat(),bottom)
                    canvas.translate(x,y+height*travel); canvas.drawPicture(picture); canvas.restoreToCount(save)
                }
                override fun setAlpha(alpha: Int) = Unit
                override fun setColorFilter(filter: android.graphics.ColorFilter?) = Unit
                @Deprecated("Drawable API") override fun getOpacity() = android.graphics.PixelFormat.TRANSLUCENT
            }
            ghost.setBounds(0,0,decor.width,decor.height)
            decor.overlay.add(ghost); departures[decor] = ghost
            // The real window/callback has already closed. This drawable has no input or a11y nodes.
            LoopMotion.value(decor,"sheet-exit-dim",initialDim,0f,160L,{ dim=it;ghost.invalidateSelf() })
            LoopMotion.value(decor,"sheet-exit-body",0f,1f,260L,{ travel=it;ghost.invalidateSelf() },{
                if (departures[decor] === ghost) { decor.overlay.remove(ghost);departures.remove(decor) }
            },curve=LoopMotion.exit)
        }
    }
    private fun clearDeparture(decor: View) {
        LoopMotion.cancel(decor,"sheet-exit-dim");LoopMotion.cancel(decor,"sheet-exit-body")
        departures.remove(decor)?.let { (decor as? android.view.ViewGroup)?.overlay?.remove(it) }
    }
    /** Existing dismiss/cancel/choice callbacks remain owned by the real dialog. */
    fun install(body: View, root: LoopMotionScrimLayout, window: Window?, close: () -> Unit) {
        if (root.getTag(R.id.loop_motion_sheet) == true) return
        root.setTag(R.id.loop_motion_sheet, true)
        LoopMotionInsets.install(root)
        window?.decorView?.setTag(R.id.loop_motion_sheet, true)
        val owner = LoopMotion.activity(root.context)
        owner?.window?.decorView?.let { clearDeparture(it) }
        val binding = Binding(body,root,window)
        if (window != null) bindings[window] = java.lang.ref.WeakReference(binding)
        root.setTag(R.id.loop_motion_binding,binding)
        root.viewTreeObserver.addOnGlobalLayoutListener { binding.dirty = true }
        root.viewTreeObserver.addOnPreDrawListener { binding.locate(); true }
        // An external activity without an underlying app window keeps its native window fallback.
        val hasHost = owner?.window !== window || activities.any { it.get()?.let { a -> a !== owner && !a.isFinishing && a.window.decorView.isAttachedToWindow && a.window.decorView.isShown } == true }
        window?.setWindowAnimations(if (!hasHost && android.animation.ValueAnimator.areAnimatorsEnabled()) R.style.LoopMotionSheetWindow else 0)
        var tracker: VelocityTracker? = null
        var startY = 0f
        var dragging = false
        fun enter() {
            root.doOnPreDraw {
                if (!LoopMotion.enabled(body)) { root.dimFraction = 1f; body.translationY = 0f; return@doOnPreDraw }
                body.translationY = body.height.toFloat()
                root.dimFraction = 0f
                LoopMotion.value(root, "scrim", 0f, 1f, 180L, { root.dimFraction = it })
                LoopMotion.sheet(body, 0f)
            }
        }
        root.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) { enter() }
            override fun onViewDetachedFromWindow(v: View) { binding.depart(); if (window != null) bindings.remove(window); tracker?.recycle(); tracker = null; dragging = false; LoopMotion.finish(root); LoopMotion.finish(body); root.dimFraction = 1f }
        })
        if (root.isAttachedToWindow) enter()
        body.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    val ime = ViewCompat.getRootWindowInsets(body)?.isVisible(WindowInsetsCompat.Type.ime()) == true
                    // This is the existing handle strip, not the scrollable title/list/clock.
                    if (event.y > LoopA.dp(body.context, 26) || ime || !LoopMotion.enabled(body)) false else {
                        LoopMotion.cancelSheet(body); LoopMotion.cancel(root, "scrim")
                        startY = event.rawY - body.translationY
                        tracker?.recycle(); tracker = VelocityTracker.obtain().also { it.addMovement(event) }
                        dragging = true; true
                    }
                }
                MotionEvent.ACTION_MOVE -> if (!dragging) false else {
                    tracker?.addMovement(event)
                    body.translationY = (event.rawY - startY).coerceAtLeast(0f)
                    root.dimFraction = 1 - (body.translationY / body.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (!dragging) false else {
                    tracker?.addMovement(event); tracker?.computeCurrentVelocity(1000)
                    val velocity = tracker?.yVelocity ?: 0f
                    val speed = velocity / body.resources.displayMetrics.density
                    val dismiss = event.actionMasked == MotionEvent.ACTION_UP && (body.translationY > body.height * .25f || speed > 900f)
                    tracker?.recycle(); tracker = null; dragging = false
                    if (dismiss) close() else LoopMotion.sheet(body, 0f, velocity) {
                        root.dimFraction = 1 - (it / body.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                    }
                    true
                }
                else -> false
            }
        }
    }
}
