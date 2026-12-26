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

    private var controller: CaptureCard? = null
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null) {
            if(!intent.getBooleanExtra("voiceMemo",false))Bubble.instance?.aborted(intent.getIntExtra("token", -1))
            finish()
            return
        }
        controller = CaptureCard(this, intent)
        controller?.open()
    }
    override fun onResume() {
        super.onResume()
        controller?.beginAudio()
    }
    override fun onStop() {
        controller?.finish()
        super.onStop()
    }
    override fun onDestroy() {
        controller?.finish()
        super.onDestroy()
    }
}

// A Dialog owned by the accessibility service stays outside the application's task.
// Reuse the same controls and audio pipeline for phones requiring a foreground Activity.
internal class CaptureCard(base: android.content.Context, private val intent: Intent) :
    ContextThemeWrapper(base, android.R.style.Theme_Material_Light_Dialog_NoActionBar) {
    private val host = base as? BubbleCapture
    private val memo = host!=null && intent.getBooleanExtra("voiceMemo",false)
    private val service = base as? Bubble
    private val overlay = service?.let { android.app.Dialog(this, android.R.style.Theme_Material_Light_Dialog_NoActionBar) }
    private val window: Window get() = host?.window ?: requireNotNull(overlay?.window)
    private var disposed = false
    private var transferred = false
    private var errorDialog: AlertDialog? = null
    private val isFinishing get() = disposed || host?.isFinishing == true
    private val h = Handler(Looper.getMainLooper())
    @Volatile private var closed = false
    @Volatile private var recording = false
    @Volatile private var stopping = false
    @Volatile private var manualStopAt=0L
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
    private var draftRow:VoiceBook.Draft?=null
    private var originalSpeech=""
    private val english get() = prefs.english
    private val enabled get() = prefs.enabled

    private var retryDialog: AlertDialog? = null
    private fun releaseAudio() {
        val audio = pending
        pending = null
        audio?.close()
    }

    private lateinit var stage: TextView
    private lateinit var line: ProgressBar
    private var since = 0L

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
            val prefix = (if (pending?.offline() == true) "断网录音  " else "录音中  ")
            stage.text = prefix + (sec / 60) + ":" + (if (sec % 60 < 10) "0" else "") + sec % 60
        }
    }

    fun open() {
        task = intent.getLongExtra("task", 0)
        token = intent.getIntExtra("token", -1)
        timing = RunTiming(this, task, true, intent.getLongExtra("startedAt", RunTiming.now()))
        timing.memo=memo
        val bubble = Bubble.instance
        if (!memo && (bubble == null || !bubble.matches(token))) {
            finish()
            return
        }
        if(!memo) bubble?.captureStarted(token)

        val w = window
        if (overlay != null) w.setType(WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY)
        w.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        if(memo) {
            w.addFlags(WindowManager.LayoutParams.FLAG_SECURE or WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            w.setDimAmount(.18f)
        } else w.addFlags(CapturePolicy.FLAGS)
        w.setBackgroundDrawableResource(android.R.color.transparent)
        w.setSoftInputMode(CapturePolicy.SOFT_INPUT)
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

        if(memo) {
            w.setGravity(Gravity.CENTER)
            w.attributes=w.attributes.apply { this.x=0; y=0 }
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
        stop = action("✓", if(memo)"结束并预览" else "结束并填入", 0xFF89EDC9.toInt()).apply {
            setTextColor(0xFF103731.toInt())
            isEnabled = false
            alpha = .55f
            setOnClickListener { endRecording() }
        }
        cancel = action("×", "取消", 0x00223244).apply {
            setOnClickListener {
                note(step, CANCELLED, 0)
                VoiceBook.discard(this@CaptureCard,draftRow)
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
            setAutoSizeTextTypeUniformWithConfiguration(10, 14, 1, android.util.TypedValue.COMPLEX_UNIT_SP)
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
        // Set the first visible frame before attaching the window, so it cannot flash full-size.
        val animateIn = ValueAnimator.areAnimatorsEnabled()
        if (animateIn) {
            controls.alpha = .48f
            controls.translationX = dp(if (right) 6 else -6).toFloat()
            controls.pivotX = if (right) span.toFloat() else 0f
            controls.pivotY = dp(27).toFloat()
            controls.scaleX = .96f
            controls.scaleY = .96f
        }
        w.setContentView(controls)
        w.setLayout(span, dp(54))
        host?.setFinishOnTouchOutside(false)
        overlay?.let {
            it.setCancelable(false)
            it.setOnDismissListener { if (!disposed) finish() }
            it.show()
        }
        if (animateIn) {
            // These compositor-only properties don't re-layout the card or gate microphone startup.
            controls.postOnAnimation {
                if (!disposed && controls.isAttachedToWindow) {
                    controls.animate().alpha(1f).translationX(0f)
                        .scaleX(1f).scaleY(1f).setDuration(165L)
                        .setInterpolator(DecelerateInterpolator()).start()
                }
            }
        }
        prefs = SessionConfig(Setup.prefs(this).all, if(intent.hasExtra("forceEnglish")) intent.getBooleanExtra("forceEnglish",false) else null){LearningStore.hit(this,it)}
        polishCall = PolishCall(timing)
    }

    private inner class CardDrag(private val card: Window, private val width: Int, private val height: Int) : View.OnTouchListener {
        private val slop = ViewConfiguration.get(this@CaptureCard).scaledTouchSlop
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
            stateListAnimator=null;elevation=0f;clipToOutline=true
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(color)
            }
            layoutParams = LinearLayout.LayoutParams(dp(48), dp(48)).apply { setMargins(dp(3), dp(3), dp(3), dp(3)) }
        }
    private fun dp(n: Int): Int = Math.round(n * resources.displayMetrics.density)

    fun beginAudio() {
        if (started || isFinishing) return
        if(memo && !memoUnlocked()){finish();return}
        started = true
        note(CAPTURE, if (overlay != null) OVERLAY_CARD else VISIBLE_CARD, 0)
        // Echo: English mode never starts recording unless AI is on and the LLM is configured.
        if (english && !Translate.ready(enabled, prefs.configured)) {
            fail(EchoPolish.TRANSLATE_NOT_READY + "。也可在首页将输出语言改为中文。", TRANSLATE, POLISH_SETTINGS, 0, "polish")
            return
        }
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
                override fun onError(e: Int) { if (!closed && service != null && since == 0L && (e == SpeechRecognizer.ERROR_AUDIO || e == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS)) h.post { if (!closed) foregroundFallback() } else if (!closed) fail(VoiceErrors.offline(e), TRANSCRIBE, ASR_OFFLINE_ERROR, e) }
                override fun onPartialResults(b: Bundle?) {}
                override fun onEvent(e: Int, b: Bundle?) {}
                override fun onResults(b: Bundle?) = handle(b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull())
            })
            recognizer.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "zh-CN")
                .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true))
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
    private fun memoUnlocked() = getSystemService(android.app.KeyguardManager::class.java)?.isKeyguardLocked==false &&
        getSystemService(PowerManager::class.java)?.isInteractive==true
    private fun tick() {
        if(memo && !memoUnlocked()){finish();return}
        if (closed || !recording || stopping || failed || processing) return
        level(line.progress / 100f)
        h.postDelayed(::tick, 500)
    }
    private fun endRecording() {
        if (closed || stopping || !recording) return
        manualStopAt=Net.monotonicMs()
        timing.startAsr()
        stopping = true
        recording = false
        step = TRANSCRIBE
        phase("转写中")
        try { sr?.stopListening() }
        catch (ex: RuntimeException) { fail("停止录音失败", CAPTURE, MIC_FAILED, 0) }
    }

    private fun cloudRecording() {
        var audio: AudioRecord? = null
        try {
            val min = AudioRecord.getMinBufferSize(16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            if (min <= 0) throw IOException()
            if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED)
                throw SecurityException("Microphone permission revoked")
            val input = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, 16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(min, 12800))
            audio = input
            if (closed) return
            input.startRecording()
            if (input.recordingState != AudioRecord.RECORDSTATE_RECORDING) throw IOException()
            val gap=CaptureGap(Net.monotonicMs())
            val session = prefs.audio(cacheDir)
            session.retryObserver = Net.RetryObserver { ms -> timing.retry(true, ms) }
            session.linkObserver={ex-> timing.stage(VoiceJournal.Step.ASR_LINK,VoiceJournal.from(ex),VoiceJournal.code(ex),-1)}
            pending = session
            if (closed) {
                session.close()
                return
            }

            val frame = ByteArray(1280)
            while (!closed && recording) {
                val n = input.read(frame, 0, frame.size, AudioRecord.READ_NON_BLOCKING)
                if(closed) return
                if(gap.observe(if(!recording && manualStopAt>0) manualStopAt else Net.monotonicMs(),n)) {
                    val saved=session.saveInterrupted(java.io.File(filesDir,"recordings"))
                    h.post { fail(if(saved) "采集中断，录音已保存到本地录音" else "采集中断，未取得可保存音频", CAPTURE, CAPTURE_LOST, 0) }; return
                }
                if(n==0) {Thread.sleep(15);continue}
                if (closed) return
                if (session.size == 0L) {
                    if (service != null && Build.VERSION.SDK_INT >= 29 && input.activeRecordingConfiguration?.isClientSilenced == true)
                        throw IOException("Microphone unavailable in overlay")
                    h.post(::listening)
                }
                val volume = Levels.pcm(frame, 0, n)
                h.post { level(volume) }
                session.append(frame, n)
            }
            input.stop()
            input.release()
            audio=null
            if(closed) return
            if(manualStopAt>0 && gap.observe(manualStopAt,0)) {
                val saved=session.saveInterrupted(java.io.File(filesDir,"recordings"))
                h.post { fail(if(saved) "采集中断，录音已保存" else "采集中断",CAPTURE,CAPTURE_LOST,0) };return
            }
            h.post(::endRecording)
            if (session.size == 0L) {
                h.post { fail("录音太短，请重试", CAPTURE, TOO_SHORT, 0) }
                return
            }
            transcribe(session, false)
        } catch (ex: Exception) {
            if (!closed && service != null && (pending?.size ?: 0L) == 0L) {
                audio?.let { runCatching { it.stop() }; it.release() }
                audio = null
                h.post { if (!closed) foregroundFallback() }
            } else if (!closed) {
                val saved=pending?.saveInterrupted(java.io.File(filesDir,"recordings"))==true
                h.post { fail(if(saved) "录音中断，已保留音频" else "没有成功录音。请检查麦克风权限或关闭正在录音的应用。", CAPTURE, MIC_FAILED, 0) }
            }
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
            val saved=if(!closed && session===pending && !AudioSession.transientFailure(ex)) session.saveInterrupted(java.io.File(filesDir,"recordings")) else false
            h.post {
                if (closed || isFinishing || session !== pending) return@post
                if (AudioSession.transientFailure(ex)) offerRetry(ex, !manual)
                else {
                    fail(VoiceErrors.api(ex)+if(saved) " · 录音已保存" else "", TRANSCRIBE, VoiceJournal.from(ex), VoiceJournal.code(ex))
                }
            }
        }
    }
    private fun offerRetry(ex: Exception, automatic: Boolean) {
        if (closed || isFinishing || pending == null) return
        timing.asr(VoiceJournal.from(ex), VoiceJournal.code(ex))
        stage.text = "待重试"
        line.visibility = View.INVISIBLE
        val audio = pending ?: return
        val watch = automatic && Flow.recoverable(ex)
        var offline = watch && Flow.online(this) == false
        var started = false
        lateinit var dialog: AlertDialog
        fun resumeAudio() {
            if (started || closed || isFinishing || pending !== audio || retryDialog !== dialog) return
            started = true
            dialog.dismiss()
            retryDialog = null
            line.visibility = View.VISIBLE
            phase("重新转写")
            Thread({ transcribe(audio, true) }, "voice-retry").start()
        }
        val hint = if (watch) "检测到断网后，联网将自动重试一次，也可手动重试。" else "可手动重试。"
        dialog = AlertDialog.Builder(this)
            .setMessage(VoiceErrors.api(ex) + " 本次录音暂存到你重试、放弃或退出录音卡为止。" + hint)
            .setPositiveButton("重试") { _, _ -> resumeAudio() }
            .setNegativeButton("放弃录音") { _, _ ->
                note(TRANSCRIBE, CANCELLED, 0)
                timing.finish(CANCELLED)
                if (::polishCall.isInitialized) polishCall.cancel()
                closed = true
                finish()
            }
            .setCancelable(false).create()
        if (!present(dialog)) return
        retryDialog = dialog
        if (watch) h.postDelayed(object: Runnable {
            override fun run() {
                if (started || !dialog.isShowing || closed || isFinishing || pending !== audio) return
                val online = Flow.online(this@CaptureCard)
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
        originalSpeech=text
        if(!memo)draftRow=VoiceBook.begin(this,text)
        timing.asr(COMPLETED, 0)
        timing.polish = RunTiming.now()
        recording = false
        processing = true
        stop.isEnabled = false
        sr?.destroy()
        sr = null
        val transcript = prefs.prepare(text)
        val app = intent.getStringExtra("app")
        if (!prefs.needsModel(transcript)) {
            finishResult(prefs.process(transcript,app,null,polishCall))
            return
        }
        val recent = if(english || memo) null else Bubble.instance?.chineseReference(token)
        step = if(english) TRANSLATE else POLISH
        phase(if(english) "翻译中" else "AI 润色中")
        val start = RunTiming.now()
        polishWorker = Thread({
            if (!closed) {
                val result = prefs.process(transcript,app,recent,polishCall)
                h.post { finishResult(result.timed(start)) }
            }
        },"voice-polish").also { it.start() }
    }
    private fun finishResult(result: PolishResult) {
        if (closed || isFinishing || delivered) return
        if (::polishCall.isInitialized) polishCall.cancel()
        polishWorker?.interrupt()
        polishWorker = null
        if(memo){
            if(memoUnlocked()){
                val text=if(result.fill && result.text.isNotBlank())result.text else originalSpeech
                if(enabled && result.why !in listOf(POLISH_APPLIED,POLISH_UNCHANGED,VoiceJournal.Reason.SHORT_REPLY))
                    Toast.makeText(this,result.status,Toast.LENGTH_SHORT).show()
                val preview=if(enabled)text else SpeechPunctuation.forInput(text,false)
                host?.setResult(Activity.RESULT_OK,Intent().putExtra("memoText",preview).putExtra("memoOriginal",originalSpeech))
            }
            timing.stage(result.step(),result.why,result.code,timing.polish)
            timing.finish(result.why)
            closed=true
            finish()
            return
        }
        if(result.translate && result.fill) {
            timing.translatedFrom=originalSpeech
            if(Translate.shouldRead(prefs.getBoolean(Translate.READ,true),result.translate,result.fill))
                EnglishSpeech.enqueue(this,result.text)
        }
        timing.draft=draftRow
        VoiceBook.complete(this,draftRow,originalSpeech,result)
        draftRow=null
        originalSpeech=""
        timing.stage(result.step(), result.why, result.code, timing.polish)
        PolishResult.publish(result.status)
        Setup.statusChanged()
        if (!result.fill) {
            // A failed English translation never falls back to Chinese: fill nothing, keep the transcript.
            val unlocked = getSystemService(android.app.KeyguardManager::class.java)?.isKeyguardLocked == false
            val raw = result.recovery
            if (unlocked && !raw.isNullOrEmpty()) BubbleCapture.stash(raw)
            timing.finish(result.why)
            Toast.makeText(this, result.status + if (unlocked && !raw.isNullOrEmpty()) "。原文可回豆豆语音「复制未填入的草稿」。" else "",
                Toast.LENGTH_LONG).show()
            closed = true
            finish()
            return
        }
        if (!PolishDelivery.autoFill(enabled,result.why)) {
            val unlocked = getSystemService(android.app.KeyguardManager::class.java)?.isKeyguardLocked == false
            if (unlocked) BubbleCapture.stash(result.text)
            timing.finish(result.why)
            Toast.makeText(this, if (unlocked) "润色未完成，未自动填入。可回豆豆语音复制草稿。" else "润色未完成，未填入。",Toast.LENGTH_SHORT).show()
            closed = true
            finish()
            return
        }

        // Echo notifies when it falls back to the transcript after a polish error.
        if (enabled && !result.translate && result.why != POLISH_APPLIED && result.why != POLISH_UNCHANGED &&
            result.why != VoiceJournal.Reason.SHORT_REPLY && result.why != VoiceJournal.Reason.POLISH_OFF)
            Toast.makeText(this, result.status, Toast.LENGTH_SHORT).show()
        val bubble = Bubble.instance
        if (bubble != null && bubble.matches(token)) {
            if (!result.translate && (result.why == POLISH_APPLIED || result.why == POLISH_UNCHANGED))
                bubble.keepChinese(token,result.text)
            delivered = true
            val search = intent.getBooleanExtra("search", false)
            // Echo outputs its draft or the transcript unchanged. Only plain ASR output keeps DouVoice's punctuation fit.
            pendingDelivery = if (!enabled) SpeechPunctuation.forInput(result.text,search) else result.text
        }
        if (!delivered) {
            if (getSystemService(android.app.KeyguardManager::class.java)?.isKeyguardLocked == false)
                BubbleCapture.stash(result.text)
            timing.finish(TARGET_CHANGED)
        }
        if (delivered) timing.insert = RunTiming.now()
        finish()
    }
    private fun dispatchPending() {
        val text = pendingDelivery ?: return
        pendingDelivery = null
        val bubble = Bubble.instance
        if (bubble != null && bubble.matches(token)) bubble.deliver(token, text, task, timing)
        else {
            if (getSystemService(android.app.KeyguardManager::class.java)?.isKeyguardLocked == false) BubbleCapture.stash(text)
            timing.finish(TARGET_CHANGED)
        }
    }
    private fun note(stage: VoiceJournal.Step, why: VoiceJournal.Reason, code: Int) =
        VoiceJournal.add(this, task, true, stage, why, code,memo=memo)

    private fun fail(s: String, stage: VoiceJournal.Step, why: VoiceJournal.Reason, code: Int, panel: String? = null) {
        if (closed || failed || isFinishing) return
        if (stage == TRANSCRIBE) timing.asr(why, code) else note(stage, why, code)
        timing.finish(why)
        releaseAudio()
        failed = true
        recording = false
        this.stage.text = ""
        line.visibility = View.INVISIBLE
        val error = AlertDialog.Builder(this).setMessage(s)
            .setPositiveButton("关闭") { _, _ -> finish() }
            .setNegativeButton("设置") { _, _ ->
                val mic = checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED
                startActivity(Intent(this, Setup::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra("panel", if (mic) "check" else panel ?: if(memo)"asr" else "api"))
                finish()
            }.setOnCancelListener { finish() }.create()
        errorDialog = error
        if (!present(error)) return
        stop.visibility = View.INVISIBLE
        cancel.visibility = View.INVISIBLE
        sr?.let {
            sr = null
            try { it.cancel(); it.destroy() } catch (_: RuntimeException) {}
        }
    }
    private fun present(d: AlertDialog): Boolean {
        return try {
            d.window?.apply {
                if (overlay != null) setType(WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY)
                if(!memo)addFlags(CapturePolicy.FLAGS)
                setSoftInputMode(CapturePolicy.SOFT_INPUT)
            }
            if(memo) Frost(this).dialog(d) else d.show()
            true
        } catch (_: RuntimeException) {
            finish()
            false
        }
    }

    fun foregroundFallback() {
        val owner = service ?: return
        if (!CapturePolicy.canTransfer(true, owner.matches(token), owner.canRecordHere(),
                since != 0L || (pending?.size ?: 0L) > 0L, closed || disposed || stopping || processing)) {
            if (!disposed) finish()
            return
        }
        transferred = true
        finish()
        owner.launchVisible(intent, token)
    }

    fun finish() {
        if (disposed) return
        disposed = true
        if (!closed && !failed && !delivered && !transferred && ::timing.isInitialized) {
            note(step, INTERRUPTED,0)
            if(!memo && (recording || stopping)) {
                val session=pending
                pending=null
                session?.preserveAndClose(java.io.File(filesDir,"recordings"))
            }
        }
        closed = true
        if (::polishCall.isInitialized) polishCall.cancel()
        polishWorker?.interrupt()
        polishWorker = null
        recording = false
        releaseAudio()
        retryDialog?.dismiss()
        errorDialog?.dismiss()
        runCatching { overlay?.dismiss() }
        service?.detachCapture(this)
        if (host != null && !host.isFinishing) host.finish()
        sr?.let { recognizer ->
            sr = null
            runCatching { recognizer.cancel(); recognizer.destroy() }
        }
        h.removeCallbacksAndMessages(null)
        // All close paths share a single hand-off after removing the card.
        if (delivered) dispatchPending()
        if (!delivered && !transferred && ::timing.isInitialized) {
            timing.finish(INTERRUPTED)
            if(!memo)Bubble.instance?.aborted(token)
        }

    }
}
