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
import com.google.android.material.dialog.MaterialAlertDialogBuilder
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
        body.addView(
            ImageView(this).apply {
                setImageResource(R.drawable.ill_showcase_pc_pair)
                scaleType = ImageView.ScaleType.FIT_CENTER
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            },
            LinearLayout.LayoutParams(-1, dp(180))
        )
        body.addView(label("내 기록을 PC와 함께", 24f, bold = true).apply { gravity = Gravity.CENTER })
        body.addView(
            label("PC가 꺼져 있어도 앱에서 기록하고, 다음 연결 때 변경 내용을 합칩니다.", 15f, muted = true).apply {
                gravity = Gravity.CENTER
                setPadding(dp(4), dp(8), dp(4), dp(20))
            }
        )
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(16))
            setBackgroundResource(R.drawable.bg_showcase_card)
        }
        statusTitle = label("", 19f, bold = true)
        details = label("", 15f, muted = true).apply {
            setPadding(0, dp(8), 0, dp(12))
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        progress = ProgressBar(this).apply {
            isIndeterminate = true
            contentDescription = "PC 연결 처리 중"
            visibility = View.GONE
            indeterminateTintList = ColorStateList.valueOf(color(R.attr.routinePrimary))
        }
        card.addView(statusTitle)
        card.addView(details)
        card.addView(progress, LinearLayout.LayoutParams(dp(32), dp(32)).apply { gravity = Gravity.CENTER_HORIZONTAL; bottomMargin = dp(12) })
        importButton = actionButton("연결 파일 열기", true) { openFile.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }
        syncButton = actionButton("지금 동기화", true) { runTask { sync.synchronize() } }
        disconnectButton = actionButton("연결 해제", false) {
            MaterialAlertDialogBuilder(this).setTitle("PC 연결 해제")
                .setMessage("앱과 PC의 기록은 삭제하지 않습니다. 다음 연결에서 양쪽 기록을 다시 비교합니다.")
                .setPositiveButton("해제") { _, _ -> runTask { sync.disconnect() } }.setNegativeButton("취소", null).show()
        }
        card.addView(syncButton)
        card.addView(importButton)
        card.addView(disconnectButton)
        body.addView(card)
        body.addView(label("연결은 어떻게 하나요?", 18f, bold = true).apply { setPadding(0, dp(24), 0, dp(8)) })
        body.addView(label("1   PC에서 Loop 서버 실행\n2   PC의 연결 파일을 휴대폰으로 복사\n3   연결 파일을 열어 동기화", 15f).apply { setLineSpacing(dp(8).toFloat(), 1f) })
        body.addView(label("연결 전에도 앱의 기록은 그대로 유지됩니다.", 14f, muted = true).apply { setPadding(0, dp(16), 0, 0) })
        setContentView(root)
        update()
    }

    private fun label(value: String, size: Float, muted: Boolean = false, bold: Boolean = false) = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(color(if (muted) R.attr.routineMuted else R.attr.routineText))
        if (bold) setTypeface(typeface, Typeface.BOLD)
    }

    private fun actionButton(title: String, primary: Boolean, action: () -> Unit) = MaterialButton(this).apply {
        text = title
        isAllCaps = false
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
        statusTitle.text = if (busy) "동기화 중…" else if (sync.isConfigured) "PC 연결이 설정되어 있어요" else "아직 연결하지 않았어요"
        details.text = if (sync.isConfigured) "${sync.endpoint}\n$message" else if (message == "PC 연결 안 됨") "PC에서 만든 연결 파일을 가져와 주세요." else message
        progress.visibility = if (busy) View.VISIBLE else View.GONE
        syncButton.visibility = if (sync.isConfigured) View.VISIBLE else View.GONE
        disconnectButton.visibility = syncButton.visibility
        importButton.text = if (sync.isConfigured) "연결 파일 다시 열기" else "연결 파일 열기"
        importButton.setTextColor(color(if (sync.isConfigured) R.attr.routineText else R.attr.routineOnPrimary))
        importButton.backgroundTintList = ColorStateList.valueOf(color(if (sync.isConfigured) R.attr.routineCompleted else R.attr.routinePrimary))
        listOf(importButton, syncButton, disconnectButton).forEach { it.isEnabled = !busy }
    }

    private fun runTask(operation: suspend () -> Unit) {
        if (busy) return
        busy = true
        update("처리 중…")
        scope.launch {
            var message: String? = null
            try {
                withContext(Dispatchers.IO) { operation() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: SyncConflict) {
                if (!isFinishing && !isDestroyed) {
                    org.isoron.uhabits.activities.common.dialogs.showShowcaseConflictDialog(
                        this@PcConnectionActivity,
                        "양쪽에서 수정한 기록",
                        e.labels.take(8).joinToString("\n") + "\n\n충돌한 항목에 어떤 내용을 사용할까요? 나머지 변경은 함께 합칩니다. PC 변경 이력은 유지됩니다.",
                        "앱 내용 사용",
                        "PC 내용 사용",
                        onApp = { runTask { sync.synchronize(ConflictChoice.APP) } },
                        onPc = { runTask { sync.synchronize(ConflictChoice.PC) } }
                    )
                }
            } catch (e: Exception) {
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
