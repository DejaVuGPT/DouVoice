package app.douvoice.ime

import app.douvoice.ime.VoiceJournal.Step.*
import app.douvoice.ime.VoiceJournal.Reason.*
import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.InputMethod
import android.app.KeyguardManager
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.*
import android.os.*
import android.view.*
import android.view.accessibility.*
import android.view.inputmethod.EditorInfo
import android.widget.*

class Bubble : AccessibilityService() {
    companion object {
        private var active = java.lang.ref.WeakReference<Bubble>(null)
        val instance: Bubble? get() = active.get()
    }

    private val h = Handler(Looper.getMainLooper())
    private var queued = false
    private var busy = false
    private var captureReady = false
    private var localRecording = false
    private var localRecordingReady = false
    private var seq = 0
    private var localRecordId = 0
    private var previewUntil = 0L
    private val hold = BubbleGesture()
    private var holdWindow = -1
    private val screenTap = ScreenTap()
    private var screenId = 0
    private var screenWindow = -1
    private var screenReading = false
    private var wm: WindowManager? = null
    private var params: WindowManager.LayoutParams? = null
    private var dot: ImageButton? = null
    private var origin: AccessibilityNodeInfo? = null
    private val recentChinese = EchoRecent()
    private var recentOrigin: String? = null
    private var recentNode: Int? = null
    private var recentPackage: String? = null
    private var recentEpoch = 0L
    private var startEpoch = -1L
    private fun clearChineseScope() { recentNode = null; recentPackage = null; recentEpoch++; recentChinese.clear() }
    private fun stableChineseKey(token: Int): String? {
        if (recentOrigin == null || startEpoch != recentEpoch || !matches(token) || locked() ||
            activeWindow() != originalWindow) return null
        val e = editor() ?: return null
        val node = focusedIn(originalWindow)
        val same = node != null && node == origin && textNode(node) && !privateNode(node) &&
            e.fieldId == originalField && e.packageName == originalPackage &&
            hook?.session == originalSession && hook?.compA == -1
        release(node)
        return recentOrigin.takeIf { same }
    }
    internal fun chineseReference(token: Int) = recentChinese.read(stableChineseKey(token),RunTiming.now())
    internal fun keepChinese(token: Int, text: String) = recentChinese.remember(stableChineseKey(token),RunTiming.now(),text)
    private var originalPackage: String? = null
    private var originalWindow = 0
    private var originalField = 0
    private var selA = 0
    private var selB = 0
    private var originalSession = 0L
    private var originalEmpty = false
    private var draftContent:String?=null
    private var draftLength = -1
    private var originalTextEditor = false
    private var focusRequested = false
    private var focusAccepted = false
    private var hook: Hook? = null
    private var retryText: String? = null
    private var retryPackage: String? = null
    private var retryWindow = -1
    private var retryOrigin: AccessibilityNodeInfo? = null
    private var retryTask = 0L
    private var retryUntil = 0L
    private var dragging = false
    @JvmField var state = "服务尚未连接"

    private val update = Runnable {
        queued = false
        val before = state
        refresh()
        if (state != before) Setup.statusChanged()
    }

    private val delayedTap = Runnable {
        val window = screenTap.takeSingle()
        if (window >= 0 && window == activeWindow() && dot != null && screenAllowed(window)) dot?.performClick()
    }

    private var holdReady=false
    private var holdHint:TextView?=null
    private val holdTimer = Runnable {
        if (hold.pending() && SystemClock.uptimeMillis()>=hold.deadline()) activateHold()
    }
    private fun holdModes():Pair<Boolean,Boolean>{
        val p=Setup.prefs(this)
        return p.getBoolean(HoldActions.TRANSLATE,true) to p.getBoolean(HoldActions.RECORD,true)
    }
    private fun activateHold(){
        if(holdReady || !hold.pending())return
        val (en,rec)=holdModes()
        holdReady=true
        if(en || rec) {
            dot?.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            showHoldHint(HoldActions.hint(en,rec))
        }
    }
    private fun showHoldHint(message:String){
        val a=params?:return
        val manager=wm?:return
        holdHint?.let{it.text=message;return}
        val view=TextView(this).apply {
            text=message;textSize=14f;gravity=Gravity.CENTER
            setTextColor(Color.WHITE);setPadding(dp(8),dp(8),dp(8),dp(8))
            background=android.graphics.drawable.GradientDrawable().apply{setColor(Palette.RECORDING_SURFACE);cornerRadius=dp(16).toFloat()}
        }
        val d=resources.displayMetrics
        val width=minOf(dp(250),d.widthPixels-dp(16))
        val p=WindowManager.LayoutParams(width,-2,WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_SECURE,PixelFormat.TRANSLUCENT)
        p.gravity=Gravity.TOP or Gravity.LEFT;p.x=(a.x+a.width/2-width/2).coerceIn(dp(8),maxOf(dp(8),d.widthPixels-width-dp(8)))
        p.y=(a.y-dp(62)).coerceAtLeast(dp(48))
        try{manager.addView(view,p);holdHint=view}catch(_:RuntimeException){}
    }
    private fun clearHoldHint(){holdHint?.let { runCatching{wm?.removeViewImmediate(it)} };holdHint=null}
    private fun performHold(action:HoldActions.Action){
        if(holdWindow!=activeWindow() || locked())return
        when(action){
            HoldActions.Action.RECORD->beginLocalRecording(true)
            HoldActions.Action.TRANSLATE->begin(true)
            else->Unit
        }
    }

    private val changes = SharedPreferences.OnSharedPreferenceChangeListener { p, k ->
        if (k == "bubble" && !p.getBoolean(k, false)) {
            cancel()
            cancelScreenTap()
            clearScreen()
        }
        if (k == "bubble" || k == "pin" || k == "left" || k == "horizontal" || k == "glyph" ||
            k == "transparency" || k == "height" || k == BubbleRules.DIAMETER_KEY || k == BubbleRules.LEGACY_SIZE_KEY) schedule()
    }

    @android.annotation.TargetApi(33)
    private inner class Hook : InputMethod(this@Bubble) {
        var a = -1
        var b = -1
        var compA = -1
        var compB = -1
        var session = 0L

        override fun onStartInput(e: EditorInfo, restarting: Boolean) {
            super.onStartInput(e, restarting)
            if (!restarting || e.fieldId <= 0 || e.fieldId != originalField || e.packageName != recentPackage)
                clearChineseScope()
            session++
            a = e.initialSelStart
            b = e.initialSelEnd
            compA = -1
            compB = -1
            wakeInsert()
            schedule()
        }

        override fun onFinishInput() {
            super.onFinishInput()
            clearChineseScope()
            session++
            a = -1
            b = -1
            compA = -1
            compB = -1
            schedule()
        }

        override fun onUpdateSelection(x: Int, y: Int, na: Int, nb: Int, ca: Int, cb: Int) {
            a = na
            b = nb
            compA = ca
            compB = cb
        }
    }

