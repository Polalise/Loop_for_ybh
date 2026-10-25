/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.activities.today

import android.os.Bundle
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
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
import org.isoron.uhabits.utils.sres

class PcConnectionActivity : AppCompatActivity() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val sync by lazy { PcSync.get(this) }
    private lateinit var details: TextView
    private lateinit var root: LinearLayout
    private var busy = false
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
        val padding = (20 * resources.displayMetrics.density).toInt()
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(padding, padding, padding, padding)
            setBackgroundColor(sres.getColor(R.attr.routineBackground))
        }
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(padding + bars.left, padding + bars.top, padding + bars.right, padding + bars.bottom)
            insets
        }
        fun label(text: String, size: Float) = TextView(this).apply { this.text = text; textSize = size; setTextColor(sres.getColor(R.attr.routineText)); setPadding(0, padding / 2, 0, padding / 2) }
        root.addView(label("PC 연결", 26f))
        root.addView(label("기록은 이 PC와 앱에 보관합니다. PC가 꺼져 있어도 앱에서 체크할 수 있고 다음 연결 때 합칩니다.", 16f))
        details = label("", 15f); root.addView(details)
        fun button(title: String, primary: Boolean = false, action: () -> Unit) {
            root.addView(
                MaterialButton(this).apply {
                    text = title; isAllCaps = false; minHeight = (56 * resources.displayMetrics.density).toInt()
                    setTextColor(sres.getColor(if (primary) R.attr.routineOnPrimary else R.attr.routineText))
                    backgroundTintList = android.content.res.ColorStateList.valueOf(sres.getColor(if (primary) R.attr.routinePrimary else R.attr.routineCompleted))
                    setOnClickListener { if (!busy) action() }
                }
            )
        }
        button("연결 파일 열기", !sync.isConfigured) { openFile.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }
        button("지금 동기화", sync.isConfigured) { runTask { sync.synchronize() } }
        button("연결 해제") {
            MaterialAlertDialogBuilder(this).setTitle("PC 연결 해제")
                .setMessage("앱과 PC의 기록은 삭제하지 않습니다. 다음 연결에서 양쪽 기록을 다시 비교합니다.")
                .setPositiveButton("해제") { _, _ -> runTask { sync.disconnect() } }.setNegativeButton("취소", null).show()
        }
        button("돌아가기") { finish() }
        setContentView(ScrollView(this).apply { addView(root) })
        update()
    }

    private fun update(message: String = sync.status) { details.text = if (sync.isConfigured) "${sync.endpoint}\n$message" else message }

    private fun runTask(operation: suspend () -> Unit) {
        if (busy) return
        busy = true
        for (i in 0 until root.childCount) if (root.getChildAt(i) is MaterialButton) root.getChildAt(i).isEnabled = false
        update("처리 중…")
        scope.launch {
            try { withContext(Dispatchers.IO) { operation() }; update() } catch (e: SyncConflict) {
                update()
                MaterialAlertDialogBuilder(this@PcConnectionActivity).setTitle("양쪽에서 수정한 기록")
                    .setMessage(e.labels.take(8).joinToString("\n") + "\n\n충돌한 항목에 어떤 내용을 사용할까요? 나머지 변경은 함께 합칩니다. PC 변경 이력은 유지됩니다.")
                    .setPositiveButton("앱 내용 사용") { _, _ -> runTask { sync.synchronize(ConflictChoice.APP) } }
                    .setNegativeButton("PC 내용 사용") { _, _ -> runTask { sync.synchronize(ConflictChoice.PC) } }
                    .setNeutralButton("나중에", null).show()
            } catch (e: Exception) {
                val message = if (e is java.net.ConnectException || e is java.net.SocketTimeoutException) "PC에 연결하지 못했습니다. PC와 서버 실행 상태를 확인하세요. 앱 기록은 유지됩니다." else e.message ?: "연결하지 못했습니다. 앱 기록은 유지됩니다."
                update(message)
            } finally {
                busy = false
                for (i in 0 until root.childCount) if (root.getChildAt(i) is MaterialButton) root.getChildAt(i).isEnabled = true
            }
        }
    }

    override fun onDestroy() { scope.cancel(); super.onDestroy() }
}
