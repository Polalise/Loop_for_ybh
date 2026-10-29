/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.activities.today

import android.content.res.ColorStateList
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.Toolbar
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.button.MaterialButton
import org.isoron.uhabits.activities.common.dialogs.ShowcaseDialogBuilder as MaterialAlertDialogBuilder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.R
import org.isoron.uhabits.inject.HabitsActivityComponent
import org.isoron.uhabits.inject.create
import org.isoron.uhabits.sync.ConflictChoice
import org.isoron.uhabits.sync.PcSync
import org.isoron.uhabits.sync.SyncConflict
import org.isoron.uhabits.utils.StyledResources

class PcConnectionActivity : AppCompatActivity() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val sync by lazy { PcSync.get(this) }
    private lateinit var details: TextView
    private lateinit var statusTitle: TextView
    private lateinit var progress: ProgressBar
    private lateinit var importButton: MaterialButton
    private lateinit var syncButton: MaterialButton
    private lateinit var disconnectButton: MaterialButton
    private var busy = false
    private var failed = false
    private lateinit var content: LinearLayout
    private var lastMessage=""
    private var showDiagnostics=false
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
    private fun color(attr: Int) = StyledResources(this).getColor(attr)

    private val openFile = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runTask {
                val text = contentResolver.openInputStream(uri)?.use {
                    val bytes = ByteArray(8193)
                    var size = 0
                    while (size < bytes.size) {
                        val count = it.read(bytes, size, bytes.size - size)
                        if (count < 0) break
                        size += count
                    }
                    require(size <= 8192) { "연결 파일이 너무 큽니다." }
                    String(bytes, 0, size, Charsets.UTF_8)
                } ?: error("파일을 읽지 못했습니다.")
                sync.configure(text)
                sync.synchronize()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = (application as HabitsApplication).component
        HabitsActivityComponent::class.create(parent = app, activityContext = this).themeSwitcher.apply()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(color(R.attr.routineBackground))
        }
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
        root.addView(
            Toolbar(this).apply {
                title = "PC 연결"
                setTitleTextColor(color(R.attr.routineText))
                setNavigationIcon(R.drawable.ic_showcase_back)
                navigationContentDescription = "뒤로"
                setNavigationOnClickListener { finish() }
            },
            LinearLayout.LayoutParams(-1, dp(56))
        )
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(24))
        }
        root.addView(ScrollView(this).apply { isFillViewport = true; addView(body) }, LinearLayout.LayoutParams(-1, 0, 1f))
        content=body
        failed=savedInstanceState?.getBoolean("pcFailed") ?: false
        showDiagnostics=savedInstanceState?.getBoolean("pcDetails") ?: false
        setContentView(root)
        update(savedInstanceState?.getString("pcMessage") ?: sync.status)
    }

    private fun label(value: String, size: Float, muted: Boolean = false, bold: Boolean = false) = TextView(this).apply {
        text = org.isoron.uhabits.activities.common.views.BacklogUi(this@PcConnectionActivity).phrases(value)
        textSize = size
        setTextColor(color(if (muted) R.attr.routineMuted else R.attr.routineText))
        if (bold) setTypeface(typeface, Typeface.BOLD)
    }

    private fun actionButton(title: String, primary: Boolean, action: () -> Unit) = MaterialButton(this).apply {
        text = title
        isAllCaps = false
        letterSpacing=0f;setTypeface(typeface,Typeface.BOLD)
        textSize = 16f
        minHeight = dp(56)
        cornerRadius = dp(12)
        elevation = 0f
        stateListAnimator = null
        setTextColor(color(if (primary) R.attr.routineOnPrimary else R.attr.routineText))
        backgroundTintList = ColorStateList.valueOf(color(if (primary) R.attr.routinePrimary else R.attr.routineCompleted))
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) }
        setOnClickListener { if (!busy) action() }
    }

    private fun update(message: String = sync.status) {
        lastMessage=message
        val ui=org.isoron.uhabits.activities.common.views.BacklogUi(this)
        content.removeAllViews()
        content.addView(ui.hero(if(failed)"PC에 연결하지\n못했어요" else "내 기록을\nPC와 함께",
            if(failed)"PC와 서버 실행 상태를 확인해 주세요." else "PC가 꺼져 있어도 앱에서 기록할 수 있어요.",
            if(failed)R.drawable.ill_backlog_pc_error else R.drawable.ill_showcase_pc_pair,136))
        val card=ui.section().apply {setPadding(dp(16),dp(16),dp(16),dp(16))}
        if(!sync.isConfigured && !failed)card.addView(ui.image(R.drawable.ill_backlog_upload,72).apply {layoutParams=(layoutParams as LinearLayout.LayoutParams).apply {gravity=Gravity.CENTER_HORIZONTAL;bottomMargin=dp(10)}})
        statusTitle=label(if(busy)"동기화 중…" else if(sync.isConfigured)"연결 상태" else "아직 연결하지 않았어요",20f,bold=true)
        card.addView(statusTitle)
        if(sync.isConfigured) {
            val row=LinearLayout(this).apply {gravity=Gravity.CENTER_VERTICAL;setPadding(dp(8),dp(10),dp(8),dp(10));background=org.isoron.uhabits.activities.common.views.ShowcaseScreen.shape(this@PcConnectionActivity,R.attr.routineCompleted,12)}
            row.addView(ui.image(R.drawable.ic_showcase_pc,32))
            row.addView(ui.column().apply {setPadding(dp(12),0,0,0);addView(label("내 PC",16f,bold=true));addView(label(sync.endpoint,13f,muted=true))},LinearLayout.LayoutParams(0,-2,1f))
            row.addView(label(if(failed)"연결 실패" else "설정됨",13f).apply {if(failed)setTextColor(color(R.attr.routineError))})
            card.addView(row,LinearLayout.LayoutParams(-1,-2).apply {topMargin=dp(10)})
        } else card.addView(label("PC에서 만든 연결 파일을 가져와 주세요.",15f,muted=true).apply {setPadding(0,dp(8),0,dp(8))})
        if(failed) {
            card.addView(label("확인해 주세요",18f,bold=true).apply {setPadding(0,dp(14),0,dp(6))})
            listOf("PC에서 Loop 서버가 실행 중인지 확인해 주세요.","휴대폰의 네트워크 연결을 확인해 주세요.","계속 연결되지 않으면 진단 상세를 확인해 주세요.").forEachIndexed { index,text ->
                card.addView(label("${index+1}   $text",14f,muted=true).apply {setPadding(0,dp(6),0,dp(6))})
            }
        }
        if(sync.isConfigured)card.addView(ui.hint("앱에 남긴 기록은 유지돼요.").apply {layoutParams=LinearLayout.LayoutParams(-1,-2).apply {topMargin=dp(10)}})
        progress=ProgressBar(this).apply {isIndeterminate=true;visibility=if(busy)View.VISIBLE else View.GONE;contentDescription="PC 연결 처리 중"}
        card.addView(progress,LinearLayout.LayoutParams(dp(32),dp(32)).apply {gravity=Gravity.CENTER_HORIZONTAL})
        syncButton=actionButton(if(failed)"다시 시도" else "지금 동기화",true) {runTask {sync.synchronize()}}
        importButton=actionButton(if(sync.isConfigured)"연결 파일 다시 열기" else "연결 파일 열기",!sync.isConfigured) {openFile.launch(arrayOf("application/json","text/plain","application/octet-stream"))}
        disconnectButton=actionButton("연결 해제",false) {
            MaterialAlertDialogBuilder(this).setTitle("PC 연결 해제").setMessage("앱과 PC의 기록은 삭제하지 않습니다. 다음 연결에서 양쪽 기록을 다시 비교합니다.")
                .setPositiveButton("해제") {_,_->runTask {sync.disconnect()}}.setNegativeButton("취소",null).show()
        }
        if(sync.isConfigured)card.addView(syncButton)
        card.addView(importButton)
        if(sync.isConfigured || failed) {
            card.addView(ui.button("진단 상세") {showDiagnostics=!showDiagnostics;update(lastMessage)}.apply {backgroundTintList=ColorStateList.valueOf(android.graphics.Color.TRANSPARENT);strokeWidth=dp(1);strokeColor=ColorStateList.valueOf(color(R.attr.routineOutline))})
            if(showDiagnostics)card.addView(label("${if(sync.isConfigured)"PC 주소 · ${sync.endpoint}\n" else ""}$lastMessage",14f,muted=true).apply {setPadding(0,dp(8),0,dp(8))})
        }
        if(sync.isConfigured)card.addView(disconnectButton.apply {backgroundTintList=ColorStateList.valueOf(android.graphics.Color.TRANSPARENT)})
        content.addView(card)
        if(!sync.isConfigured && !failed) {
            val guide=ui.section("연결 방법")
            val steps=listOf(Triple(R.drawable.ic_showcase_pc,"PC에서 Loop 서버 실행","PC 앱에서 연결 파일을 준비해요."),Triple(R.drawable.ic_showcase_backup,"연결 파일을 휴대폰으로 복사","준비한 파일을 이 휴대폰으로 가져와요."),Triple(R.drawable.ic_showcase_restore,"파일을 열어 동기화","위의 연결 파일 열기에서 선택해 주세요."))
            steps.forEachIndexed { i,(icon,title,subtitle) ->
                guide.addView(LinearLayout(this).apply {
                    gravity=Gravity.CENTER_VERTICAL;minimumHeight=dp(56);setPadding(0,dp(6),0,dp(6))
                    addView(ui.text("${i+1}",16f,true).apply {gravity=Gravity.CENTER;background=org.isoron.uhabits.activities.common.views.ShowcaseScreen.shape(this@PcConnectionActivity,R.attr.routineCompleted,16)},LinearLayout.LayoutParams(dp(32),dp(32)))
                    addView(ui.image(icon,32).apply {layoutParams=(layoutParams as LinearLayout.LayoutParams).apply {marginStart=dp(8);marginEnd=dp(8)}})
                    addView(ui.column().apply {addView(label(title,15f,bold=true));addView(label(subtitle,13f,muted=true))},LinearLayout.LayoutParams(0,-2,1f))
                })
            }
            content.addView(guide);content.addView(ui.hint("연결 전에도 앱 기록은 유지돼요."))
        }
        listOf(importButton,syncButton,disconnectButton).forEach {it.isEnabled=!busy}
    }
    override fun onSaveInstanceState(outState:Bundle) {
        super.onSaveInstanceState(outState);outState.putBoolean("pcFailed",failed);outState.putBoolean("pcDetails",showDiagnostics);outState.putString("pcMessage",if(busy)"다시 동기화해 상태를 확인해 주세요." else lastMessage)
    }

    private fun runTask(operation: suspend () -> Unit) {
        if (busy) return
        busy = true
        failed = false
        update("처리 중…")
        scope.launch {
            var message: String? = null
            try {
                withContext(Dispatchers.IO) { operation() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: SyncConflict) {
                if (!isFinishing && !isDestroyed) {
                    SyncConflictSheet.show(this@PcConnectionActivity, e) { choice -> runTask { sync.synchronize(choice) } }
                }
            } catch (e: Exception) {
                failed = true
                message = if (e is java.net.ConnectException || e is java.net.SocketTimeoutException) {
                    "PC에 연결하지 못했습니다. PC와 서버 실행 상태를 확인하고 다시 시도해 주세요. 앱 기록은 유지됩니다."
                } else {
                    e.message ?: "연결하지 못했습니다. 앱 기록은 유지됩니다."
                }
            } finally {
                busy = false
                if (!isFinishing && !isDestroyed) update(message ?: sync.status)
            }
        }
    }

    override fun onDestroy() { scope.cancel(); super.onDestroy() }
}
