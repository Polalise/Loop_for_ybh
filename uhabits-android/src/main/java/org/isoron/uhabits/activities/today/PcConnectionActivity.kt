/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.activities.today

import android.os.Bundle
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import org.isoron.uhabits.activities.common.views.LoopAScreen
import org.isoron.uhabits.activities.common.views.LoopA
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.button.MaterialButton
import org.isoron.uhabits.activities.common.views.LoopAAlertDialogBuilder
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
import org.isoron.uhabits.sync.SyncBlocked
import org.isoron.uhabits.sync.SyncConflict
import org.isoron.uhabits.sync.SyncRecovery
import org.isoron.uhabits.utils.sres

class PcConnectionActivity : AppCompatActivity(), LoopAScreen {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val sync by lazy { PcSync.get(this) }
    private lateinit var details: TextView
    private lateinit var statusHeading: TextView
    private lateinit var root: LinearLayout
    private var busy = false
    private var lastFailed = false
    private var lastMessage = ""
    private val openFile = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runTask {
                val text = contentResolver.openInputStream(uri)?.use {
                    val bytes = ByteArray(8193)
                    var size = 0
                    while (size < bytes.size) { val count = it.read(bytes, size, bytes.size - size); if (count < 0) break; size += count }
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
        val padding = LoopA.dp(this, 24)
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(padding, LoopA.dp(this@PcConnectionActivity, 12), padding, padding)
            setBackgroundColor(sres.getColor(R.attr.routineBackground))
        }
        fun label(text: String, size: Float) = TextView(this).apply { this.text = text; textSize = size; LoopA.text(this); LoopA.lineHeight(this, 1.4f); setTextColor(sres.getColor(R.attr.routineText)) }
        root.addView(LinearLayout(this).apply {
            gravity = android.view.Gravity.CENTER_VERTICAL; minimumHeight = LoopA.dp(this@PcConnectionActivity, 112)
            setPadding(LoopA.dp(this@PcConnectionActivity, 20), LoopA.dp(this@PcConnectionActivity, 18), LoopA.dp(this@PcConnectionActivity, 20), LoopA.dp(this@PcConnectionActivity, 18))
            background = LoopA.shape(context, sres.getColor(R.attr.routineCompleted))
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                addView(label("내 기록을 PC와 함께", 21f).apply { LoopA.text(this, 600) })
                addView(label("PC가 꺼져 있어도 앱에서 기록할 수 있어요.", 13f).apply { setTextColor(sres.getColor(R.attr.routineMuted)); LoopA.lineHeight(this, 1.7f); setPadding(0, LoopA.dp(context, 5), 0, 0) })
            }, LinearLayout.LayoutParams(0, -2, 1f))
            addView(android.widget.ImageView(context).apply { setImageResource(R.drawable.ic_showcase_project); importantForAccessibility = android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO }, LinearLayout.LayoutParams(LoopA.dp(context, 58), LoopA.dp(context, 58)).apply { marginStart = LoopA.dp(context, 16) })
        })
        statusHeading = label("", 20f).apply { LoopA.text(this, 600); setPadding(0, LoopA.dp(context, 26), 0, LoopA.dp(context, 12)) }
        root.addView(statusHeading)
        root.addView(label("기록은 이 PC와 앱에 보관합니다. PC가 꺼져 있어도 앱에서 체크할 수 있고 다음 연결 때 합칩니다.", 14f).apply { LoopA.lineHeight(this, 1.9f); setTextColor(sres.getColor(R.attr.routineMuted)) })
        details = label("", 14f).apply { LoopA.text(this); LoopA.lineHeight(this, 1.7f); setPadding(0, LoopA.dp(context, 24), 0, LoopA.dp(context, 12)) }; root.addView(details)
        fun button(title: String, primary: Boolean = false, action: () -> Unit) {
            root.addView(
                androidx.appcompat.widget.AppCompatButton(this).apply {
                    text = title; textSize = 15f; isAllCaps = false; minHeight = LoopA.dp(this@PcConnectionActivity, 50); minimumHeight = minHeight; elevation = 0f; stateListAnimator = null; LoopA.text(this, 600)
                    setPadding(LoopA.dp(context, 12), 0, LoopA.dp(context, 12), 0)
                    setTextColor(sres.getColor(R.attr.routinePrimary))
                    backgroundTintList = null; background = LoopA.shape(context, sres.getColor(R.attr.routineCompleted), 12)
                    setOnClickListener { if (!busy) action() }
                }, LinearLayout.LayoutParams(-1, -2)
            )
        }
        button("연결 파일 열기", !sync.isConfigured) { openFile.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }
        button("지금 동기화", sync.isConfigured) { runTask { sync.synchronize(manual = true) } }
        button("연결 해제") {
            LoopAAlertDialogBuilder(this).setTitle("PC 연결 해제")
                .setMessage("앱과 PC의 기록은 삭제하지 않습니다. 다음 연결에서 양쪽 기록을 다시 비교합니다.")
                .setPositiveButton("해제") { _, _ -> runTask { sync.disconnect() } }.setNegativeButton("취소", null).show()
        }
        button("돌아가기") { finish() }
        root.addView(label("앱에 남긴 기록은 유지돼요.", 12f).apply { LoopA.lineHeight(this, 1.7f); setTextColor(sres.getColor(R.attr.routineMuted)); setPadding(0, LoopA.dp(context, 24), 0, 0) })
        val outer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(sres.getColor(R.attr.routineBackground)) }
        ViewCompat.setOnApplyWindowInsetsListener(outer) { target, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            target.setPadding(bars.left, bars.top, bars.right, bars.bottom); insets
        }
        outer.addView(LinearLayout(this).apply {
            gravity = android.view.Gravity.CENTER_VERTICAL; setPadding(LoopA.dp(context, 16), 0, LoopA.dp(context, 16), 0)
            addView(RoutineIcon(context, "back").apply { contentDescription = "PC 연결 닫기"; isClickable = true; isFocusable = true; setOnClickListener { finish() } }, LinearLayout.LayoutParams(LoopA.dp(context, 48), LoopA.dp(context, 48)))
            addView(label("PC 연결", 18f).apply { gravity = android.view.Gravity.CENTER; LoopA.role(this, LoopA.TypeRole.TITLE) }, LinearLayout.LayoutParams(0, -2, 1f))
            addView(android.view.View(context), LinearLayout.LayoutParams(LoopA.dp(context, 48), LoopA.dp(context, 48)))
        }, LinearLayout.LayoutParams(-1, LoopA.dp(this, 56)))
        outer.addView(ScrollView(this).apply { addView(root) }, LinearLayout.LayoutParams(-1, 0, 1f))
        LoopA.surface(outer); setContentView(outer); LoopA.window(this)
        update(savedInstanceState?.getString("pcMessage") ?: sync.status, savedInstanceState?.getBoolean("pcFailed") ?: false)
        // A stop from a background sync (e.g. on the today screen) is answered here.
        sync.blocked?.let { stop -> root.post { if (!isFinishing && !isDestroyed && !busy) showSafety(stop) } }
    }

    private fun showSafety(stop: SyncBlocked) {
        SyncSafetySheet.show(this, stop) { recovery ->
            // The earlier conflict choice only confirms this same deletion. Merging all records compares
            // every record again, so differing values go back to the conflict sheet instead of a blanket choice.
            val choice = if (recovery == SyncRecovery.APPLY_DELETIONS) stop.choice else null
            runTask { sync.synchronize(choice, recovery, stop.deletions) }
        }
    }

    private fun update(message: String = sync.status, failed: Boolean = lastFailed) {
        lastMessage = message; lastFailed = failed
        org.isoron.uhabits.activities.common.views.LoopMotion.text(statusHeading, when {
            failed && sync.isConfigured -> "PC에 연결하지 못했어요"
            sync.isConfigured -> "PC와 연결되어 있어요"
            else -> "아직 연결하지 않았어요"
        })
        org.isoron.uhabits.activities.common.views.LoopMotion.text(details, if (sync.isConfigured) android.text.SpannableString("${sync.endpoint}\n$message").apply {
            setSpan(android.text.style.ForegroundColorSpan(LoopA.color(this@PcConnectionActivity, R.attr.routineMuted)), 0, sync.endpoint.length, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        } else message)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean("pcFailed", lastFailed)
        outState.putString("pcMessage", if (busy) "다시 동기화해 상태를 확인해 주세요." else lastMessage)
    }
    private fun runTask(operation: suspend () -> Unit) {
        if (busy) return
        busy = true; lastFailed = false
        for (i in 0 until root.childCount) (root.getChildAt(i) as? android.widget.Button)?.isEnabled = false
        update("처리 중…")
        scope.launch {
            var message: String? = null
            try { withContext(Dispatchers.IO) { operation() } }
            catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: SyncBlocked) {
                if (!isFinishing && !isDestroyed) showSafety(e)
            } catch (e: SyncConflict) {
                if (!isFinishing && !isDestroyed) SyncConflictSheet.show(this@PcConnectionActivity, e) { choice ->
                    runTask { sync.synchronize(choice, e.recovery, preserve = e.takeIf { it.preservation != null }) }
                }
            } catch (e: Exception) {
                lastFailed = true
                message = if (e is java.net.ConnectException || e is java.net.SocketTimeoutException) "PC에 연결하지 못했습니다. PC와 서버 실행 상태를 확인하세요. 앱 기록은 유지됩니다." else e.message ?: "연결하지 못했습니다. 앱 기록은 유지됩니다."
            } finally {
                busy = false
                if (!isFinishing && !isDestroyed) {
                    update(message ?: sync.status)
                    for (i in 0 until root.childCount) (root.getChildAt(i) as? android.widget.Button)?.isEnabled = true
                }
            }
        }
    }

    override fun onDestroy() { scope.cancel(); super.onDestroy() }
}
