package app.douvoice.ime

import android.accessibilityservice.AccessibilityService
import android.app.Activity
import android.app.KeyguardManager
import android.content.*
import android.graphics.Bitmap
import android.os.*
import android.view.ActionMode
import android.view.Menu
import android.view.MenuItem
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.*
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions

class ScreenTextActivity : Activity() {
    fun interface Result { fun finish(value: String?, error: String?) }

    companion object {
        private var pending: String? = null
        private var sequence = 0
        @JvmField var previewing = false

        @JvmStatic fun open(context: Context, value: String) {
            pending = value
            val id = ++sequence
            previewing = true
            Handler(Looper.getMainLooper()).postDelayed({
                if (sequence == id && pending != null) clear(id)
            }, 2500)
            try {
                context.startActivity(Intent(context, ScreenTextActivity::class.java).putExtra("request", id)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK))
            } catch (e: RuntimeException) {
                clear(id)
                throw e
            }
        }

        @JvmStatic fun clear(id: Int) {
            if (id != sequence) return
            pending = null
            previewing = false
            Bubble.instance?.schedule()
        }

        @JvmStatic fun recognize(context: Context, shot: AccessibilityService.ScreenshotResult, callback: Result) {
            if(android.os.Build.VERSION.SDK_INT<34){callback.finish(null,"截屏取字需要 Android 14");return}
            val frame = try {
                shot.hardwareBuffer.use { buffer ->
                    Bitmap.wrapHardwareBuffer(buffer, shot.colorSpace)?.let { hardware ->
                        try { hardware.copy(Bitmap.Config.ARGB_8888, false) }
                        finally { hardware.recycle() }
                    }
                }
            } catch (_: RuntimeException) { null }
            if (frame == null) {
                callback.finish(null, "无法读取截图")
                return
            }
            var client: TextRecognizer? = null
            try {
                val recognizer = TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build())
                client = recognizer
                recognizer.process(InputImage.fromBitmap(frame, 0)).addOnCompleteListener(context.mainExecutor) { task ->
                    try {
                        val result = if (task.isSuccessful) task.result else null
                        if (result != null) callback.finish(result.text, null)
                        else callback.finish(null, "本地文字识别失败，请重试")
                    } finally {
                        recognizer.close()
                        frame.recycle()
                    }
                }
            } catch (_: RuntimeException) {
                client?.close()
                frame.recycle()
                callback.finish(null, "无法启动本地文字识别")
            }
        }
    }

    private var request = 0
    private lateinit var preview: TextView

    private fun locked() = getSystemService(KeyguardManager::class.java)?.isKeyguardLocked != false
    private fun dp(n: Int) = Math.round(n * resources.displayMetrics.density)

    public override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        if(android.os.Build.VERSION.SDK_INT<34){finish();return}
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        setFinishOnTouchOutside(false)
        request = intent.getIntExtra("request", -1)
        val value = pending
        if (request != sequence || value == null || locked()) { finish(); return }
        pending = null

        val body = LinearLayout(this)
        body.orientation = LinearLayout.VERTICAL
        body.setPadding(dp(20), dp(24), dp(20), dp(16))
        body.setOnApplyWindowInsetsListener { view, insets ->
            val safe = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            view.setPadding(dp(20) + safe.left, dp(24) + safe.top, dp(20) + safe.right, dp(16) + safe.bottom)
            insets
        }
        setContentView(body)
        body.addView(TextView(this).apply { text = "截屏取字"; textSize = 22f })
        body.addView(TextView(this).apply { text = "已在手机上识别，可长按选中文字。" })
        val scroll = ScrollView(this)
        body.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        preview = TextView(this).apply {
            textSize = 16f
            setPadding(0, dp(12), 0, dp(12))
            setTextIsSelectable(true)
            text = value
        }
        preview.customSelectionActionModeCallback = object : ActionMode.Callback {
            override fun onCreateActionMode(mode: ActionMode, menu: Menu) = true
            override fun onPrepareActionMode(mode: ActionMode, menu: Menu): Boolean {
                for (i in menu.size() - 1 downTo 0) {
                    val item = menu.getItem(i).itemId
                    if (item != android.R.id.copy && item != android.R.id.selectAll) menu.removeItem(item)
                }
                return true
            }
            override fun onActionItemClicked(mode: ActionMode, item: MenuItem): Boolean {
                if (item.itemId != android.R.id.copy) return false
                val a = preview.selectionStart
                val b = preview.selectionEnd
                if (a >= 0 && b >= 0 && a != b) copy(preview.text.subSequence(minOf(a, b), maxOf(a, b)))
                mode.finish()
                return true
            }
            override fun onDestroyActionMode(mode: ActionMode) = Unit
        }
        scroll.addView(preview)
        body.addView(Button(this).apply { text = "复制全文"; setOnClickListener { copy(preview.text) } })
        body.addView(Button(this).apply { text = "关闭"; setOnClickListener { finish() } })
    }

    private fun copy(text: CharSequence) {
        if (locked() || text.isEmpty()) return
        val clip = ClipData.newPlainText("截屏文字", text)
        clip.description.extras = PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
        getSystemService(ClipboardManager::class.java)?.setPrimaryClip(clip)
        Toast.makeText(this, "文字已复制", Toast.LENGTH_SHORT).show()
    }

    override fun onStop() {
        if (::preview.isInitialized) preview.text = ""
        clear(request)
        finish()
        super.onStop()
    }
    override fun onDestroy() { clear(request); super.onDestroy() }
}
