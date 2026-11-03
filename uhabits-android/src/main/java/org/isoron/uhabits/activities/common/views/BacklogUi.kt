/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.activities.common.views

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.widget.Toolbar
import com.google.android.material.button.MaterialButton
import org.isoron.uhabits.R
import org.isoron.uhabits.utils.StyledResources

/** Native composition shared by the approved settings, connection and selection concepts. */
class BacklogUi(val context: Context) {
    /** Keep Korean words together without altering the readable/accessibility string. */
    fun phrases(value: CharSequence): CharSequence = android.text.SpannableString(value).apply {
        Regex("[가-힣A-Za-z·]+[.!?]?").findAll(value).filter { it.value.length in 2..12 }.forEach { word ->
            setSpan(object: android.text.style.ReplacementSpan() {
                override fun getSize(paint:android.graphics.Paint,text:CharSequence,start:Int,end:Int,fm:android.graphics.Paint.FontMetricsInt?):Int {
                    if(fm!=null)paint.getFontMetricsInt(fm)
                    return kotlin.math.ceil(paint.measureText(text,start,end).toDouble()).toInt()
                }
                override fun draw(canvas:android.graphics.Canvas,text:CharSequence,start:Int,end:Int,x:Float,top:Int,y:Int,bottom:Int,paint:android.graphics.Paint) {canvas.drawText(text,start,end,x,y.toFloat(),paint)}
            },word.range.first,word.range.last+1,android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }
    fun dp(n: Int) = ShowcaseScreen.dp(context, n)
    fun color(attr: Int) = StyledResources(context).getColor(attr)
    fun column() = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    fun text(value: String, size: Float = 16f, bold: Boolean = false, muted: Boolean = false) =
        ShowcaseScreen.text(context, value, size, muted).apply {
            text=phrases(value)
            if (bold) setTypeface(typeface, Typeface.BOLD)
            breakStrategy=android.text.Layout.BREAK_STRATEGY_BALANCED
        }
    fun image(resource: Int, size: Int) = object:androidx.appcompat.widget.AppCompatImageView(context) {
        override fun onSizeChanged(w:Int,h:Int,oldw:Int,oldh:Int) {
            super.onSizeChanged(w,h,oldw,oldh)
            val bounds=when(resource) {
                R.drawable.ill_backlog_analysis -> floatArrayOf(88f/384,44f/256,297f/384,213f/256)
                R.drawable.ill_backlog_automation -> floatArrayOf(85f/384,95f/384,340f/384,291f/384)
                R.drawable.ill_backlog_data -> floatArrayOf(69f/384,73f/384,337f/384,321f/384)
                R.drawable.ill_backlog_settings -> floatArrayOf(61f/384,59f/384,332f/384,333f/384)
                R.drawable.ill_backlog_empty_checklist -> floatArrayOf(107f/384,32f/256,302f/384,223f/256)
                R.drawable.ill_backlog_pc_error -> floatArrayOf(78f/384,35f/256,335f/384,234f/256)
                R.drawable.ill_backlog_upload -> floatArrayOf(88f/384,45f/307,314f/384,267f/307)
                else -> return
            }
            val d=drawable?:return;val dw=d.intrinsicWidth.toFloat();val dh=d.intrinsicHeight.toFloat()
            val bw=(bounds[2]-bounds[0])*dw;val bh=(bounds[3]-bounds[1])*dh
            val scale=minOf(w/bw,h/bh)
            scaleType=ScaleType.MATRIX
            imageMatrix=android.graphics.Matrix().apply {setScale(scale,scale);postTranslate((w-bw*scale)/2-bounds[0]*dw*scale,(h-bh*scale)/2-bounds[1]*dh*scale)}
        }
    }.apply {
        setImageResource(resource); scaleType = ImageView.ScaleType.FIT_CENTER
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        layoutParams = LinearLayout.LayoutParams(dp(size), dp(size))
    }
    fun toolbar(title: String, back: () -> Unit) = Toolbar(context).apply {
        this.title = title; setNavigationIcon(R.drawable.ic_showcase_back)
        navigationContentDescription = "뒤로"; setNavigationOnClickListener { back() }
        ShowcaseScreen.toolbar(this)
    }
    fun section(title: String? = null) = column().apply {
        setPadding(dp(12), dp(12), dp(12), dp(12))
        background = ShowcaseScreen.shape(context, R.attr.routineSurface)
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) }
        if (title != null) addView(text(title, 18f, true).apply { setPadding(0, 0, 0, dp(8)) })
    }
    fun hero(title: String, subtitle: String, asset: Int, artworkSize: Int = 128): View = column().apply {
        setPadding(0, dp(8), 0, dp(12))
        addView(LinearLayout(context).apply {
            gravity=Gravity.CENTER_VERTICAL
            addView(text(title,24f,true),LinearLayout.LayoutParams(0,-2,1f))
            addView(image(asset,if(context.resources.configuration.fontScale>1.15f)(artworkSize*0.85).toInt() else artworkSize))
        })
        addView(text(subtitle,15f,muted=true).apply {setPadding(0,dp(4),0,0)})
    }
    fun button(label: String, primary: Boolean = false, action: () -> Unit) = MaterialButton(context).apply {
        text = label; textSize = 16f; isAllCaps = false;letterSpacing=0f;setTypeface(typeface,Typeface.BOLD)
        minHeight = dp(52); minimumWidth = dp(48); cornerRadius = dp(12)
        elevation = 0f; stateListAnimator = null
        setTextColor(color(if (primary) R.attr.routineOnPrimary else R.attr.routinePrimary))
        backgroundTintList = ColorStateList.valueOf(color(if (primary) R.attr.routinePrimary else R.attr.routineCompleted))
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) }
        setOnClickListener { action() }
    }
    fun hint(value: String) = text(value, 14f, muted = true).apply {
        setPadding(dp(12), dp(12), dp(12), dp(12))
        background = ShowcaseScreen.shape(context, R.attr.routineCompleted, 12)
    }
}
