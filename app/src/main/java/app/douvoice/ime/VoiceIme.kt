package app.douvoice.ime

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.inputmethodservice.InputMethodService
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.*
import android.speech.*
import android.text.InputType
import android.view.View
import android.view.inputmethod.*
import android.widget.*
import app.douvoice.ime.VoiceJournal.Reason.*
import app.douvoice.ime.VoiceJournal.Step.*
import java.io.IOException
import java.util.concurrent.Executors
import java.util.concurrent.Future

class VoiceIme : InputMethodService() {
    companion object {
        const val IDLE = 0
        const val RECORD = 1
        const val WAIT = 2
        const val PROCESS = 3

        @JvmStatic fun accepts(type: Int): Boolean {
            val k = type and InputType.TYPE_MASK_CLASS
            val v = type and InputType.TYPE_MASK_VARIATION
            return k == InputType.TYPE_CLASS_TEXT && v != InputType.TYPE_TEXT_VARIATION_PASSWORD &&
                v != InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD && v != InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
        }
    }

    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private lateinit var status: TextView
    private lateinit var mic: Button
    private lateinit var cancel: Button
    private var state = IDLE
    @Volatile private var seq = 0
    @Volatile private var capture = false
    @Volatile private var disposed = false
    private var sr: SpeechRecognizer? = null
    private var target: InputConnection? = null
    private var polishRequest: Future<*>? = null
    private var task = 0L
    private lateinit var timing: RunTiming
    private lateinit var config: SessionConfig
    private var polishCall: PolishCall? = null
    private var deadlineAction: Runnable? = null

