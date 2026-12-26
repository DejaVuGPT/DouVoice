package app.douvoice.ime

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.KeyguardManager
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.MediaRecorder
import android.os.*
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Explicit local microphone recording. No network, accessibility traversal, or input insertion. */
class LocalRecordActivity : Activity() {
    companion object {
        const val RECORDINGS_DIR = "recordings"
        const val ASK_MIC = 92
        const val CONFIRM_DISCARD_MS = 2000L
        @JvmField val RED = 0xFFFF7777.toInt()
        @JvmField val INK = 0xFFEAF6F6.toInt()
        @JvmField val GREEN = 0xFF89EDC9.toInt()
    }

    enum class State { READY, RECORDING, REVIEW, DONE }
    private val main = Handler(Looper.getMainLooper())
    private var state = State.READY
    private var recorder: MediaRecorder? = null
    private var draft: File? = null
    private var startedAt = 0L
    private var duration = 0L
    private var createdAt = 0L
    private var launchId = -1
    private var resumed = false
    private var waitingForMic = false
    private val fromLibrary by lazy { intent.getBooleanExtra("fromLibrary",false) }
    private var startedBubble = false
    private var startScheduled = false
    private lateinit var stateText: TextView
    private lateinit var timer: TextView
    private lateinit var primary: Button
    private lateinit var secondary: Button
    private var confirm: AlertDialog? = null
    private val tick = object : Runnable {
        override fun run() {
            if (state != State.RECORDING) return
            if (!resumed || !hasWindowFocus() || !deviceReady()) { discard(false); return }
            val used = SystemClock.elapsedRealtime() - startedAt
            timer.text = formatDuration(used)
            main.postDelayed(this, 250)
        }
    }

