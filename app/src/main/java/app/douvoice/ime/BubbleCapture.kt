package app.douvoice.ime

import android.Manifest
import android.animation.ValueAnimator
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.media.*
import android.os.*
import android.speech.*
import android.view.*
import android.view.animation.DecelerateInterpolator
import android.widget.*
import app.douvoice.ime.VoiceJournal.Step.*
import app.douvoice.ime.VoiceJournal.Reason.*
import java.io.IOException

class BubbleCapture : Activity() {
    companion object {
        @JvmField var recovery: String? = null
        @JvmStatic fun stash(text: String) {
            recovery = text
            Setup.statusChanged()
            Handler(Looper.getMainLooper()).postDelayed({
                if (recovery === text) {
                    recovery = null
                    Setup.statusChanged()
                }
            }, 120000)
        }
    }

    private val h = Handler(Looper.getMainLooper())
    @Volatile private var closed = false
    @Volatile private var recording = false
    @Volatile private var stopping = false
    private var started = false
    private var processing = false
    private var delivered = false
    private var failed = false
    private var pendingDelivery: String? = null
    private var task = 0L
    private lateinit var timing: RunTiming
    private var step = CAPTURE
    private var token = 0
    private lateinit var stop: Button
    private lateinit var cancel: Button
    private var sr: SpeechRecognizer? = null
    private lateinit var prefs: SessionConfig
    private lateinit var polishCall: PolishCall
    private var polishWorker: Thread? = null
    @Volatile private var pending: AudioSession? = null
    private var plan: PolishPlan? = null
    private var enabled = false
    private var configured = false
    private var vocab = ""
    private lateinit var corrections: List<TermCorrections.Entry>

    private fun setupEditor() {
        polishCall.mode = Flow.mode(prefs.getString(Flow.PREF, "均衡"))
        enabled = prefs.getBoolean("clean", false)
        vocab = prefs.getString("vocab", "").orEmpty()
        corrections = TermCorrections.read(prefs.getString(TermCorrections.PREF, "[]").orEmpty())
        val url = prefs.getString("url", Setup.DS).orEmpty()
        val key = prefs.getString("key", "").orEmpty()
        val model = prefs.getString("model", "").orEmpty()
        configured = Net.valid(url) && key.trim { it <= ' ' }.isNotEmpty() && model.trim { it <= ' ' }.isNotEmpty()
        val style = intent.getStringExtra("style").orEmpty()
        val effort = PolishReasoning.saved(prefs.getString(PolishReasoning.PREF, "{}").orEmpty(), url, model)
        if (enabled && configured) {
            plan = PolishPlan { t ->
                Net.polish(url, key, model, t, FamiliarTerms.suggest(t, vocab), style, PolishBudget.remaining(polishUntil, RunTiming.now()), effort, polishCall)
            }
        }
    }

    private var retryDialog: AlertDialog? = null
    private val expire = Runnable {
        retryDialog?.takeIf { it.isShowing }?.let {
            it.dismiss()
            releaseAudio()
            fail("录音已超过两分钟，已从内存清除。", TRANSCRIBE, RETRY_EXPIRED, 0)
        }
    }
    private fun releaseAudio() {
        val audio = pending
        pending = null
        audio?.close()
    }

    private lateinit var stage: TextView
    private lateinit var line: ProgressBar
    private var since = 0L
    @Volatile private var polishUntil = 0L

    private fun phase(title: String) {
        if (closed || failed || isFinishing) return
        stage.text = title
        stop.visibility = View.GONE
        line.isIndeterminate = true
        line.indeterminateTintList = ColorStateList.valueOf(0xFF8FF1CE.toInt())
    }

    private fun level(v: Float) {
        if (recording && !closed && !stopping && !failed && since > 0) {
            line.setProgress(Math.round(100 * v), true)
            val sec = (SystemClock.elapsedRealtime() - since) / 1000
            val prefix = if (pending?.offline() == true) "断网录音  " else "录音中  "
            stage.text = prefix + (sec / 60) + ":" + (if (sec % 60 < 10) "0" else "") + sec % 60
        }
    }