    override fun onCreateInputMethod(): InputMethod =
        if(Build.VERSION.SDK_INT>=33) Hook().also { hook=it } else error("Requires Android 13")

    private val screenEvents=object:android.content.BroadcastReceiver(){
        override fun onReceive(context:android.content.Context,intent:Intent){
            if(intent.action==Intent.ACTION_SCREEN_OFF) {
                hide()
                clearPinnedCount()
                clearChineseScope()
                cancel()
            } else schedule()
        }
    }
    override fun onCreate(){
        super.onCreate()
        registerReceiver(screenEvents,android.content.IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        })
    }
    override fun onServiceConnected() {
        active = java.lang.ref.WeakReference(this)
        wm = getSystemService(WindowManager::class.java)
        state = "无障碍已连接"
        Setup.prefs(this).registerOnSharedPreferenceChangeListener(changes)
        Setup.statusChanged()
        schedule()
        h.postDelayed(::schedule, 300)
    }

    private var waiting: Runnable? = null
    private val editorWait = EditorWait()
    private fun wakeInsert() {
        val task = waiting ?: return
        if (!editorWait.wake(SystemClock.uptimeMillis())) return
        h.removeCallbacks(task)
        h.post(task)
    }

    override fun onAccessibilityEvent(e: AccessibilityEvent?) {
        if (e != null && e.packageName?.toString() != packageName &&
            (e.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ||
             e.eventType == AccessibilityEvent.TYPE_VIEW_FOCUSED) && recentNode != null) {
            val node = if (e.eventType == AccessibilityEvent.TYPE_VIEW_FOCUSED) e.source else null
            if (node == null || node.hashCode() != recentNode || e.windowId != originalWindow ||
                e.packageName?.toString() != recentPackage) clearChineseScope()
            release(node)
        }
        if (e != null && (e.eventType == AccessibilityEvent.TYPE_WINDOWS_CHANGED || e.windowId == originalWindow)) wakeInsert()
        schedule()
    }

    // The event and timer share one pending callback. Early events do not consume the retry budget.
    private fun awaitEditor(delay: Long, again: (Int) -> Unit) {
        val ticket = editorWait.arm(SystemClock.uptimeMillis(), delay)
        val work = object : Runnable {
            override fun run() {
                if (waiting !== this) return
                waiting = null
                val tick = editorWait.claim(ticket, SystemClock.uptimeMillis())
                if (tick >= 0) again(tick)
            }
        }
        waiting = work
        h.postDelayed(work, editorWait.remaining(SystemClock.uptimeMillis()))
    }

    fun schedule() {
        if (!queued) {
            queued = true
            h.postDelayed(update, 16)
        }
    }

    override fun onConfigurationChanged(c: android.content.res.Configuration) {
        super.onConfigurationChanged(c)
        dismissCopy()
        clearPinned()
        schedule()
    }

    override fun onInterrupt() {
        clearPinned()
        cancel()
        clearScreen()
        hide()
    }

    override fun onDestroy() {
        unregisterReceiver(screenEvents)
        clearPinned()
        EnglishSpeech.stop()
        Setup.prefs(this).unregisterOnSharedPreferenceChangeListener(changes)
        clearRetry()
        cancel()
        clearScreen()
        hide()
        h.removeCallbacksAndMessages(null)
        if (instance === this) active.clear()
        Setup.statusChanged()
        super.onDestroy()
    }

    private fun release(n: AccessibilityNodeInfo?) {
        if (n != null && Build.VERSION.SDK_INT < 33) n.recycle()
    }

    private fun privateNode(n: AccessibilityNodeInfo?) =
        n != null && (n.isPassword || Build.VERSION.SDK_INT >= 34 && n.isAccessibilityDataSensitive)

    private fun editableNode(n: AccessibilityNodeInfo?) =
        n != null && n.isEditable && !privateNode(n) && n.isEnabled && n.isVisibleToUser

    private fun textNode(n: AccessibilityNodeInfo?) = n != null && editableNode(n) && n.isFocused

    private fun editor(): EditorInfo? {
        if(Build.VERSION.SDK_INT<33) return null
        val input=hook ?:return null
        return if(input.currentInputStarted) input.currentInputEditorInfo else null
    }

    private fun windows(): List<AccessibilityWindowInfo> = try { getWindows() ?: emptyList() }
        catch (_: RuntimeException) { emptyList() }

    private fun focused(): AccessibilityNodeInfo? = try { findFocus(AccessibilityNodeInfo.FOCUS_INPUT) }
        catch (_: RuntimeException) { null }

    private fun focusedIn(window: Int): AccessibilityNodeInfo? {
        if (window < 0) return null
        val n = focused()
        if (n != null && n.windowId == window && (textNode(n) || n.isPassword)) return n
        release(n)
        // The overlay / keyboard can temporarily own global focus. Inspect only the foreground application.
        for (w in windows()) if (w.id == window && w.type == AccessibilityWindowInfo.TYPE_APPLICATION) {
            val root = try { w.root } catch (_: RuntimeException) { return null }
            if (root == null) return null
            return try { root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) }
            catch (_: RuntimeException) { null }
            finally { release(root) }
        }
        return null
    }

    private fun supported(e: EditorInfo?, n: AccessibilityNodeInfo?) =
        e != null && VoiceIme.accepts(e.inputType) && !privateNode(n)

    private fun activeWindow(): Int {
        var id = -1
        for (w in windows()) if (w.type == AccessibilityWindowInfo.TYPE_APPLICATION) {
            if (w.isFocused) return w.id
            if (w.isActive) id = w.id
        }
        return id
    }

    private fun nodePackage(n: AccessibilityNodeInfo?) = n?.packageName?.toString()
    private fun empty(n: AccessibilityNodeInfo?) = n != null && (n.isShowingHintText || android.text.TextUtils.isEmpty(n.text))

    private fun nodeAllowsEntry(n: AccessibilityNodeInfo?, matchingTextEditor: Boolean) =
        n != null && BubbleRules.customTextNode(textNode(n), matchingTextEditor, n.inputType, VoiceIme.accepts(n.inputType)) &&
            n.actionList.contains(AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_TEXT)

    private fun ownWindow(id: Int): Boolean {
        if (id < 0) return false
        for (w in windows()) if (w.id == id) {
            var root: AccessibilityNodeInfo? = null
            return try { root = w.root; packageName == nodePackage(root) }
            catch (_: RuntimeException) { false }
            finally { release(root) }
        }
        return false
    }

    private fun imeTop(fallback: Int): Int {
        val width = resources.displayMetrics.widthPixels
        var limit = fallback
        for (w in windows()) if (w.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD) {
            val r = Rect()
            w.getBoundsInScreen(r)
            limit = minOf(limit, BubbleRules.keyboardTop(width, fallback, r.left, r.top, r.right, r.bottom, dp(110)))
        }
        return limit
    }

    fun preview() {
        previewUntil = SystemClock.uptimeMillis() + 6500
        schedule()
        h.postDelayed(::schedule, 6600)
    }

    private fun locked() = getSystemService(KeyguardManager::class.java)?.isKeyguardLocked != false || getSystemService(PowerManager::class.java)?.isInteractive!=true
    private fun dp(n: Int) = Math.round(resources.displayMetrics.density * n)
    private fun ballSize(p: SharedPreferences) = dp(Setup.bubbleDiameter(p))

    private fun refresh() {
        val manager = wm ?: return
        val preview = SystemClock.uptimeMillis() < previewUntil
        val p = Setup.prefs(this)
        if ((!p.getBoolean("bubble", true) && !preview) || busy || localRecording || screenReading || ScreenTextBridge.previewing() || locked()) {
            state = if (localRecording) "正在本地录音" else if (busy) "正在录音或整理" else "悬浮球已关闭或屏幕锁定"
            hide()
            if((busy || localRecording) && !locked() && p.getBoolean("bubble",true)) showPinnedCount()
            else clearPinnedCount()
            return
        }
        clearPinnedCount()
        if (Build.VERSION.SDK_INT < 33 && !preview) {
            state = "悬浮球需要 Android 13 或以上"
            hide()
            return
        }
        val info = editor()
        val n = focused()
        val secure = privateNode(n) || info != null && !VoiceIme.accepts(info.inputType) && info.inputType != 0
        val show = BubbleRules.show(preview, secure, p.getBoolean("pin", true), supported(info, n), textNode(n))
        release(n)
        if (!show) {
            state = if (secure) "敏感或非文字输入框已隐藏" else "已连接 · 等待文字输入框"
            hide()
            return
        }
        val gravity = Gravity.TOP or Gravity.LEFT
        val d = resources.displayMetrics
        val size = ballSize(p)
        val bottom = BubbleRules.bottom(d.heightPixels, imeTop(d.heightPixels), size, dp(8), dp(46))
        val y = BubbleRules.clamp(Math.round(d.heightPixels * p.getFloat("height", .68f)), dp(48), bottom)
        if (dragging || hold.pending()) return
        val x = BubbleRules.position(p.getFloat("horizontal", if (p.getBoolean("left", false)) 0f else 1f), d.widthPixels, size, dp(8))
        val oldDot = dot
        if (oldDot != null) {
            oldDot.setImageResource(Setup.glyph(p))
            if (!oldDot.isPressed) oldDot.alpha = BubbleRules.alpha(p.getInt("transparency", 45))
            val a = params ?: return
            if (a.x != x || a.y != y || a.width != size || a.height != size || a.gravity != gravity) {
                a.x = x
                a.y = y
                a.width = size
                a.height = size
                a.gravity = gravity
                try { manager.updateViewLayout(oldDot, a); positionCopy(a) }
                catch (_: RuntimeException) {
                    hide()
                    state = "系统拒绝调整悬浮球位置"
                    return
                }
            }

            state = "悬浮球已显示"
            return
        }
        // Both flavors use a framework Theme.Material service context, without AppCompat theming.
        @android.annotation.SuppressLint("AppCompatCustomView")
        val v = object : ImageButton(this) {
            private val ring = Paint(Paint.ANTI_ALIAS_FLAG)
            override fun onDraw(canvas: Canvas) {
                super.onDraw(canvas)
                if (!hold.pending() || holdModes().let{!it.first && !it.second}) return
                val inset = dp(5).toFloat()
                val angle = 360 * hold.fraction(SystemClock.uptimeMillis())
                ring.style = Paint.Style.STROKE
                ring.strokeWidth = dp(6).toFloat()
                ring.strokeCap = Paint.Cap.ROUND
                ring.color = 0xD3222C32.toInt()
                canvas.drawOval(inset, inset, width - inset, height - inset, ring)
                ring.strokeWidth = dp(4).toFloat()
                ring.color = 0xFFFF5264.toInt()
                if (angle > 0) canvas.drawArc(inset, inset, width - inset, height - inset, -90f, angle, false, ring)
                postInvalidateOnAnimation()
            }
        }
        v.setImageResource(Setup.glyph(p))
        v.alpha = BubbleRules.alpha(p.getInt("transparency", 45))
        v.scaleType = ImageView.ScaleType.FIT_CENTER
        v.setPadding(0, 0, 0, 0)
        v.setBackgroundColor(Color.TRANSPARENT)
        v.contentDescription = if (ScreenTextBridge.available()) "单击中文听写，快速双击截屏取字，按住两秒选择功能"
            else "单击中文听写，按住两秒选择功能"
        v.setOnClickListener { begin() }
        v.setOnLongClickListener {
            val (en,rec)=holdModes()
            when {
                rec && !en -> beginLocalRecording(false)
                en && !rec -> begin(true)
                en && rec -> toast("长按 2 秒后左滑中译英、右滑本地录音")
            };true
        }
        v.accessibilityDelegate=object:View.AccessibilityDelegate(){
            private val translateAction=0x0102D601
            private val recordAction=0x0102D602
            override fun onInitializeAccessibilityNodeInfo(host:View,info:AccessibilityNodeInfo){
                super.onInitializeAccessibilityNodeInfo(host,info)
                val (en,rec)=holdModes()
                if(en)info.addAction(AccessibilityNodeInfo.AccessibilityAction(translateAction,"中译英"))
                if(rec)info.addAction(AccessibilityNodeInfo.AccessibilityAction(recordAction,"本地录音"))
            }
            override fun performAccessibilityAction(host:View,action:Int,args:Bundle?):Boolean {
                val (en,rec)=holdModes()
                if(action==translateAction && en){begin(true);return true}
                if(action==recordAction && rec){beginLocalRecording(false);return true}
                return super.performAccessibilityAction(host,action,args)
            }
        }
        v.setOnTouchListener(Drag())
        val a = WindowManager.LayoutParams(size, size, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.TRANSLUCENT)
        a.gravity = gravity
        a.x = x
        a.y = y
        try {
            manager.addView(v, a)
            dot = v
            params = a
            positionCopy(a)
            state = "悬浮球已显示"
            if (!preview && !p.getBoolean("recordingGestureExplained", false)) {
                p.edit().putBoolean("recordingGestureExplained", true).apply()
                toast("单击中文听写，长按 2 秒后左右滑动选择功能")
            }
        } catch (e: RuntimeException) {
            state = "系统未允许绘制悬浮球 · " + e.javaClass.simpleName
        }
    }

    private inner class Drag : View.OnTouchListener {
        private var x = 0f
        private var y = 0f
        private var start = 0
        private var startX = 0
        private var slop = 0
        private var size = 0
        private var multiTouch = false
        private var secondTap = false
        private var useDoubleTap = false

        override fun onTouch(v: View, e: MotionEvent): Boolean {
            if (v !== dot) return false
            val a = params ?: return false
            val p = Setup.prefs(this@Bubble)
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    cancelHold()
                    multiTouch = false
                    holdWindow = activeWindow()
                    useDoubleTap = BubbleRules.waitForTap(ScreenTextBridge.available(), Setup.prefs(this@Bubble).getBoolean("doubleTapOcr", true))
                    if (!useDoubleTap) screenTap.cancel()
                    secondTap = useDoubleTap && screenTap.takeSecond(e.downTime, holdWindow)
                    h.removeCallbacks(delayedTap)
                    hold.start(e.downTime)
                    if(holdModes().let{it.first || it.second})h.postAtTime(holdTimer, hold.deadline())
                    v.invalidate()
                    x = e.rawX
                    y = e.rawY
                    start = a.y
                    startX = a.x
                    size = a.width
                    slop = BubbleRules.threshold(p.getInt("touch", 1), ViewConfiguration.get(this@Bubble).scaledTouchSlop) +
                        maxOf(0, (size - dp(54)) / 4)
                    v.isPressed = true
                    v.alpha = 1f
                }
                MotionEvent.ACTION_POINTER_DOWN -> {
                    multiTouch = true
                    cancelHold()
                    dragging = false
                    v.isPressed = false
                }
                MotionEvent.ACTION_MOVE -> {
                    if(multiTouch)return true
                    if(!dragging && hold.pending() && e.eventTime>=hold.deadline())activateHold()
                    if(holdReady){
                        val (en,rec)=holdModes()
                        val choice=HoldActions.choose(en,rec,e.rawX-x,e.rawY-y,dp(20).toFloat())
                        showHoldHint(HoldActions.hint(en,rec,choice))
                        return true
                    }
                    if (!dragging && distance(e) <= slop) return true
                    cancelHold()
                    dragging = true
                    val d = resources.displayMetrics
                    a.x = BubbleRules.clamp(startX + Math.round(e.rawX - x), dp(8), BubbleRules.edge(d.widthPixels, size, dp(8)))
                    a.y = BubbleRules.clamp(start + Math.round(e.rawY - y), dp(48),
                        BubbleRules.bottom(d.heightPixels, imeTop(d.heightPixels), size, dp(8), dp(46)))
                    try { wm?.updateViewLayout(v, a); positionCopy(a) } catch (_: RuntimeException) { hide() }
                }
                MotionEvent.ACTION_UP -> {
                    v.isPressed = false
                    v.alpha = BubbleRules.alpha(p.getInt("transparency", 45))
                    h.removeCallbacks(holdTimer)
                    val longPress=hold.pending() && e.eventTime>=hold.deadline()
                    val (en,rec)=holdModes()
                    val selection=if(longPress && !dragging && !multiTouch)
                        HoldActions.choose(en,rec,e.rawX-x,e.rawY-y,dp(20).toFloat()) else HoldActions.Action.NONE
                    val action = hold.release(e.eventTime, !dragging && !multiTouch && distance(e) <= slop)
                    clearHoldHint();holdReady=false
                    v.invalidate()
                    if (!dragging) {
                        if (longPress){cancelScreenTap();performHold(selection)}
                        else if (action == BubbleGesture.Outcome.TAP) {
                            val window = activeWindow()
                            if (!useDoubleTap || window < 0 || SystemClock.uptimeMillis() < previewUntil) v.performClick()
                            else if (holdWindow == window && secondTap) {
                                if (ScreenTap.quick(e.downTime, e.eventTime)) beginScreenRead(window)
                            } else if (holdWindow == window) {
                                screenTap.start(e.eventTime, window)
                                h.postAtTime(delayedTap, e.eventTime + ScreenTap.GAP)
                            }
                        }
                    } else {
                        dragging = false
                        val d = resources.displayMetrics
                        val horizontal = BubbleRules.positionFraction(a.x, d.widthPixels, a.width, dp(8))
                        p.edit().putFloat("horizontal", horizontal).putBoolean("left", horizontal < .5f)
                            .putFloat("height", a.y.toFloat() / d.heightPixels).apply()
                    }
                    schedule()
                }
                MotionEvent.ACTION_CANCEL -> {
                    cancelHold()
                    v.isPressed = false
                    v.alpha = BubbleRules.alpha(p.getInt("transparency", 45))
                    dragging = false
                    schedule()
                }
            }
            return true
        }

        private fun distance(e: MotionEvent) = Math.hypot((e.rawX - x).toDouble(), (e.rawY - y).toDouble())
    }

    private fun cancelHold() {
        h.removeCallbacks(holdTimer)
        hold.cancel()
        holdReady=false
        clearHoldHint()
        dot?.invalidate()
    }

    private fun cancelScreenTap() {
        h.removeCallbacks(delayedTap)
        screenTap.cancel()
    }

    private var previewCard:ResultPreview?=null
    private val pinnedCards=ArrayList<ResultPreview>()
    private val pinnedRows=HashMap<ResultPreview,Long>()
    internal fun isPinned(id:Long)=pinnedRows.containsValue(id)
    internal fun removePinnedRow(id:Long){pinnedRows.entries.firstOrNull{it.value==id}?.key?.let(::removePreview)}
    private var pinnedCount:TextView?=null
    private fun dismissCopy() {
        previewCard?.close()
        previewCard=null
    }
    private fun removePreview(card:ResultPreview){
        if(previewCard===card)previewCard=null
        pinnedCards.remove(card)
        val changed=pinnedRows.remove(card)!=null
        card.close()
        if(changed)VoiceBook.changed?.invoke()
        params?.let(::positionCopy)
        schedule()
    }
    private fun clearPinned(){
        pinnedCards.toList().forEach{it.close()};pinnedCards.clear();pinnedRows.clear();clearPinnedCount();VoiceBook.changed?.invoke()
    }
    private fun clearPinnedCount(){pinnedCount?.let{runCatching{wm?.removeViewImmediate(it)}};pinnedCount=null}
    private fun showPinnedCount(){
        if(pinnedCards.isEmpty() || pinnedCount!=null)return
        val v=TextView(this).apply{
            text="📌 "+pinnedCards.size;textSize=12f;setTextColor(Color.WHITE)
            setPadding(dp(8),dp(6),dp(8),dp(6))
            background=android.graphics.drawable.GradientDrawable().apply{setColor(Palette.RECORDING_SURFACE);cornerRadius=dp(12).toFloat()}
        }
        val p=WindowManager.LayoutParams(-2,-2,WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_SECURE,PixelFormat.TRANSLUCENT)
        p.gravity=Gravity.TOP or Gravity.RIGHT;p.y=dp(48);p.x=dp(8)
        try{val manager=wm?:return;manager.addView(v,p);pinnedCount=v}catch(_:RuntimeException){}
    }
    private fun pinPreview(card:ResultPreview,timing:RunTiming){
        if(pinnedCards.contains(card)){removePreview(card);return}
        if(previewCard!==card || locked())return
        if(!Preview64Rules.canPin(pinnedCards.size)){toast("最多固定两条，请先关闭一条");return}
        card.pinPending(true)
        VoiceBook.pin(this,timing.draft){id->
            card.pinPending(false)
            if(id==null){if(previewCard===card)toast("无法保存置顶记录，请在语音记录中重试");return@pin}
            if(previewCard!==card || locked())return@pin
            if(!Preview64Rules.canPin(pinnedCards.size))return@pin
            if(pinnedRows.containsValue(id)){removePreview(card);return@pin}
            previewCard=null;card.setPinned(true);pinnedCards.add(card);pinnedRows[card]=id
            VoiceBook.changed?.invoke()
            params?.let(::positionCopy)
        }
    }
    private fun createPreview(value:String,timing:RunTiming,recovery:Boolean)=
        ResultPreview(this,value,timing.translatedFrom,recovery,::removePreview,{pinPreview(it,timing)},{card->
            if(pinnedCards.contains(card))params?.let(::positionCopy)
        })
    private fun positionCopy(a:WindowManager.LayoutParams) {
        if(locked())return
        val manager=wm ?:return
        var top=dp(48)
        pinnedCards.toList().forEach{top+=it.showPinned(manager,top)+dp(8)}
        previewCard?.show(manager,a)
    }
    private fun showRecovery(value:String,timing:RunTiming) {
        if(locked() || busy) return
        dismissCopy()
        previewCard=createPreview(value,timing,true)
        if(dot!=null)params?.let { positionCopy(it) }
    }
    private fun hide() {
        dismissCopy()
        pinnedCards.forEach{it.suspendCard()}
        if(!busy && !localRecording || locked())clearPinnedCount()
        cancelScreenTap()
        cancelHold()
        dragging = false
        val oldDot = dot
        if (oldDot != null) {
            try { wm?.removeViewImmediate(oldDot) } catch (_: RuntimeException) {}
            dot = null
            params = null
        }
    }

    private fun screenAllowed(window: Int): Boolean {
        if (window < 0 || busy || localRecording || screenReading || !Setup.prefs(this).getBoolean("bubble", true) || locked()) return false
        val n = focusedIn(window)
        val e = editor()
        return try { !privateNode(n) && (e == null || e.inputType == 0 || VoiceIme.accepts(e.inputType)) }
        finally { release(n) }
    }

    private fun clearScreen() {
        screenId++
        screenReading = false
        screenWindow = -1
    }

    private fun acceptsScreen(id: Int, window: Int) = screenReading && id == screenId && screenWindow == window &&
        activeWindow() == window && Setup.prefs(this).getBoolean("bubble", true) && !locked()

    private fun finishScreen(id: Int, result: String?, error: String?) {
        if (!screenReading || id != screenId) return
        val current = acceptsScreen(id, screenWindow)
        clearScreen()
        if (current && result != null && !result.isBlank()) {
            try { ScreenTextBridge.open(this, result) }
            catch (_: RuntimeException) { toast("无法打开取字结果，请重试") }
        } else if (current) {
            toast(error ?: "没有识别到文字")
        }
        schedule()
    }

    private fun beginScreenRead(window: Int) {
        if (Build.VERSION.SDK_INT<34 || !ScreenTextBridge.available() || !screenAllowed(window) || activeWindow() != window || ownWindow(window)) return
        val id = ++screenId
        screenWindow = window
        screenReading = true
        hide()
        h.postDelayed({ finishScreen(id, null, "截屏取字超时，请重试") }, 8000)
        try {
            takeScreenshotOfWindow(window, mainExecutor, object : TakeScreenshotCallback {
                override fun onSuccess(result: ScreenshotResult) {
                    if (!acceptsScreen(id, window)) {
                        result.hardwareBuffer.close()
                        finishScreen(id, null, null)
                        return
                    }
                    ScreenTextBridge.recognize(this@Bubble, result) { text, error -> finishScreen(id, text, error) }
                }

                override fun onFailure(code: Int) {
                    finishScreen(id, null, if (code == ERROR_TAKE_SCREENSHOT_SECURE_WINDOW) "这个页面禁止截屏"
                        else "无法截取当前窗口，请重试")
                }
            })
        } catch (_: RuntimeException) {
            finishScreen(id, null, "截屏不可用，请检查豆豆语音的无障碍服务")
        }
    }

    fun localRecordingStarted(id: Int): Boolean {
        if (!localRecording || id != localRecordId || !Setup.prefs(this).getBoolean("bubble", true)) return false
        localRecordingReady = true
        return true
    }

    fun localRecordingFinished(id: Int) {
        if (id != localRecordId) return
        localRecording = false
        localRecordingReady = false
        schedule()
    }

    private fun beginLocalRecording(fromTouch: Boolean) {
        EnglishSpeech.stop()
        if (localRecording || busy || screenReading || ScreenTextBridge.previewing() || dot == null ||
            !Setup.prefs(this).getBoolean("bubble", true)) return
        val currentDot = dot ?: return
        currentDot.isPressed = false
        currentDot.alpha = BubbleRules.alpha(Setup.prefs(this).getInt("transparency", 45))
        if (SystemClock.uptimeMillis() < previewUntil) {
            toast("长按 2 秒录音。试用预览不会开启麦克风。")
            return
        }
        val window = activeWindow()
        if (fromTouch && holdWindow != window) return
        val n = focusedIn(window)
        val e = editor()
        val sensitive = privateNode(n) || e != null && e.inputType != 0 && !VoiceIme.accepts(e.inputType)
        release(n)
        if (sensitive || locked()) return
        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            toast("请先在豆豆语音的权限管理中授权麦克风")
            return
        }
        val a = params ?: return
        val x = a.x
        val y = a.y
        val diameter = a.width
        localRecording = true
        localRecordingReady = false
        hide()
        val request = ++localRecordId
        h.postDelayed({
            if (localRecording && localRecordId == request && !localRecordingReady) {
                localRecordingFinished(request)
                toast("录音卡未打开，请重试")
            }
        }, 3000)
        try {
            startActivity(Intent(this, LocalRecordActivity::class.java).putExtra("recordLaunchId", request)
                .putExtra("bubbleSize", diameter).putExtra("x", x).putExtra("y", y)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK))
        } catch (_: RuntimeException) {
            localRecordingFinished(request)
            toast("系统不允许打开录音卡")
        }
    }

    private fun begin(forceEnglish:Boolean=false) {
        EnglishSpeech.stop()
        if (localRecording || busy || screenReading || ScreenTextBridge.previewing()) return
        if (SystemClock.uptimeMillis() < previewUntil) {
            toast("悬浮球显示正常。到备忘录点输入框后再录音。")
            return
        }
        val window = activeWindow()
        val n = focusedIn(window)
        val e = editor()
        if (!forceEnglish && retryText != null && SystemClock.uptimeMillis() < retryUntil && retryText === BubbleCapture.recovery) {
            val pkg = retryPackage
            if (pkg != null && ((e != null && pkg == e.packageName) || pkg == nodePackage(n))) {
                retryCurrent(n, e, window)
                release(n)
                return
            }
            clearRetry()
        }
        if (locked() || privateNode(n) || e != null && e.inputType != 0 && !VoiceIme.accepts(e.inputType)) {
            release(n)
            hide()
            return
        }
        val hasNode = n != null && textNode(n) && n.windowId == window
        val input = hook
        val target = e != null && supported(e, n) && input?.currentInputConnection != null && window >= 0 &&
            input.compA < 0 && (!hasNode || e.packageName != null && e.packageName == nodePackage(n))
        originalTextEditor = hasNode && e != null && supported(e, n) && e.packageName != null && e.packageName == nodePackage(n)
        val nativeTarget = hasNode && nodeAllowsEntry(n, originalTextEditor) && empty(n)
        originalEmpty = hasNode && empty(n)
        draftLength = if (hasNode && !originalEmpty) n?.text?.length ?: -1 else -1
        draftContent=if(draftLength>0)n?.text?.toString() else null
        origin = if (hasNode && (target || nativeTarget)) n else { release(n); null }
        originalPackage = if (target) e?.packageName else if (nativeTarget) nodePackage(origin) else null
        originalWindow = window
        originalField = if (target) e?.fieldId ?: -1 else -1
        originalSession = if (target) input?.session ?: -1L else -1
        selA = if (target) input?.a ?: -1 else -1
        selB = if (target) input?.b ?: -1 else -1
        focusRequested = false
        focusAccepted = false
        val task = VoiceJournal.task()
        val startedAt = RunTiming.now()
        val token = ++seq
        busy = true
        captureReady = false
        val a = params
        val y = a?.y ?: dp(150)
        val x = a?.x ?: dp(10)
        val diameter = a?.width ?: dp(54)
        val search = target && e != null && (e.imeOptions and EditorInfo.IME_MASK_ACTION) == EditorInfo.IME_ACTION_SEARCH
        recentNode = origin?.hashCode()
        recentPackage = originalPackage
        startEpoch = recentEpoch
        recentOrigin = if (target && originalTextEditor && !search && originalField > 0 && originalSession >= 0)
            "$recentEpoch:$originalWindow:$originalPackage:$originalField:$recentNode" else null
        val request = Intent(this, BubbleCapture::class.java).putExtra("task", task).putExtra("startedAt", startedAt)
            .putExtra("token", token).putExtra("bubbleSize", diameter).putExtra("y", y).putExtra("x", x)
            .putExtra("app", Flow.appLabel(this, originalPackage)).putExtra("search", search).putExtra("forceEnglish",forceEnglish)
        try {
            val card = CaptureCard(this, request)
            activeCard = card
            card.open()
            if (activeCard === card && canRecordHere()) {
                // Keep the bubble in place until its replacement window has been attached.
                hide()
                card.beginAudio()
                h.post(checkCard)
            } else card.finish()
        } catch (_: RuntimeException) {
            val card = activeCard
            if (card != null) card.foregroundFallback() else launchVisible(request, token)
        }
    }

    private var activeCard: CaptureCard? = null
    internal fun canRecordHere() = !locked() && getSystemService(PowerManager::class.java)?.isInteractive == true &&
        activeWindow() == originalWindow
    private val checkCard = object : Runnable {
        override fun run() {
            val card = activeCard ?: return
            if (locked() || getSystemService(PowerManager::class.java)?.isInteractive != true) {
                card.finish()
                return
            }
            h.postDelayed(this, 400)
        }
    }
    internal fun detachCapture(card: CaptureCard) {
        if (activeCard === card) {
            activeCard = null
            h.removeCallbacks(checkCard)
        }
    }
    internal fun launchVisible(request: Intent, token: Int) {
        if (!matches(token) || !canRecordHere()) { aborted(token); return }
        try {
            hide()
            captureReady = false
            h.postDelayed({
                if (matches(token) && !captureReady) {
                    VoiceJournal.add(this, request.getLongExtra("task", 0), true, CAPTURE, CARD_NOT_OPEN, 0)
                    aborted(token)
                    toast("系统未打开录音卡片")
                }
            }, 2200)
            startActivity(request.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION))
        } catch (_: RuntimeException) {
            aborted(token)
            toast("系统不允许打开录音卡片")
        }
    }

    fun captureStarted(token: Int) { if (matches(token)) captureReady = true }

    fun matches(token: Int) = busy && seq == token && Setup.prefs(this).getBoolean("bubble", true)

    private fun cancel() {
        waiting?.let { h.removeCallbacks(it) }
        waiting = null
        editorWait.clear()
        ++seq
        busy = false
        activeCard?.finish()
        release(origin)
        origin = null
        draftContent=null
        originalPackage = null
    }

    fun aborted(token: Int) {
        if (matches(token)) {
            cancel()
            schedule()
        }
    }

    @JvmName("deliver")
    internal fun deliver(token: Int, value: String, task: Long, timing: RunTiming) {
        if (timing.insert < 0) timing.insert = RunTiming.now()
        editorWait.clear()
        if (matches(token)) h.post { insert(token, value, 0, task, timing) }
        else finishInsert(timing, TARGET_CHANGED, 0)
    }

    private fun finishInsert(timing: RunTiming, reason: VoiceJournal.Reason, code: Int) {
        timing.stage(INSERT, reason, code, timing.insert)
        timing.finish(reason)
    }

    private fun insert(token: Int, value: String, attempt: Int, task: Long, timing: RunTiming, editorTry: Int = 0) {
        if (!matches(token)) {
            finishInsert(timing, TARGET_CHANGED, 0)
            return
        }
        if (locked()) {
            finishInsert(timing, TARGET_CHANGED, 0)
            cancel()
            schedule()
            return
        }
        if(originalPackage==null || Build.VERSION.SDK_INT<33) {
            timing.finish(COMPLETED)
            cancel()
            previewCard=createPreview(value,timing,false)
            schedule()
            return
        }
        val e = editor()
        val foreground = activeWindow()
        val sameWindow = foreground >= 0 && foreground == originalWindow
        val card = !sameWindow && ownWindow(foreground)
        val pkg = originalPackage
        if (pkg != null && BubbleRules.waitForWindow(originalWindow, foreground, card, attempt)) {
            awaitEditor(if(attempt<3)48 else 100) { tick -> insert(token, value, attempt + tick, task, timing, editorTry) }
            return
        }
        var n = if (sameWindow) focusedIn(foreground) else null
        val first = origin
        // A global focus lookup can lag the original view after closing the recording card.
        if (n == null && sameWindow && first != null) {
            try {
                if (first.refresh() && textNode(first) && first.windowId == foreground) n = AccessibilityNodeInfo.obtain(first)
            } catch (_: RuntimeException) {}
        }
        val sameNode = n != null && textNode(n) && first != null && first == n && n.windowId == originalWindow &&
            pkg != null && pkg == nodePackage(n)
        val changedDraft = sameNode && (if (originalEmpty) !empty(n) else draftLength >= 0 && (n?.text?.length != draftLength || !BubbleRules.unchanged(draftContent,n?.text)))
        val otherEditor = n != null && n.isFocused && n.isEditable && !sameNode && first != null
        if (first != null && editorTry in 3..14 && attempt < 40 && BubbleRules.canRefocus(e == null, sameWindow, true,
                otherEditor || privateNode(n), originalEmpty, focusRequested)) {
            focusRequested = true
            try {
                // Only restore focus on the same recorded node if it is still empty.
                if (first.refresh() && editableNode(first) && first.isFocusable && first.windowId == foreground &&
                    pkg != null && pkg == nodePackage(first) &&
                    (VoiceIme.accepts(first.inputType) || first.inputType == 0 && originalTextEditor) && empty(first) &&
                    BubbleRules.noNewSelection(selA, selB, first.textSelectionStart, first.textSelectionEnd) &&
                    first.actionList.contains(AccessibilityNodeInfo.AccessibilityAction.ACTION_FOCUS)) {
                    focusAccepted = first.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_FOCUS.id)
                    if (focusAccepted) {
                        release(n)
                        awaitEditor(150) { tick -> insert(token, value, attempt + tick, task, timing, editorTry + tick) }
                        return
                    }
                }
            } catch (_: RuntimeException) {}
        }
        val input = hook
        var sameEditor = e != null && input != null && originalSession >= 0 && !otherEditor && !changedDraft &&
            BubbleRules.target(supported(e, n), sameWindow, pkg, e.packageName, originalField, e.fieldId, first != null,
                sameNode, input.session == originalSession, selA, selB, input.a, input.b, input.compA)
        val allowedEditor = e == null || supported(e, n) && pkg != null && pkg == e.packageName
        val knownEditor = originalTextEditor && allowedEditor
        val action = sameNode && nodeAllowsEntry(n, knownEditor)
        var canSet = BubbleRules.emptyFieldFallback(sameNode, sameWindow, allowedEditor, action, originalEmpty,
            sameNode && n != null && empty(n) && BubbleRules.noNewSelection(selA, selB, n.textSelectionStart, n.textSelectionEnd) &&
                (input == null || BubbleRules.noNewSelection(selA, selB, input.a, input.b)), input != null && input.compA >= 0)
        // Only replace a freshly rechecked, still empty, original field.
        var sent = false
        var dispatched = false
        if (canSet && n != null) {
            try {
                val fresh = n.refresh() && empty(n) && nodeAllowsEntry(n, knownEditor) &&
                    BubbleRules.noNewSelection(selA, selB, n.textSelectionStart, n.textSelectionEnd)
                canSet = BubbleRules.directEntry(canSet, fresh, n.isFocused, pkg == nodePackage(n) &&
                    n.windowId == originalWindow && activeWindow() == originalWindow)
            } catch (_: RuntimeException) { canSet = false }
            if (!canSet) {
                release(n)
                n = null
                sameEditor = false
            }
        }
        val sameSession = input != null && input.session == originalSession
        val writeStart = RunTiming.now()
        val preferredConnection = if (Build.VERSION.SDK_INT>=33 && BubbleRules.prioritizeLongWeChatIme(pkg, value, sameEditor, sameSession, canSet, true))
            input?.currentInputConnection else null
        if (Build.VERSION.SDK_INT>=33 && preferredConnection != null) {
            // Once requested, do not try a second write even if commitText throws.
            dispatched = true
            try { preferredConnection.commitText(value, 1, null); sent = true }
            catch (_: RuntimeException) {}
        }
        if (!sent && !dispatched && canSet && n != null) {
            val args = Bundle()
            args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value)
            try {
                sent = n.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
                // A rejected accessibility action may still have updated the field on an OEM editor.
                if (!sent && (!n.refresh() || !empty(n) || !textNode(n) || n.windowId != activeWindow() ||
                        pkg != nodePackage(n))) dispatched = true
            } catch (_: RuntimeException) { dispatched = true }
        }
        val connection = if (Build.VERSION.SDK_INT>=33 && !sent && !dispatched && sameEditor && activeWindow() == originalWindow)
            input?.currentInputConnection else null
        if (Build.VERSION.SDK_INT>=33 && connection != null) {
            dispatched = true
            try { connection.commitText(value, 1, null); sent = true }
            catch (_: RuntimeException) {}
        }
        val conflict = changedDraft || otherEditor || privateNode(n) || (e != null && e.packageName != pkg)
        if (!sent && !dispatched && pkg != null && BubbleRules.waitForEditor(sameWindow, conflict, editorTry, attempt)) {
            release(n)
            awaitEditor(if(attempt<3)48 else 100) { tick -> insert(token, value, attempt + tick, task, timing, editorTry + tick) }
            return
        }
        if (sent || dispatched) {
            val end = RunTiming.now()
            VoiceJournal.add(this, task, true, RESTORE, COMPLETED, 0, maxOf(0L, writeStart - timing.insert))
            VoiceJournal.add(this, task, true, WRITE, if (sent) WRITE_REQUESTED else INPUT_REJECTED, 0, maxOf(0L, end - writeStart))
        }
        if (sent) {
            if (sameNode && n != null && pkg != null && (originalEmpty || draftLength >= 0 && selA >= 0 && selB >= 0)) {
                verifyInsert(AccessibilityNodeInfo.obtain(n), value, pkg, originalWindow, dispatched, timing)
            } else {
                finishInsert(timing, WRITE_REQUESTED, 0)
            }
        }
        release(n)
        if (!sent) finishInsert(timing, when {
            pkg == null -> TARGET_UNAVAILABLE
            !sameWindow && (foreground < 0 || card) -> WINDOW_PENDING
            dispatched || canSet -> INPUT_REJECTED
            else -> TARGET_CHANGED
        }, when {
            pkg == null -> 0
            !sameWindow -> if (foreground < 0) 11 else if (card) 12 else 1
            e == null -> if (first == null) 6 else if (focusAccepted) 7 else if (focusRequested) 8 else 2
            !supported(e, n) -> 3
            else -> 4
        })
        val retryNode = if (!sent && !dispatched && originalEmpty && first != null && ((sameWindow && !conflict) || foreground < 0 || card))
            AccessibilityNodeInfo.obtain(first) else null
        val windowAtStart = originalWindow
        cancel()
        schedule()
        if (!sent) {
            BubbleCapture.stash(value)
            showRecovery(value,timing)
            if (pkg != null && !dispatched && retryNode != null) {
                clearRetry()
                retryOrigin = retryNode
                retryWindow = windowAtStart
                retryText = value
                retryPackage = pkg
                retryTask = task
                retryUntil = SystemClock.uptimeMillis() + 120000
                h.postDelayed({
                    if (retryText === value && SystemClock.uptimeMillis() >= retryUntil) clearRetry()
                }, 120000)
                toast("未填入。请点回原输入框，再点悬浮球填入")
            } else {
                toast("未填入，草稿已暂存 2 分钟，可在豆豆语音复制")
            }
        }
    }

    private fun verifyInsert(field: AccessibilityNodeInfo, value: String, pkg: String, window: Int, viaIme: Boolean, timing: RunTiming,
                             pass: Int = 0, generation: Int = seq + 1, length: Int = draftLength,
                             start: Int = minOf(selA,selB), end: Int = maxOf(selA,selB)) {
        h.postDelayed({
            var confirmed = false
            var blank = false
            try {
                val fresh = !locked() && activeWindow() == window && field.refresh()
                val same = fresh && editableNode(field) && field.windowId == window && pkg == nodePackage(field)
                if (same) {
                    confirmed = if (length >= 0) !field.isShowingHintText && Flow.inserted(length,start,end,field.text,value)
                        else BubbleRules.confirmedEmptyInsert(fresh, same, field.isShowingHintText, field.text, value)
                    blank = textNode(field) && empty(field)
                    // Read only. A slow app can update its accessibility tree after commitText returns.
                    if (BubbleRules.verifyAgain(blank || length >= 0 && !confirmed, !busy && instance === this && seq == generation, pass)) {
                        verifyInsert(AccessibilityNodeInfo.obtain(field),value,pkg,window,viaIme,timing,pass+1,generation,length,start,end)
                        return@postDelayed
                    }
                }
            } catch (_: RuntimeException) {
            } finally { release(field) }
            finishInsert(timing, if (confirmed) WRITE_CONFIRMED else if (blank) WRITE_EMPTY else WRITE_REQUESTED, if (viaIme) 10 else 9)
            if ((blank || length >= 0 && !confirmed) && !busy && !locked() && instance === this && seq == generation) {
                BubbleCapture.stash(value)
                showRecovery(value,timing)
                toast(if (blank) "输入框仍为空，草稿已暂存，可在豆豆语音复制" else "未确认填入，请核对输入框，草稿已暂存")
            }
        }, if (pass == 0) 140L else 660L)
    }

    private fun clearRetry() {
        release(retryOrigin)
        retryOrigin = null
        retryWindow = -1
        retryText = null
        retryPackage = null
        retryTask = 0
        retryUntil = 0
    }

    private fun retryCurrent(n: AccessibilityNodeInfo?, e: EditorInfo?, window: Int) {
        if (locked() || privateNode(n)) {
            clearRetry()
            return
        }
        if (window != retryWindow || n == null || n != retryOrigin || !textNode(n) || !empty(n)) {
            clearRetry()
            toast("输入框已变化，草稿可在豆豆语音复制")
            return
        }
        val pkg = retryPackage ?: return
        val editorMatches = e != null && pkg == e.packageName && supported(e, n)
        val knownNode = n != null && textNode(n) && n.windowId == window && pkg == nodePackage(n)
        val nodeBlocked = n != null && textNode(n) && !knownNode
        val input = hook
        val retryConnection = if (editorMatches && !nodeBlocked && input != null && input.compA < 0) input.currentInputConnection else null
        val canCommit = retryConnection != null
        val canSet = knownNode && empty(n) && (e == null || editorMatches) && nodeAllowsEntry(n, editorMatches) &&
            (input == null || input.compA < 0)
        if (!BubbleRules.retryAtFocusedEditor(window >= 0, editorMatches, canCommit, canSet)) {
            VoiceJournal.add(this, retryTask, true, INSERT, TARGET_UNAVAILABLE, 5)
            toast("请先点聊天输入框，再点悬浮球")
            return
        }
        val value = retryText ?: return
        val task = retryTask
        clearRetry()
        var dispatched = false
        try {
            if (retryConnection != null) {
                retryConnection.commitText(value, 1, null)
                dispatched = true
            } else {
                val args = Bundle()
                args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value)
                dispatched = n != null && n.refresh() && n.windowId == activeWindow() && pkg == nodePackage(n) && empty(n) && nodeAllowsEntry(n,editorMatches) && n.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_TEXT.id, args)
            }
        } catch (_: RuntimeException) {}
        if (dispatched) {
            if (BubbleCapture.recovery === value) {
                // Keep the in-memory draft until the editor has actually accepted the retry.
                val field = AccessibilityNodeInfo.obtain(n)
                h.postDelayed({
                    try {
                        if (BubbleCapture.recovery === value && !locked() && activeWindow()==window &&
                            field.refresh() && editableNode(field) && field.windowId==window &&
                            pkg==nodePackage(field) && value.contentEquals(field.text ?: "")) {
                            BubbleCapture.recovery = null
                            Setup.statusChanged()
                            VoiceJournal.add(this,task,true,INSERT,WRITE_CONFIRMED,5)
                        } else VoiceJournal.add(this,task,true,INSERT,WRITE_REQUESTED,5)
                    } catch (_:RuntimeException) { VoiceJournal.add(this,task,true,INSERT,WRITE_REQUESTED,5) }
                    finally { release(field) }
                },500)
            }
        } else {
            VoiceJournal.add(this, task, true, INSERT, INPUT_REJECTED, 5)
            toast("应用未接收，草稿已暂存，可在豆豆语音复制")
        }
    }

    private fun toast(s: String) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show() }
}