    override fun onCreate(saved: Bundle?) {
        super.onCreate(saved)
        launchId = intent.getIntExtra("recordLaunchId", -1)
        if (saved != null || (!fromLibrary && Bubble.instance == null)) { finish(); return }
        val w = window
        w.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        w.setBackgroundDrawableResource(android.R.color.transparent)
        w.setGravity(Gravity.TOP or Gravity.LEFT)
        w.setWindowAnimations(0)
        setFinishOnTouchOutside(false)
        val width = resources.displayMetrics.widthPixels
        val height = resources.displayMetrics.heightPixels
        var span = minOf(dp(292), width - dp(12))
        if (span < dp(172)) span = maxOf(dp(96), width - dp(4))
        val x = intent.getIntExtra("x", dp(10))
        val y = intent.getIntExtra("y", dp(120))
        val right = x + intent.getIntExtra("bubbleSize", dp(54)) / 2 > width / 2
        val lp = w.attributes
        lp.x = maxOf(0, minOf(width - span, x - if (right) span - dp(55) else 0))
        lp.y = maxOf(0, minOf(height - dp(116), y))
        w.attributes = lp
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(9), dp(5), dp(9), dp(5))
            background = GradientDrawable().apply {
                orientation=GradientDrawable.Orientation.TL_BR;colors=intArrayOf(0xf4164044.toInt(),0xf6122936.toInt())
                cornerRadius = dp(24).toFloat()
                setStroke(dp(1), 0x668FF1CE)
            }
        }
        val headline = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        stateText = TextView(this).apply {
            setTextColor(INK); textSize = 14f
            setTypeface(null, Typeface.BOLD)
            text = "准备本地录音"
            accessibilityLiveRegion = TextView.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        headline.addView(stateText, LinearLayout.LayoutParams(0, -2, 1f))
        timer = TextView(this).apply {
            setTextColor(INK); textSize = 14f; typeface = Typeface.MONOSPACE; text = "00:00"
        }
        headline.addView(timer, LinearLayout.LayoutParams(-2, -2))
        box.addView(headline, LinearLayout.LayoutParams(-1, dp(29)))
        val actions = LinearLayout(this)
        primary = action("结束录音", GREEN, 0xFF102621.toInt())
        secondary = action("× 取消", 0xFF314A54.toInt(), INK)
        primary.isEnabled = false
        primary.setOnClickListener {
            if (state == State.RECORDING) stopToReview()
            else if (state == State.REVIEW) saveDraft()
        }
        secondary.setOnClickListener { cancelGesture() }
        actions.addView(primary, weighted(0, 4))
        actions.addView(secondary, weighted(4, 0))
        box.addView(actions)
        setContentView(box)
        w.setLayout(span, -2)
    }

    private fun dp(n: Int) = Math.round(n * resources.displayMetrics.density)
    private fun weighted(left: Int, right: Int) =
        LinearLayout.LayoutParams(0, dp(48), 1f).apply { setMargins(dp(left), 0, dp(right), 0) }

    private fun action(label: String, bgColor: Int, fgColor: Int) = Button(this).apply {
        text = label; setAllCaps(false); textSize = 14f; setTextColor(fgColor)
        setPadding(dp(3), 0, dp(3), 0)
        minimumHeight = 0
        stateListAnimator=null;elevation=0f;clipToOutline=true
        background = Frost(this@LocalRecordActivity).press(GradientDrawable().apply { setColor(bgColor); cornerRadius = dp(20).toFloat() })
    }

    override fun onResume() {
        super.onResume()
        resumed = true
        if (isFinishing || state != State.READY) return
        if (!fromLibrary && !startedBubble) {
            if (Bubble.instance?.localRecordingStarted(launchId) != true) { discard(false); return }
            startedBubble = true
        }
        scheduleStart()
    }

    override fun onWindowFocusChanged(focus: Boolean) {
        super.onWindowFocusChanged(focus)
        if (focus) scheduleStart() else if (state == State.RECORDING) discard(false)
    }

    private fun scheduleStart() {
        if (startScheduled || !resumed || state != State.READY || isFinishing || !hasWindowFocus() ||
            !::stateText.isInitialized || waitingForMic) return
        startScheduled = true
        // Wait until the recording card has had a frame to become visible.
        stateText.postOnAnimation {
            startScheduled = false
            if (!resumed || !hasWindowFocus() || state != State.READY || isFinishing) return@postOnAnimation
            if (!deviceReady()) { discard(false); return@postOnAnimation }
            if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                waitingForMic = true
                requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), ASK_MIC)
                return@postOnAnimation
            }
            begin()
        }
    }

    override fun onRequestPermissionsResult(request: Int, permissions: Array<out String>, grants: IntArray) {
        super.onRequestPermissionsResult(request, permissions, grants)
        if (request != ASK_MIC) return
        waitingForMic = false
        if (grants.isEmpty() || grants[0] != PackageManager.PERMISSION_GRANTED) {
            fail("未允许麦克风，未录音")
            return
        }
        scheduleStart()
    }

    private fun deviceReady(): Boolean {
        val power = getSystemService(PowerManager::class.java)
        val keyguard = getSystemService(KeyguardManager::class.java)
        return power?.isInteractive == true && keyguard?.isKeyguardLocked == false
    }

    private fun begin() {
        try {
            createdAt = System.currentTimeMillis()
            // A single cache file allows obvious cleanup after a process interruption.
            val pending = File(cacheDir, "local-recording.pending")
            draft = pending
            Files.deleteIfExists(pending.toPath())
            if (cacheDir.usableSpace < 2L * 1024 * 1024) throw IOException("Low disk")
            val device = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(this) else MediaRecorder()
            recorder = device
            device.setAudioSource(MediaRecorder.AudioSource.MIC)
            device.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            device.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            device.setAudioChannels(1)
            device.setAudioSamplingRate(44100)
            device.setAudioEncodingBitRate(64000)
            device.setOutputFile(pending.absolutePath)
            device.setOnErrorListener { r, _, _ ->
                main.post { if (state == State.RECORDING && recorder === r) fail("录音中断，未保存") }
            }
            device.prepare()
            device.start()
            startedAt = SystemClock.elapsedRealtime()
            state = State.RECORDING
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            stateText.text = "● 正在本地录音"
            stateText.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            stateText.setTextColor(RED)
            primary.isEnabled = true
            main.post(tick)
        } catch (_: IOException) { fail("无法录音，请检查麦克风和手机剩余空间") }
        catch (_: RuntimeException) { fail("无法录音，请检查麦克风和手机剩余空间") }
    }

    private fun releaseRecorder() {
        val toRelease = recorder
        recorder = null
        try { toRelease?.release() } catch (_: RuntimeException) {}
        main.removeCallbacks(tick)
        window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    private fun stopToReview(): Boolean {
        val device = recorder ?: return false
        if (state != State.RECORDING) return false
        duration = SystemClock.elapsedRealtime() - startedAt
        val okay = try { device.stop(); (draft?.length() ?: 0) > 0 }
        catch (_: RuntimeException) { false }
        finally { releaseRecorder() }
        if (!okay) { fail("录音太短或未完成，未保存"); return false }
        state = State.REVIEW
        stateText.text = "录音已结束，是否保存？"
        stateText.setTextColor(INK)
        timer.text = formatDuration(duration)
        primary.text = "保存到手机"
        secondary.text = "删除"
        return true
    }

    private fun cancelGesture() {
        if (state == State.DONE) return
        if (state == State.RECORDING) {
            if (SystemClock.elapsedRealtime() - startedAt < CONFIRM_DISCARD_MS) { discard(false); return }
            if (!stopToReview()) return
        } else if (state == State.READY) { discard(false); return }
        if (confirm?.isShowing == true) return
        confirm = AlertDialog.Builder(this).setTitle("删除这段录音？")
            .setMessage("删除后不会保存。")
            .setNegativeButton("返回", null).setPositiveButton("删除") { _, _ -> discard(false) }.create()
        confirm?.show()
    }

    private fun saveDraft() {
        val pending = draft ?: return
        if (state != State.REVIEW) return
        val dir = File(filesDir, RECORDINGS_DIR)
        try {
            if (!dir.isDirectory && !dir.mkdirs()) throw IOException("Could not create directory")
            val format = SimpleDateFormat("yyyyMMdd-HHmmss-SSS", Locale.ROOT)
            var output: File
            var time = createdAt
            do { output = File(dir, format.format(Date(time++)) + ".m4a") } while (output.exists())
            Files.move(pending.toPath(), output.toPath())
            draft = null
            state = State.DONE
            Toast.makeText(this, "已保存到豆豆语音「本地录音」", Toast.LENGTH_SHORT).show()
            finish()
        } catch (_: IOException) { saveFailed() }
        catch (_: RuntimeException) { saveFailed() }
    }

    private fun saveFailed() = Toast.makeText(this, "保存失败，录音还在，可重试或删除", Toast.LENGTH_SHORT).show()

    private fun formatDuration(elapsed: Long): String {
        val all = maxOf(0, elapsed) / 1000
        return String.format(Locale.ROOT, "%02d:%02d", all / 60, all % 60)
    }

    private fun fail(message: String) {
        if (state == State.DONE) return
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
        discard(false)
    }

    private fun discard(destroyed: Boolean) {
        state = State.DONE
        releaseRecorder()
        if (confirm?.isShowing == true) confirm?.dismiss()
        draft?.let { pending ->
            try { Files.deleteIfExists(pending.toPath()) }
            catch (_: IOException) {}
            catch (_: RuntimeException) {}
            draft = null
        }
        if (!destroyed && !isFinishing) finish()
    }

    override fun onBackPressed() = cancelGesture()

    override fun onPause() {
        resumed = false
        if (!waitingForMic && state != State.DONE) discard(false)
        super.onPause()
    }

    override fun onStop() {
        if (!waitingForMic && state != State.DONE) discard(false)
        super.onStop()
    }

    override fun onDestroy() {
        main.removeCallbacksAndMessages(null)
        discard(true)
        if (!fromLibrary) Bubble.instance?.localRecordingFinished(launchId)
        super.onDestroy()
    }
}