    override fun onCreateInputView(): View {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(9), dp(12), dp(10))
            setBackgroundColor(Color.rgb(21, 36, 42))
        }
        status = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 14f
            setPadding(dp(5), dp(4), dp(5), dp(9))
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        box.addView(status)
        mic = Button(this).apply {
            background = GradientDrawable().apply {
                setColor(Color.rgb(112, 245, 189))
                cornerRadius = dp(26).toFloat()
            }
            setTextColor(Color.rgb(17, 38, 31))
            setTypeface(null, Typeface.BOLD)
            isAllCaps = false
            setOnClickListener { if (state == IDLE) start() else if (state == RECORD) stop() }
        }
        box.addView(mic, LinearLayout.LayoutParams(-1, dp(53)))
        val bar = LinearLayout(this)
        box.addView(bar)
        addAction(bar, "切换键盘") { getSystemService(InputMethodManager::class.java)?.showInputMethodPicker() }
        cancel = addAction(bar, "取消") { interrupt("已取消", CANCELLED) }
        addAction(bar, "设置") { startActivity(Intent(this, Setup::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        render(if (allowed()) "点一下开始说话，说完再点" else "当前输入框不支持语音")
        return box
    }

    private fun addAction(bar: LinearLayout, title: String, action: () -> Unit): Button =
        Button(this, null, android.R.attr.borderlessButtonStyle).apply {
            text = title
            setTextColor(Color.WHITE)
            isAllCaps = false
            bar.addView(this, LinearLayout.LayoutParams(0, dp(47), 1f))
            setOnClickListener { action() }
        }
    private fun dp(n: Int) = Math.round(n * resources.displayMetrics.density)
    private fun allowed(): Boolean = currentInputEditorInfo?.let { accepts(it.inputType) } == true && currentInputConnection != null

    private fun render(message: String) {
        if (!::status.isInitialized) return
        status.text = message
        mic.text = when (state) {
            RECORD -> "结束并整理"
            WAIT -> "正在转写…"
            PROCESS -> "正在整理…"
            else -> "开始说话"
        }
        mic.isEnabled = state == RECORD || (state == IDLE && allowed())
        cancel.isEnabled = state != IDLE
    }

    override fun onEvaluateFullscreenMode(): Boolean = false
    override fun onStartInput(info: EditorInfo?, restart: Boolean) {
        super.onStartInput(info, restart)
        interrupt("", TARGET_CHANGED)
    }
    override fun onStartInputView(info: EditorInfo?, restart: Boolean) {
        super.onStartInputView(info, restart)
        render(if (allowed()) "点一下开始说话，说完再点" else "当前输入框不支持语音")
    }
    override fun onFinishInput() {
        interrupt("已离开输入框", TARGET_CHANGED)
        super.onFinishInput()
    }
    override fun onWindowHidden() {
        interrupt("已隐藏键盘", INTERRUPTED)
        super.onWindowHidden()
    }
    override fun onUpdateSelection(a: Int, b: Int, c: Int, d: Int, e: Int, f: Int) {
        super.onUpdateSelection(a, b, c, d, e, f)
        if (state != IDLE && (a != c || b != d) && a >= 0 && b >= 0) interrupt("光标已移动，未填入", TARGET_CHANGED)
    }
    override fun onDestroy() {
        disposed = true
        interrupt("已停止", INTERRUPTED)
        worker.shutdownNow()
        super.onDestroy()
    }
    private fun note(step: VoiceJournal.Step, reason: VoiceJournal.Reason, code: Int) =
        VoiceJournal.add(this, task, false, step, reason, code)

    private fun interrupt(message: String, reason: VoiceJournal.Reason) {
        if (state != IDLE) {
            if (state == WAIT) timing.asr(reason, 0)
            else timing.stage(if (state == PROCESS) POLISH else CAPTURE, reason, 0, if (state == PROCESS) timing.polish else -1L)
            timing.finish(reason)
        }
        invalidate(message)
    }
    private fun invalidate(message: String) {
        ++seq
        capture = false
        state = IDLE
        target = null
        deadlineAction?.let { main.removeCallbacks(it) }
        deadlineAction = null
        polishCall?.cancel()
        polishCall = null
        polishRequest?.cancel(true)
        polishRequest = null
        sr?.let {
            sr = null
            it.cancel()
            it.destroy()
        }
        if (!disposed) render(message)
    }
    private fun active(job: Int): Boolean = !disposed && job == seq && state != IDLE
    private fun fail(job: Int, message: String, phase: VoiceJournal.Step, reason: VoiceJournal.Reason, code: Int) {
        if (!active(job)) return
        if (phase == TRANSCRIBE) timing.asr(reason, code) else note(phase, reason, code)
        timing.finish(reason)
        invalidate(message)
    }
    private fun start() {
        if (!allowed()) return
        task = VoiceJournal.task()
        timing = RunTiming(this, task, false, RunTiming.now())
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            note(CAPTURE, MIC_PERMISSION, 0)
            timing.finish(MIC_PERMISSION)
            render("请打开设置，先允许麦克风")
            return
        }
        config = SessionConfig(Setup.prefs(this).all)
        val p = config
        val cloud = p.getBoolean("cloud", false)
        val endpoint = p.getString("asr", Setup.WH).orEmpty()
        val model = p.getString("am", "whisper-1").orEmpty()
        val key = p.getString("ak", "").orEmpty()
        if (cloud && !Echo.valid(endpoint, model, key)) {
            note(TRANSCRIBE, ASR_SETTINGS, 0)
            timing.finish(ASR_SETTINGS)
            render("请先设置语音转写 API 地址和模型")
            return
        }
        target = currentInputConnection
        val job = ++seq
        state = RECORD
        render(if (cloud) "录音中 · API 转写" else "录音中 · 离线识别")
        if (cloud) {
            capture = true
            val run = timing
            Thread({ record(job, run, p) }, "dou-audio").start()
            return
        }
        if (Build.VERSION.SDK_INT < 31 || !SpeechRecognizer.isOnDeviceRecognitionAvailable(this)) {
            fail(job, "系统没有离线识别服务，可配置语音转写 API", TRANSCRIBE, NO_OFFLINE_SERVICE, 0)
            return
        }
        try {
            val recognizer = SpeechRecognizer.createOnDeviceSpeechRecognizer(this)
            sr = recognizer
            recognizer.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(b: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(v: Float) {}
                override fun onBufferReceived(b: ByteArray?) {}
                override fun onEndOfSpeech() {
                    if (active(job) && state == RECORD) {
                        timing.startAsr()
                        state = WAIT
                        render("正在转写…")
                    }
                }
                override fun onError(error: Int) = fail(job, VoiceErrors.offline(error), TRANSCRIBE, ASR_OFFLINE_ERROR, error)
                override fun onPartialResults(b: Bundle?) {}
                override fun onEvent(event: Int, b: Bundle?) {}
                override fun onResults(b: Bundle?) {
                    if (!active(job) || state == PROCESS) return
                    val options = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    sr?.destroy()
                    sr = null
                    handle(job, options?.firstOrNull())
                }
            })
            main.postDelayed({ if (active(job) && (state == RECORD || state == WAIT)) fail(job, "离线识别超时，请重试", TRANSCRIBE, TIMEOUT, 0) }, 65000)
            recognizer.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "zh-CN")
                .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true))
        } catch (ex: Exception) {
            fail(job, "离线识别无法启动，可配置语音转写 API", TRANSCRIBE, NO_OFFLINE_SERVICE, 0)
        }
    }

    private fun stop() {
        if (state != RECORD) return
        timing.startAsr()
        state = WAIT
        capture = false
        render("正在转写…")
        try { sr?.stopListening() }
        catch (ex: Exception) { fail(seq, "停止失败，未填入", CAPTURE, MIC_FAILED, 0) }
    }

    private fun record(job: Int, run: RunTiming, snapshot: SessionConfig) {
        var rec: AudioRecord? = null
        try {
            val min = AudioRecord.getMinBufferSize(16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            if (min <= 0) throw IOException()
            val input = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, 16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(6400, min))
            rec = input
            if (job != seq) return
            if (!capture) {
                main.post { fail(job, "录音太短，请重试", CAPTURE, TOO_SHORT, 0) }
                return
            }
            input.startRecording()
            if (input.recordingState != AudioRecord.RECORDSTATE_RECORDING) throw IOException()
            try {
                snapshot.audio().use { session ->
                    while (job == seq && capture && session.size < session.pcm.size) {
                        val n = input.read(session.pcm, session.size, minOf(1600, session.pcm.size - session.size))
                        if (n <= 0) throw IOException()
                        if (job != seq) return
                        session.append(n)
                    }
                    input.stop()
                    input.release()
                    rec = null
                    if (job != seq) return
                    main.post { if (active(job)) stop() }
                    if (session.size < 3200) {
                        main.post { fail(job, "录音太短，请重试", CAPTURE, TOO_SHORT, 0) }
                        return
                    }
                    run.startAsr()
                    session.retryObserver = Net.RetryObserver { ms -> run.retry(true, ms) }
                    val out = try { session.result() } catch (ex: Exception) {
                        if (!Flow.recoverable(ex) || Flow.online(this) != false) throw ex
                        main.post { if (active(job)) render("录音已暂存 · 等待联网…") }
                        val until = SystemClock.elapsedRealtime() + 120000
                        while (job == seq && Flow.online(this) != true) {
                            if (SystemClock.elapsedRealtime() >= until) throw ex
                            Thread.sleep(750)
                        }
                        if (job != seq) return
                        main.post { if (active(job)) render("重新转写…") }
                        session.result(true)
                    }
                    main.post { handle(job, out) }
                }
            } catch (ex: Exception) {
                main.post { fail(job, VoiceErrors.api(ex), TRANSCRIBE, VoiceJournal.from(ex), VoiceJournal.code(ex)) }
            }
        } catch (ex: Exception) {
            main.post { fail(job, "不能读取录音，请确认麦克风权限", CAPTURE, MIC_FAILED, 0) }
        } finally {
            rec?.let {
                try { it.stop() } catch (_: Exception) {}
                it.release()
            }
        }
    }

    private fun handle(job: Int, raw: String?) {
        if (!active(job) || state == PROCESS) return
        val text = raw.orEmpty().trim { it <= ' ' }
        if (text.isEmpty()) {
            fail(job, "没听到有效文字，请重试", TRANSCRIBE, EMPTY_TRANSCRIPT, 0)
            return
        }
        timing.asr(COMPLETED, 0)
        timing.polish = RunTiming.now()
        val p = config
        val transcript = TermCorrections.apply(text, TermCorrections.read(p.getString(TermCorrections.PREF, "[]").orEmpty()))
        val enabled = p.getBoolean("clean", false)
        val url = p.getString("url", Setup.DS).orEmpty()
        val key = p.getString("key", "").orEmpty()
        val model = p.getString("model", "").orEmpty()
        val vocab = p.getString("vocab", "").orEmpty()
        val configured = Net.valid(url) && key.trim { it <= ' ' }.isNotEmpty() && model.trim { it <= ' ' }.isNotEmpty()
        val mode = Flow.mode(p.getString(Flow.PREF, "均衡"))
        if (!enabled || !configured || Flow.local(transcript, vocab, mode)) {
            finishPolish(job, PolishResult.process(transcript, enabled, configured, vocab, mode) { it })
            return
        }
        state = PROCESS
        render("AI 润色中…")
        val startedAt = SystemClock.elapsedRealtime()
        val budget = PolishBudget.TIMEOUT_MS
        val deadline = PolishBudget.deadline(startedAt)
        val effort = PolishReasoning.saved(p.getString(PolishReasoning.PREF, "{}").orEmpty(), url, model)
        val call = PolishCall(timing).also { it.mode = mode }
        polishCall = call
        deadlineAction = Runnable { finishPolish(job, PolishResult.timeout(transcript).timed(startedAt)) }
            .also { main.postDelayed(it, budget.toLong()) }
        polishRequest = worker.submit {
            if (job != seq) return@submit
            val result = PolishResult.process(transcript, true, true, vocab, mode) {
                Net.polish(url, key, model, it, vocab, "", PolishBudget.remaining(deadline, RunTiming.now()), effort, call)
            }
            main.post { finishPolish(job, result.timed(startedAt)) }
        }
    }

    private fun finishPolish(job: Int, result: PolishResult) {
        if (!active(job)) return
        timing.stage(POLISH, result.why, result.code, timing.polish)
        PolishResult.publish(result.status)
        Setup.statusChanged()
        val e = currentInputEditorInfo
        val search = e != null && (e.imeOptions and EditorInfo.IME_MASK_ACTION) == EditorInfo.IME_ACTION_SEARCH
        commit(job, SpeechPunctuation.forInput(result.text, search) ?: result.text)
    }

    private fun commit(job: Int, value: String) {
        if (!active(job)) return
        timing.insert = RunTiming.now()
        val current = currentInputConnection
        val same = allowed() && current === target
        // Invalidate the session before updating the editor. Never send Enter or editor actions.
        invalidate("")
        if (!same) {
            timing.stage(INSERT, TARGET_CHANGED, 0, timing.insert)
            timing.finish(TARGET_CHANGED)
            BubbleCapture.stash(value)
            render("输入框已切换，可在豆豆语音复制草稿")
            return
        }
        val ok = try { current?.commitText(value, 1) == true } catch (_: RuntimeException) { false }
        val outcome = if (ok) WRITE_REQUESTED else INPUT_REJECTED
        timing.stage(INSERT, outcome, 0, timing.insert)
        timing.finish(outcome)
        if (!ok) BubbleCapture.stash(value)
        render(if (ok) "" else "应用未接收文字，可在豆豆语音复制草稿")
    }
}