    public override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        task = intent.getLongExtra("task", 0)
        token = intent.getIntExtra("token", -1)
        timing = RunTiming(this, task, true, intent.getLongExtra("startedAt", RunTiming.now()))
        val bubble = Bubble.instance
        if (bubble == null || !bubble.matches(token)) {
            finish()
            return
        }
        bubble.captureStarted(token)
        // The small, visible card grants foreground microphone access only while speaking.
        val w = window
        w.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        w.addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL)
        w.setBackgroundDrawableResource(android.R.color.transparent)
        w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING)
        w.setGravity(Gravity.TOP or Gravity.LEFT)
        w.setWindowAnimations(0)
        val width = resources.displayMetrics.widthPixels
        val x = intent.getIntExtra("x", dp(10))
        val right = x + intent.getIntExtra("bubbleSize", dp(54)) / 2 > width / 2
        val span = maxOf(1, minOf(dp(246), width - dp(12)))
        w.attributes = w.attributes.apply {
            this.x = maxOf(0, minOf(width - span, x - if (right) span - dp(54) else 0))
            y = maxOf(0, intent.getIntExtra("y", dp(100)))
        }

        val controls = LinearLayout(this).apply {
            background = GradientDrawable().apply {
                setColor(0xF2102933.toInt())
                cornerRadius = dp(30).toFloat()
                setStroke(dp(1), 0x4467DDB8)
            }
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
        }
        stop = action("✓", "结束并填入", 0xFF89EDC9.toInt()).apply {
            setTextColor(0xFF103731.toInt())
            isEnabled = false
            alpha = .55f
            setOnClickListener { endRecording() }
        }
        cancel = action("×", "取消", 0x00223244).apply {
            setOnClickListener {
                note(step, CANCELLED, 0)
                timing.finish(CANCELLED)
                if (::polishCall.isInitialized) polishCall.cancel()
                closed = true
                recording = false
                finish()
            }
        }
        val center = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(7), 0, dp(7), 0)
        }
        val grip = View(this).apply {
            background = GradientDrawable().apply {
                setColor(0x669EE5D2)
                cornerRadius = dp(2).toFloat()
            }
        }
        val gripSize = LinearLayout.LayoutParams(dp(24), dp(3)).apply { gravity = Gravity.CENTER_HORIZONTAL }
        center.addView(grip, gripSize)
        center.setOnTouchListener(CardDrag(w, span, dp(54)))
        center.contentDescription = "按住卡片中间可移动录音卡"
        stage = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 14f
            setSingleLine(true)
            text = "准备中"
            gravity = Gravity.CENTER
        }
        center.addView(stage, LinearLayout.LayoutParams(-1, dp(26)))
        line = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progressTintList = ColorStateList.valueOf(0xFF8FF1CE.toInt())
            progressBackgroundTintList = ColorStateList.valueOf(0xFF415960.toInt())
        }
        center.addView(line, LinearLayout.LayoutParams(-1, dp(8)))
        controls.addView(if (right) cancel else stop)
        controls.addView(center, LinearLayout.LayoutParams(0, -1, 1f))
        controls.addView(if (right) stop else cancel)
        setContentView(controls)
        w.setLayout(span, dp(54))
        setFinishOnTouchOutside(false)
        if (ValueAnimator.areAnimatorsEnabled()) {
            controls.alpha = .35f
            controls.translationX = dp(if (right) 10 else -10).toFloat()
            controls.animate().alpha(1f).translationX(0f).setDuration(145L)
                .setInterpolator(DecelerateInterpolator()).start()
        }
        prefs = SessionConfig(Setup.prefs(this).all)
        polishCall = PolishCall(timing)
        setupEditor()
        h.postDelayed({ if (!closed && !processing && recording) endRecording() }, 60000)
    }

    private inner class CardDrag(private val card: Window, private val width: Int, private val height: Int) : View.OnTouchListener {
        private val slop = ViewConfiguration.get(this@BubbleCapture).scaledTouchSlop
        private var x = 0f
        private var y = 0f
        private var baseX = 0
        private var baseY = 0
        private var moving = false

        override fun onTouch(source: View, e: MotionEvent): Boolean {
            if (closed || failed || isFinishing) return false
            val p = card.attributes
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    x = e.rawX
                    y = e.rawY
                    baseX = p.x
                    baseY = p.y
                    moving = false
                }
                MotionEvent.ACTION_MOVE -> {
                    if (e.pointerCount != 1) return true
                    val dx = e.rawX - x
                    val dy = e.rawY - y
                    moving = moving || Math.hypot(dx.toDouble(), dy.toDouble()) > slop
                    if (!moving) return true
                    val d = resources.displayMetrics
                    p.x = CardBounds.move(baseX, dx, d.widthPixels, width, dp(5))
                    p.y = CardBounds.move(baseY, dy, d.heightPixels, height, dp(10))
                    card.attributes = p
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> moving = false
            }
            return true
        }
    }
    private fun action(symbol: String, description: String, color: Int): Button =
        Button(this).apply {
            text = symbol
            textSize = 23f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 0)
            contentDescription = description
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(color)
            }
            layoutParams = LinearLayout.LayoutParams(dp(48), dp(48)).apply { setMargins(dp(3), dp(3), dp(3), dp(3)) }
        }
    private fun dp(n: Int): Int = Math.round(n * resources.displayMetrics.density)

    override fun onResume() {
        super.onResume()
        if (started || isFinishing) return
        started = true
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            fail("请在豆豆语音中允许麦克风", CAPTURE, MIC_PERMISSION, 0)
            return
        }
        if (prefs.getBoolean("cloud", false)) {
            if (!Echo.valid(prefs.getString("asr", Setup.WH).orEmpty(), prefs.getString("am", "").orEmpty(), prefs.getString("ak", "").orEmpty())) {
                fail("请先填写语音转写 API 的地址和模型。", TRANSCRIBE, ASR_SETTINGS, 0)
                return
            }
            recording = true
            Thread(::cloudRecording, "bubble-audio").start()
            return
        }
        try {
            if (Build.VERSION.SDK_INT < 31 || !SpeechRecognizer.isOnDeviceRecognitionAvailable(this)) {
                fail("手机没有可用的离线语音服务。请在设置配置语音转写 API。", TRANSCRIBE, NO_OFFLINE_SERVICE, 0)
                return
            }
            val recognizer = SpeechRecognizer.createOnDeviceSpeechRecognizer(this)
            sr = recognizer
            recognizer.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(b: Bundle?) = listening()
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(v: Float) = level(Math.max(0f, Math.min(1f, (v + 2) / 14)))
                override fun onBufferReceived(b: ByteArray?) {}
                override fun onEndOfSpeech() {
                    if (!closed && !failed) {
                        timing.startAsr()
                        stopping = true
                        recording = false
                        step = TRANSCRIBE
                        phase("转写中")
                    }
                }
                override fun onError(e: Int) { if (!closed) fail(VoiceErrors.offline(e), TRANSCRIBE, ASR_OFFLINE_ERROR, e) }
                override fun onPartialResults(b: Bundle?) {}
                override fun onEvent(e: Int, b: Bundle?) {}
                override fun onResults(b: Bundle?) = handle(b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull())
            })
            recognizer.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "zh-CN")
                .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true))
            h.postDelayed({ if (!processing && !closed && !failed) fail("手机离线识别等待超时，请重试。", TRANSCRIBE, TIMEOUT, 0) }, 65000)
        } catch (ex: RuntimeException) {
            fail("手机离线识别无法启动。请检查系统语音服务，或配置语音转写 API。", TRANSCRIBE, NO_OFFLINE_SERVICE, 0)
        }
    }

    private fun listening() {
        if (closed || failed || stopping || isFinishing) return
        recording = true
        since = SystemClock.elapsedRealtime()
        level(0f)
        tick()
        stop.alpha = 1f
        stop.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        stop.isEnabled = true
    }
    private fun tick() {
        if (closed || !recording || stopping || failed || processing) return
        level(line.progress / 100f)
        h.postDelayed(::tick, 500)
    }
    private fun endRecording() {
        if (closed || stopping || !recording) return
        timing.startAsr()
        stopping = true
        recording = false
        step = TRANSCRIBE
        phase("转写中")
        if (sr != null) h.postDelayed({ if (!processing && !closed && !failed) fail("转写超时，未填入", TRANSCRIBE, TIMEOUT, 0) }, 30000)
        try { sr?.stopListening() }
        catch (ex: RuntimeException) { fail("停止录音失败", CAPTURE, MIC_FAILED, 0) }
    }

    private fun cloudRecording() {
        var audio: AudioRecord? = null
        try {
            val min = AudioRecord.getMinBufferSize(16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            if (min <= 0) throw IOException()
            val input = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, 16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(min, 6400))
            audio = input
            if (closed) return
            input.startRecording()
            if (input.recordingState != AudioRecord.RECORDSTATE_RECORDING) throw IOException()
            h.post(::listening)
            val session = prefs.audio()
            session.retryObserver = Net.RetryObserver { ms -> timing.retry(true, ms) }
            pending = session
            if (closed) {
                session.close()
                return
            }

            while (!closed && recording && session.size < session.pcm.size) {
                val n = input.read(session.pcm, session.size, minOf(1600, session.pcm.size - session.size))
                if (n <= 0) throw IOException()
                if (closed) return
                val volume = Levels.pcm(session.pcm, session.size, n)
                h.post { level(volume) }
                session.append(n)
            }
            input.stop()
            input.release()
            audio = null
            if (closed) return
            h.post(::endRecording)
            if (session.size < 3200) {
                h.post { fail("录音太短，请重试", CAPTURE, TOO_SHORT, 0) }
                return
            }
            transcribe(session, false)
        } catch (ex: Exception) {
            if (!closed) h.post { fail("没有成功录音。请检查麦克风权限或关闭正在录音的应用。", CAPTURE, MIC_FAILED, 0) }
        } finally {
            audio?.let {
                try { it.stop() } catch (_: Exception) {}
                it.release()
            }
        }
    }
    private fun transcribe(session: AudioSession, manual: Boolean) {
        if (closed || session !== pending) return
        timing.startAsr()
        if (session.offline() && !manual) h.post {
            if (!closed) {
                note(TRANSCRIBE, RECONNECTING, 0)
                phase("重新连接")
            }
        }
        try {
            val out = session.result(manual)
            h.post {
                if (session === pending && !closed) {
                    releaseAudio()
                    handle(out)
                }
            }
        } catch (ex: Exception) {
            h.post {
                if (closed || isFinishing || session !== pending) return@post
                if (AudioSession.transientFailure(ex)) offerRetry(ex, !manual)
                else fail(VoiceErrors.api(ex), TRANSCRIBE, VoiceJournal.from(ex), VoiceJournal.code(ex))
            }
        }
    }
    private fun offerRetry(ex: Exception, automatic: Boolean) {
        if (closed || isFinishing || pending == null) return
        timing.asr(VoiceJournal.from(ex), VoiceJournal.code(ex))
        stage.text = "待重试"
        line.visibility = View.INVISIBLE
        window.clearFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
        val audio = pending ?: return
        val watch = automatic && Flow.recoverable(ex)
        var offline = watch && Flow.online(this) == false
        var started = false
        lateinit var dialog: AlertDialog
        fun resumeAudio() {
            if (started || closed || isFinishing || pending !== audio || retryDialog !== dialog) return
            started = true
            h.removeCallbacks(expire)
            dialog.dismiss()
            retryDialog = null
            window.addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
            line.visibility = View.VISIBLE
            phase("重新转写")
            Thread({ transcribe(audio, true) }, "voice-retry").start()
        }
        val hint = if (watch) "检测到断网后，联网将自动重试一次，也可手动重试。" else "可手动重试。"
        dialog = AlertDialog.Builder(this)
            .setMessage(VoiceErrors.api(ex) + " 录音在内存中保留两分钟。" + hint)
            .setPositiveButton("重试") { _, _ -> resumeAudio() }
            .setNegativeButton("放弃录音") { _, _ ->
                note(TRANSCRIBE, CANCELLED, 0)
                timing.finish(CANCELLED)
                if (::polishCall.isInitialized) polishCall.cancel()
                closed = true
                finish()
            }
            .setCancelable(false).show()
        retryDialog = dialog
        h.postDelayed(expire, 120000)
        if (watch) h.postDelayed(object: Runnable {
            override fun run() {
                if (started || !dialog.isShowing || closed || isFinishing || pending !== audio) return
                val online = Flow.online(this@BubbleCapture)
                if (offline && online == true) {
                    resumeAudio()
                    return
                }
                if (online == false) offline = true
                h.postDelayed(this, 1000)
            }
        }, 750)
    }
    private fun handle(raw: String?) {
        if (closed || failed || processing || isFinishing) return
        val text = raw.orEmpty().trim { it <= ' ' }
        if (text.isEmpty()) {
            fail("没听到有效文字", TRANSCRIBE, EMPTY_TRANSCRIPT, 0)
            return
        }
        timing.asr(COMPLETED, 0)
        timing.polish = RunTiming.now()
        recording = false
        processing = true
        stop.isEnabled = false
        sr?.destroy()
        sr = null
        val transcript = TermCorrections.apply(text, corrections)
        val mode = Flow.mode(prefs.getString(Flow.PREF, "均衡"))
        if (!enabled || !configured || Flow.local(transcript, vocab, mode)) {
            finishResult(PolishResult.process(transcript, enabled, configured, vocab, mode) { it })
            return
        }
        step = POLISH
        phase("AI 润色中")
        val startedAt = SystemClock.elapsedRealtime()
        val budget = PolishBudget.TIMEOUT_MS
        polishUntil = PolishBudget.deadline(startedAt)
        h.postDelayed({ finishResult(PolishResult.timeout(transcript).timed(startedAt)) }, budget.toLong())
        val currentPlan = plan ?: return finishResult(PolishResult.finish(transcript,true,false,vocab) { it })
        polishWorker = Thread({
            if (closed) return@Thread
            val result = PolishResult.process(transcript, true, true, vocab, mode, currentPlan::finish)
            h.post { finishResult(result.timed(startedAt)) }
        }, "bubble-clean").also { it.start() }
    }
    private fun finishResult(result: PolishResult) {
        if (closed || isFinishing || delivered) return
        plan?.close()
        if (::polishCall.isInitialized) polishCall.cancel()
        polishWorker?.interrupt()
        polishWorker = null
        timing.stage(POLISH, result.why, result.code, timing.polish)
        PolishResult.publish(result.status)
        if (result.why == AUTH) Toast.makeText(this,"润色授权失败，已保留本地稿。请检查密钥或模型权限",Toast.LENGTH_SHORT).show()
        Setup.statusChanged()

        val bubble = Bubble.instance
        if (bubble != null && bubble.matches(token)) {
            if (enabled) FamiliarTerms.learn(result.text)
            delivered = true
            pendingDelivery = SpeechPunctuation.forInput(result.text, intent.getBooleanExtra("search", false))
        }
        if (!delivered) {
            if (getSystemService(android.app.KeyguardManager::class.java)?.isKeyguardLocked == false)
                stash(result.text)
            timing.finish(TARGET_CHANGED)
        }
        finish()
    }
    private fun dispatchAfterStop() {
        val text = pendingDelivery ?: return
        pendingDelivery = null
        val bubble = Bubble.instance
        if (bubble != null && bubble.matches(token)) bubble.deliver(token, text, task, timing)
        else {
            if (getSystemService(android.app.KeyguardManager::class.java)?.isKeyguardLocked == false) stash(text)
            timing.finish(TARGET_CHANGED)
        }
    }
    private fun note(stage: VoiceJournal.Step, why: VoiceJournal.Reason, code: Int) =
        VoiceJournal.add(this, task, true, stage, why, code)

    private fun fail(s: String, stage: VoiceJournal.Step, why: VoiceJournal.Reason, code: Int) {
        if (closed || failed || isFinishing) return
        if (stage == TRANSCRIBE) timing.asr(why, code) else note(stage, why, code)
        timing.finish(why)
        releaseAudio()
        failed = true
        recording = false
        this.stage.text = ""
        line.visibility = View.INVISIBLE
        window.clearFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
        AlertDialog.Builder(this).setMessage(s)
            .setPositiveButton("关闭") { _, _ -> finish() }
            .setNegativeButton("设置") { _, _ ->
                val mic = checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED
                startActivity(Intent(this, Setup::class.java).putExtra("panel", if (mic) "check" else "api"))
                finish()
            }.setOnCancelListener { finish() }.show()
        stop.visibility = View.INVISIBLE
        cancel.visibility = View.INVISIBLE
        sr?.let {
            sr = null
            try { it.cancel(); it.destroy() } catch (_: RuntimeException) {}
        }
    }
    override fun onStop() {
        if (!isFinishing) {
            if (!closed && !failed && !delivered) note(step, INTERRUPTED, 0)
            finish()
        }
        super.onStop()
        if (delivered) dispatchAfterStop()
    }
    override fun onDestroy() {
        closed = true
        plan?.close()
        if (::polishCall.isInitialized) polishCall.cancel()
        polishWorker?.interrupt()
        polishWorker = null
        recording = false
        releaseAudio()
        retryDialog?.dismiss()
        sr?.let {
            it.cancel()
            it.destroy()
            sr = null
        }
        h.removeCallbacksAndMessages(null)
        if (delivered) dispatchAfterStop()
        if (!delivered) {
            timing.finish(INTERRUPTED)
            Bubble.instance?.aborted(token)
        }
        super.onDestroy()
    }
}
