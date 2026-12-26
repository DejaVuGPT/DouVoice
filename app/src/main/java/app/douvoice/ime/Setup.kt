package app.douvoice.ime

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.*
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.net.Uri
import android.os.*
import android.provider.Settings
import android.text.*
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.view.accessibility.AccessibilityManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.*
import java.lang.ref.WeakReference
import java.net.URI

class Setup : Activity() {
    companion object {
        const val DS = "https://api.deepseek.com/chat/completions"
        const val OC = "https://opencode.ai/inference/go/openai/v1/chat/completions"
        const val WH = "https://api.openai.com/v1/audio/transcriptions"
        private const val ROW = "row"
        private var open = WeakReference<Setup>(null)
        @JvmStatic @Synchronized fun prefs(c: Context): SharedPreferences =
            c.getSharedPreferences("voice", Context.MODE_PRIVATE)
        @JvmStatic fun statusChanged() { open.get()?.sync() }
        @JvmStatic fun apiSummary(p: SharedPreferences): String =
            (if (p.getBoolean("cloud", false)) {
                if (Echo.URL == p.getString("asr", WH)) "千问实时转写" else "音频 API 转写"
            } else "本机离线转写") +
            (if (p.getBoolean("clean", false)) " · " + p.getString("model", "AI 润色") else " · 只输出原文")
        @JvmStatic fun asrSummary(p: SharedPreferences): String {
            if (!p.getBoolean("cloud", false)) return "本机离线 · 不上传音频"
            val model = p.getString("am", "whisper-1").orEmpty().ifBlank { "未填模型" }
            return (if (Echo.URL == p.getString("asr", WH)) "千问实时 · " else "音频 API · ") + model
        }
        @JvmStatic fun polishSummary(p: SharedPreferences): String =
            if (p.getBoolean("clean", false)) "已开启 · " + p.getString("model", "").orEmpty().ifBlank { "未选择模型" }
            else "已关闭 · 只输出原文"
        @JvmStatic fun glyph(p: SharedPreferences): Int =
            if (p.getBoolean("glyph", false)) R.drawable.microphone else R.drawable.glass
        @JvmStatic fun changedHost(a: String, b: String, saved: String, typed: String): Boolean {
            if (saved.isEmpty() || saved != typed) return false
            return try { !URI(a).host.equals(URI(b).host, ignoreCase = true) || URI(a).host == null }
                   catch (_: Exception) { true }
        }
        @JvmStatic fun bubbleDiameter(p: SharedPreferences): Int =
            BubbleRules.diameter(p.getInt(BubbleRules.DIAMETER_KEY, 0), p.getInt(BubbleRules.LEGACY_SIZE_KEY, 1))
    }

    /** Navigation / picker row: title, secondary summary, trailing chevron or ↗. */
    private inner class Row(val view: LinearLayout, val title: TextView, val summary: TextView, val chevron: ImageView?) {
        fun note(s: String) { summary.text = s; summary.visibility = if (s.isEmpty()) View.GONE else View.VISIBLE }
        var enabled: Boolean
            get() = view.isEnabled
            set(v) { view.isEnabled = v; view.alpha = if (v) 1f else 0.45f }
    }

    private enum class Trail { CHEVRON, LINK, NONE }

    private lateinit var base: LinearLayout
    private lateinit var box: LinearLayout
    private lateinit var footer: LinearLayout
    private var live: TextView? = null
    private var summary: TextView? = null
    private var lastPolish: TextView? = null
    private var draft: Row? = null
    private var permissions: Row? = null
    private var warning: View? = null
    private var warningRow: Row? = null
    private var asrRow: Row? = null
    private var languageRow: Row? = null
    private var polishRow: Row? = null
    private var termsRow: Row? = null
    private var micRow: Row? = null

    private fun micGranted() = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    /** True when dictation cannot work until the user grants something. */
    private fun needsAction(): Boolean =
        if (Build.VERSION.SDK_INT >= 33) prefs(this).getBoolean("bubble", true) && (Bubble.instance == null || !micGranted())
        else !micGranted()

    private var book:BookHome?=null
    private var learningPanel:LearningPanel?=null
    private fun sync() {
        if(book!=null)return
        val p = prefs(this)
        val problem = needsAction()
        permissions?.note(when {
            problem -> "需处理 · " + (if (Build.VERSION.SDK_INT >= 33) state() else "还需允许麦克风")
            Build.VERSION.SDK_INT < 33 -> "✓ 麦克风已授权 · 键盘设置"
            else -> "✓ 麦克风与无障碍已开启"
        })
        warning?.visibility = if (problem) View.VISIBLE else View.GONE
        warningRow?.note(if (Build.VERSION.SDK_INT >= 33) state() else "还需允许麦克风")
        draft?.view?.visibility = if (BubbleCapture.recovery == null) View.GONE else View.VISIBLE
        lastPolish?.text = if (PolishResult.last.isEmpty()) "尚未测试润色" else "最近一次：" + PolishResult.last
        live?.text = state()
        micRow?.note(if (micGranted()) "✓ 已授权" else "未授权 · 点此允许")
        summary?.text = apiSummary(p)
        asrRow?.note(asrSummary(p))
        polishRow?.note(polishSummary(p))
        languageRow?.note(languageLabel(p))
        termsRow?.note(terms(p).size.let { if (it == 0) "还没有纠错词条" else "$it 条纠错" })
    }

    private fun dp(n: Int) = Math.round(n * resources.displayMetrics.density)

    private fun state(): String {
        if (Build.VERSION.SDK_INT < 33) return "悬浮球需要 Android 13 以上；仍可用语音键盘"
        if (Bubble.instance != null) {
            if (!micGranted()) return "无障碍已连接 · 还需允许麦克风"
            return "麦克风与无障碍权限已开启"
        }
        val manager = getSystemService(AccessibilityManager::class.java)
        for (info in manager.getEnabledAccessibilityServiceList(android.accessibilityservice.AccessibilityServiceInfo.FEEDBACK_ALL_MASK)) {
            val service = info.resolveInfo?.serviceInfo
            if (service?.packageName == packageName && service.name == Bubble::class.java.name)
                return "系统已开启，服务还没连接；可关开一次系统开关"
        }
        return "系统无障碍未开启"
    }

    public override fun onResume() { super.onResume(); open = WeakReference(this); book?.resume(); learningPanel?.resume(); sync() }
    public override fun onPause() { book?.pause(); learningPanel?.pause(); if (open.get() === this) open.clear(); super.onPause() }
    override fun onRequestPermissionsResult(request: Int, names: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(request, names, results); sync()
        if(request==78){
            if(micGranted())book?.dictate() else toast("语音备忘需要麦克风权限，可在设置中开启")
        }
    }

    // ---------- building blocks (all colors from Palette) ----------

    private fun vertical() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

    private fun label(s: String, size: Int, strong: Boolean) = TextView(this).apply {
        text = s; textSize = size.toFloat()
        setTextColor(if (strong) Palette.INK else Palette.SECONDARY)
        if (strong) setTypeface(null, Typeface.BOLD)
        setLineSpacing(dp(2).toFloat(), 1f); setPadding(0, dp(4), 0, dp(6))
        box.addView(this)
    }

    private fun title(s: String) = label(s, Palette.SECTION_TITLE_SP, true).apply {
        isAccessibilityHeading = true
        setTextColor(Palette.PRIMARY)
    }
    private fun caption(s: String) = label(s, Palette.CAPTION_SP, false)

    private val frost by lazy { Frost(this) }
    private fun backdrop()=frost.backdrop()

    private fun glass(radius: Int = 24) =
        GradientDrawable(GradientDrawable.Orientation.TL_BR,
            intArrayOf(0xecffffff.toInt(), 0x99ffffff.toInt(), 0xcaffffff.toInt())).apply {
            cornerRadius = dp(radius).toFloat()
            setStroke(dp(1), 0xeaffffff.toInt())
        }

    private fun rounded(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color); cornerRadius = dp(radius).toFloat()
    }

    private fun ripple(content: GradientDrawable?) =
        RippleDrawable(ColorStateList.valueOf(Palette.RIPPLE), content, rounded(Color.WHITE, Palette.RADIUS_SMALL))

    /** Action button. primary = filled; otherwise tonal. No chevron: navigation uses [row]. */
    private fun button(title: String, primary: Boolean = false, run: () -> Unit) = Button(this).apply {
        text = title; isAllCaps = false; textSize = Palette.BODY_SP.toFloat(); minHeight = dp(Palette.MIN_TOUCH)
        minimumHeight = dp(Palette.MIN_TOUCH)
        stateListAnimator = null; gravity = Gravity.CENTER
        val color = if (primary) Palette.ON_PRIMARY else Palette.PRIMARY
        setTextColor(ColorStateList(arrayOf(intArrayOf(-android.R.attr.state_enabled), intArrayOf()),
            intArrayOf(if (primary) Palette.ON_PRIMARY else Palette.SECONDARY, color)))
        if (primary) setTypeface(null, Typeface.BOLD)
        setPadding(dp(12), dp(4), dp(12), dp(4))
        background = ripple(rounded(if (primary) Palette.PRIMARY else Palette.PRIMARY_TONAL, Palette.RADIUS_SMALL))
        box.addView(this, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8); bottomMargin = dp(4) })
        setOnClickListener { run() }
    }

    private fun row(title: String, summary: String?, trail: Trail = Trail.CHEVRON, run: () -> Unit): Row {
        if (box.childCount > 0 && box.getChildAt(box.childCount - 1).tag == ROW) {
            box.addView(View(this).apply { setBackgroundColor(Palette.OUTLINE) },
                LinearLayout.LayoutParams(-1, maxOf(1, dp(1) / 2)))
        }
        val line = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL; minimumHeight = dp(56); tag = ROW
            setPadding(dp(4), dp(8), dp(4), dp(8)); background = ripple(null)
            isClickable = true; isFocusable = true
        }
        val texts = vertical()
        val head = TextView(this).apply { text = title; textSize = Palette.BODY_SP.toFloat(); setTextColor(Palette.INK) }
        val sub = TextView(this).apply {
            textSize = Palette.CAPTION_SP.toFloat(); setTextColor(Palette.SECONDARY); setPadding(0, dp(2), 0, 0)
        }
        texts.addView(head); texts.addView(sub)
        line.addView(texts, LinearLayout.LayoutParams(0, -2, 1f))
        var chevron: ImageView? = null
        when (trail) {
            Trail.CHEVRON -> {
                chevron = ImageView(this).apply {
                    setImageResource(R.drawable.arrow); imageTintList = ColorStateList.valueOf(Palette.SECONDARY)
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                }
                line.addView(chevron, LinearLayout.LayoutParams(dp(20), dp(20)).apply { marginStart = dp(8) })
            }
            Trail.LINK -> line.addView(TextView(this).apply {
                text = "↗"; textSize = 18f; setTextColor(Palette.PRIMARY)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }, LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(8) })
            Trail.NONE -> {}
        }
        line.setOnClickListener { run() }
        box.addView(line, LinearLayout.LayoutParams(-1, -2))
        return Row(line, head, sub, chevron).apply { note(summary.orEmpty()) }
    }

    /** Collapsed "高级" style section inside the current card. Returns its content container. */
    private fun collapsible(title: String, hint: String): LinearLayout {
        val content = vertical().apply { visibility = View.GONE }
        lateinit var r: Row
        r = row(title, hint) {
            val open = content.visibility != View.VISIBLE
            content.visibility = if (open) View.VISIBLE else View.GONE
            r.chevron?.rotation = if (open) 90f else 0f
        }
        box.addView(content)
        return content
    }

    private fun banner() {
        card()
        box.background = rounded(Palette.INK, Palette.RADIUS_CARD)
        box.setPadding(dp(20), dp(18), dp(20), dp(16))
        val row = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        box.addView(row)
        val mark = ImageView(this).apply {
            setImageResource(R.drawable.mark); background = rounded(Palette.RECORDING_SURFACE, 16)
        }
        row.addView(mark, LinearLayout.LayoutParams(dp(52), dp(52)))
        val title = vertical().apply { setPadding(dp(14), 0, 0, 0) }
        row.addView(title, LinearLayout.LayoutParams(0, -2, 1f))
        title.addView(TextView(this).apply {
            text = "豆豆语音"; textSize = Palette.PAGE_TITLE_SP.toFloat(); setTypeface(null, Typeface.BOLD)
            setTextColor(Palette.ON_PRIMARY); isAccessibilityHeading = true
        })
        title.addView(TextView(this).apply {
            text = VersionLabel.format(BuildConfig.VERSION_NAME, BuildConfig.FLAVOR)
            textSize = Palette.CAPTION_SP.toFloat(); setTextColor(Palette.ON_INK_MUTED); setPadding(0, dp(2), 0, 0)
        })
        summary = label(apiSummary(prefs(this)), 14, false).apply {
            setTextColor(Palette.RECORDING_ACCENT); setPadding(0, dp(14), 0, 0)
        }
        lastPolish = label("尚未测试润色", Palette.CAPTION_SP, false).apply { setTextColor(Palette.ON_INK_MUTED) }
    }

    private fun card() {
        box = vertical()
        box.background = glass()
        box.clipToOutline=true
        box.elevation = dp(2).toFloat()
        box.outlineSpotShadowColor = Palette.PRIMARY
        box.setPadding(dp(Palette.CARD_PADDING), dp(12), dp(Palette.CARD_PADDING), dp(12))
        base.addView(box, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(Palette.ROW_GAP) })
    }

    private fun toggle(title: String, on: Boolean, attach: Boolean = true) = Switch(this).apply {
        text = title; setTextColor(Palette.INK); textSize = Palette.BODY_SP.toFloat(); isChecked = on
        minHeight = dp(Palette.MIN_TOUCH); switchPadding = dp(12)
        val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
        thumbTintList = ColorStateList(states, intArrayOf(Palette.PRIMARY, Palette.SURFACE))
        trackTintList = ColorStateList(states, intArrayOf(Palette.PRIMARY_TRACK, Palette.OUTLINE))
        if (attach) box.addView(this)
    }

    private fun radio(group: RadioGroup, id: Int, title: String) = RadioButton(this).apply {
        this.id = id; text = title; textSize = Palette.BODY_SP.toFloat(); setTextColor(Palette.INK)
        minHeight = dp(Palette.MIN_TOUCH)
        buttonTintList = ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
            intArrayOf(Palette.PRIMARY, Palette.SECONDARY))
        group.addView(this)
    }

    private fun field(title: String, value: String?, secret: Boolean, multi: Boolean): EditText {
        caption(title)
        return EditText(this).apply {
            setText(value); setSingleLine(!multi); textSize = 15f
            if (secret) {
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
                imeOptions = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
            } else if ("URL" in title) inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            background = rounded(Palette.BACKGROUND, Palette.RADIUS_SMALL).apply { setStroke(dp(1), Palette.OUTLINE) }
            setTextColor(Palette.INK); setHintTextColor(Palette.SECONDARY)
            setPadding(dp(12), dp(12), dp(12), dp(12)); minHeight = dp(Palette.MIN_TOUCH)
            if (multi) minLines = 2
            isSaveEnabled = false; box.addView(this)
        }
    }

    private fun toast(v: String) = Toast.makeText(this, v, Toast.LENGTH_SHORT).show()
    private fun value(e: EditText) = e.text.toString().trim { it <= ' ' }

    private fun clip() {
        val d = BubbleCapture.recovery ?: run { toast("暂无待复制草稿"); return }
        if(copyVoice(this,d)) {
            BubbleCapture.recovery = null
            sync()
        }
    }

    /** Pinned bottom bar for pages with a save action. */
    private fun pinned(build: () -> Unit) {
        val parent = box
        box = footer; footer.visibility = View.VISIBLE
        build()
        box = parent
    }

    override fun onSaveInstanceState(out:Bundle) {
        book?.remember(out)
        super.onSaveInstanceState(out)
    }
    public override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val p = prefs(this)
        val root = vertical().apply { background = backdrop() }
        val sc = ScrollView(this).apply { isFillViewport = true }
        base = vertical().apply {
            setPadding(dp(16), dp(12), dp(16), dp(12))
            isFocusableInTouchMode = true
        }
        sc.addView(base)
        root.addView(sc, LinearLayout.LayoutParams(-1, 0, 1f))
        footer = vertical().apply {
            visibility = View.GONE
            setPadding(dp(16), 0, dp(16), dp(8))
        }
        root.addView(footer, LinearLayout.LayoutParams(-1, -2))
        setContentView(root); base.requestFocus()
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        if (Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false)
            root.setOnApplyWindowInsetsListener { _, i ->
                val bars = i.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                val ime = i.getInsets(WindowInsets.Type.ime())
                root.setPadding(bars.left, bars.top, bars.right, maxOf(bars.bottom, ime.bottom))
                i
            }
            root.requestApplyInsets()
        }
        box = base
        val panel=intent.getStringExtra("panel")
        if(panel==null || panel=="plans" || panel=="kept" || panel=="records"){
            root.removeAllViews()
            book=BookHome(this,when(panel){"plans"->1;"kept"->2;"records"->3;else->0}).also { it.mount(root);it.restore(b) }
            return
        }
        when (panel) {
            "storage" -> {header("数据与存储");storagePanel();return}
            "about" -> { header("关于豆豆语音"); aboutPage(); return }
            "learning" -> {window.addFlags(WindowManager.LayoutParams.FLAG_SECURE);header("AI 术语学习");learningPanel=LearningPanel(this,base).also{it.mount()};return}
            "asr" -> {
                window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                header("语音转写"); asrPanel(p); return
            }
            "polish" -> {
                window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                header("AI 润色"); polishPanel(p); return
            }
            "terms" -> { header("专用词库"); termsPanel(p); return }
            "bubble" -> { header("悬浮球外观与手势"); bubblePanel(p); return }
            "diagnostics" -> { header("故障记录"); diagnostics(); return }
            "check" -> { header("权限"); checkPanel(); return }
            // "api" (legacy, e.g. from a dictation error dialog) lands on the main page,
            // where 语音转写 and AI 润色 are one tap away.
        }
        mainPage(p)
    }

    private fun mainPage(p: SharedPreferences) {
        header("设置")
        // Permission problems surface here instead of needing to dig.
        card()
        box.background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
            intArrayOf(0xffffefd1.toInt(), 0xe6fffaf0.toInt())).apply {
            cornerRadius = dp(24).toFloat(); setStroke(dp(1), Color.WHITE)
        }
        warning = box
        warningRow = row("需要处理权限", state()) { openPanel("check") }.apply { title.setTypeface(null, Typeface.BOLD) }
        warning?.visibility = if (needsAction()) View.VISIBLE else View.GONE

        card(); title("输入与翻译")
        if (Build.VERSION.SDK_INT >= 33) {
            toggle("语音悬浮球", p.getBoolean("bubble", true)).setOnCheckedChangeListener { _, on ->
                p.edit().putBoolean("bubble", on).apply()
                if (on && Bubble.instance == null) { toast("请开启系统无障碍"); openPanel("check") }
                else sync()
            }
            caption("单击开始中文听写，长按操作可在「外观与手势」中设置。")
            if (ScreenTextBridge.available()) {
                toggle("双击截屏取字", p.getBoolean("doubleTapOcr", true)).setOnCheckedChangeListener { _, on ->
                    p.edit().putBoolean("doubleTapOcr", on).apply()
                }
                caption("关闭后单击直接听写，无需等待第二次点击。")
            }
        } else caption("此系统可使用豆豆语音键盘，请在「权限」中启用。")
        languageRow = row("输出语言与英文朗读", languageLabel(p)) { chooseLanguage(p) }
        draft = row("复制未填入的草稿", "上次听写没有填入，可复制到剪贴板", Trail.NONE, ::clip).apply {
            view.visibility = if (BubbleCapture.recovery == null) View.GONE else View.VISIBLE
        }

        if(Build.VERSION.SDK_INT>=33){
            card();title("外观与手势")
            row("悬浮球与长按功能","大小、透明度、位置与滑动手势"){openPanel("bubble")}
        }
        card();title("AI 服务与模型")
        asrRow = row("语音转写", asrSummary(p)) { openPanel("asr") }
        polishRow = row("AI 润色", polishSummary(p)) { openPanel("polish") }
        card();title("词库与学习")
        termsRow = row("专用词库", "") { openPanel("terms") }
        row("AI 术语学习","专业术语、语境纠错与启用管理") { openPanel("learning") }

        card();title("数据与存储")
        row("备份与恢复","备忘录、个人词库和普通记录保留数量"){openPanel("storage")}
        card();title("权限与诊断")
        permissions = row("权限与备用键盘", "") { openPanel("check") }
        row("故障记录", "最近 1000 条事件，只存本机，可导出") { openPanel("diagnostics") }
        card(); title("版本与关于")
        row("关于豆豆语音","开源项目 · @DejaVuGPT"){openPanel("about")}
        updateRows()
        label("推荐链接", Palette.CAPTION_SP, true).apply { setPadding(0, dp(14), 0, dp(2)) }
        invitationRows()
        val nav=LinearLayout(this).apply {gravity=Gravity.CENTER; background=glass(28);clipToOutline=true}
        for((name,action) in listOf<Pair<String,()->Unit>>("首页" to {
            if(intent.getBooleanExtra("fromRecords",false))setResult(RESULT_OK,Intent().putExtra("home",true))
            finish()
        },"记录" to {
            if(!intent.getBooleanExtra("fromRecords",false))startActivity(Intent(this,Setup::class.java).putExtra("panel","records"))
            finish()
        })){
            nav.addView(TextView(this).apply {
                text=name;gravity=Gravity.CENTER;minHeight=dp(48);textSize=14f
                setTextColor(if(name=="设置")Palette.PRIMARY else Palette.SECONDARY)
                if(name=="设置"){setTypeface(null,Typeface.BOLD);isSelected=true}
                else {background=ripple(null);setOnClickListener{action()}}
            },LinearLayout.LayoutParams(0,dp(56),1f))
        }
        footer.visibility=View.VISIBLE;footer.addView(nav)
        sync()
    }

    private fun openInvitation(url: String) {
        val link = Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE)
        try { startActivity(link) } catch (_: android.content.ActivityNotFoundException) { toast("找不到可打开链接的浏览器") }
    }

    private fun languageLabel(p: SharedPreferences) =
        Translate.label(p.getBoolean("clean", false), p.getBoolean(Translate.PREF, false))

    private fun chooseLanguage(p: SharedPreferences) {
        val labels = arrayOf("中文", "中转英")
        val read = toggle("翻译完成自动朗读",p.getBoolean(Translate.READ,true),false)
        read.setOnCheckedChangeListener { _, on -> p.edit().putBoolean(Translate.READ,on).apply() }
        val speed=TextView(this).apply { setTextColor(Palette.INK);textSize=15f }
        fun rate(percent:Int){speed.text="朗读语速  "+Translate.rate(percent)+"×"}
        val slider=SeekBar(this).apply {
            max=7;progress=(p.getInt(Translate.SPEED,100)-70)/10;minimumHeight=dp(44)
            contentDescription="朗读语速";rate(70+progress*10)
            setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener{
                override fun onProgressChanged(bar:SeekBar,value:Int,fromUser:Boolean){
                    rate(70+value*10)
                    if(fromUser)p.edit().putInt(Translate.SPEED,70+value*10).apply()
                }
                override fun onStartTrackingTouch(bar:SeekBar){}
                override fun onStopTrackingTouch(bar:SeekBar){}
            })
        }
        val sample=TextView(this).apply {
            text="▶  英文语音试听";minimumHeight=dp(48);gravity=Gravity.CENTER_VERTICAL
            setTextColor(Palette.PRIMARY);textSize=16f
            setOnClickListener { EnglishSpeech.play(this@Setup,"Hello! This is a preview of your English voice.") }
        }
        val options=vertical().apply {setPadding(dp(18),dp(12),dp(18),dp(6))}
        val dialog=AlertDialog.Builder(this).setTitle("输出语言")
            .setView(ScrollView(this).apply{addView(options)}).setNegativeButton("完成",null).create()
        val selected=labels.indexOf(languageLabel(p))
        val tabs=LinearLayout(this).apply{background=frost.surface();clipToOutline=true;setPadding(dp(4),dp(4),dp(4),dp(4))}
        options.addView(tabs)
        labels.forEachIndexed{index,value->
            val tab=TextView(this).apply{
                text=if(index==0)value else "中文转英文"
                frost.style(this,index==selected);isSelected=index==selected
                if(!isSelected){clipToOutline=false;background=frost.press(radius=18)}
            }
            tabs.addView(tab,LinearLayout.LayoutParams(0,-2,1f))
            tab.setOnClickListener{
                dialog.dismiss()
                if (index == 1 && (!p.getBoolean("clean", false) ||
                        !Net.valid(p.getString("url", DS).orEmpty()) ||
                        p.getString("key","").isNullOrBlank() || p.getString("model","").isNullOrBlank())) {
                    AlertDialog.Builder(this).setTitle("设置中转英")
                        .setMessage("中转英会把转写文字发送给所选 AI 模型。配置并保存后，输出语言将切换为中转英。")
                        .setPositiveButton("去设置") { _, _ ->
                            startActivity(Intent(this, Setup::class.java).putExtra("panel","polish").putExtra("enableEnglish",true))
                        }.setNegativeButton("取消", null).show()
                } else {
                    p.edit().putBoolean(Translate.PREF, index == 1).apply()
                    sync()
                }
            }
        }
        options.addView(TextView(this).apply{
            text="备用键盘按所选语言输出。语音备忘使用中文。"
            textSize=13f;setTextColor(Palette.SECONDARY);setPadding(dp(4),dp(10),dp(4),dp(18))
        })
        options.addView(vertical().apply{
            background=glass(20);setPadding(dp(14),dp(6),dp(14),dp(12))
            addView(read);addView(speed);addView(slider)
            frost.style(sample);addView(sample)
        })
        frost.dialog(dialog)
    }

    private fun invitationRows() {
        row("GrokBot", "打开邀请链接", Trail.LINK) { openInvitation("https://t.co/4sa9wf1W3D") }
        row("Hark Pro", "打开邀请链接", Trail.LINK) { openInvitation("https://hark.com/r/U2RK3K") }
        caption("以上为邀请链接，与语音输入功能无关。")
    }

    private fun aboutPage() {
        val repo="https://github.com/DejaVuGPT/DouVoice"
        card()
        box.addView(ImageView(this).apply { setImageResource(R.mipmap.launcher) },
            LinearLayout.LayoutParams(dp(84),dp(84)).apply{gravity=Gravity.CENTER_HORIZONTAL})
        label("豆豆语音",22,true).apply { gravity=Gravity.CENTER }
        caption("开源语音输入与备忘录  ·  "+VersionLabel.format(BuildConfig.VERSION_NAME,BuildConfig.FLAVOR)).apply { gravity=Gravity.CENTER }
        card(); title("开发者")
        row("parajo.dev","访问开发者网站",Trail.LINK){openInvitation("https://parajo.dev/")}
        row("@DejaVuGPT","在 X 上查看作者动态",Trail.LINK){openInvitation("https://x.com/DejaVuGPT")}
        card(); title("邀请链接")
        invitationRows()
        card(); title("开源项目")
        row("GitHub 源码","DejaVuGPT / DouVoice",Trail.LINK){openInvitation(repo)}
        row("问题反馈","提交建议或报告故障",Trail.LINK){openInvitation("$repo/issues")}
        row("Apache License 2.0","查看项目许可证",Trail.LINK){openInvitation("$repo/blob/HEAD/LICENSE")}
        row("第三方致谢","Echo 等开源项目与许可声明",Trail.LINK){openInvitation("$repo/blob/HEAD/THIRD_PARTY_NOTICES.md")}
        card(); title("版本");updateRows()
    }

    private fun updateRows() {
        val version = BuildConfig.VERSION_NAME
        val plus = BuildConfig.FLAVOR.startsWith("ocr")
        var checking = false
        lateinit var check: Row
        check = row("版本更新", "当前 $version · 点此手动查询，不自动下载", Trail.NONE) {
            if (checking) return@row
            checking = true
            check.note("正在检查…")
            Thread({
                val result = runCatching { ReleaseUpdates.check(version, plus) }
                runOnUiThread {
                    checking = false
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    check.note(result.fold({ found ->
                        if (found == null) "没有发现更新版本（$version）。" else "发现新版本 $found，可打开 GitHub Releases 选择安装包。"
                    }, { "暂时无法连接 GitHub，或已达到请求上限。请稍后重试。" }))
                }
            }, "release-check").start()
        }
        row("GitHub Releases", "查看所有版本与安装包", Trail.LINK) {
            val uri = Uri.parse(ReleaseUpdates.PAGE)
            try { startActivity(Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE)) }
            catch (_: ActivityNotFoundException) { toast("找不到可打开链接的浏览器") }
        }
    }

    private fun header(title: String) {
        val bar = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        bar.addView(TextView(this).apply {
            text = "‹"; textSize = 30f; setTextColor(Palette.INK); gravity = Gravity.CENTER
            contentDescription = "返回"; background = frost.press(glass(24)); isClickable = true
            setOnClickListener { finish() }
        }, LinearLayout.LayoutParams(dp(Palette.MIN_TOUCH), dp(Palette.MIN_TOUCH)))
        bar.addView(TextView(this).apply {
            text = title; textSize = Palette.PAGE_TITLE_SP.toFloat(); setTextColor(Palette.INK)
            setTypeface(null, Typeface.BOLD); isAccessibilityHeading = true; setPadding(dp(12), 0, 0, 0)
        })
        base.addView(bar, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) })
    }

    private fun openPanel(panel: String) = startActivity(Intent(this, Setup::class.java).putExtra("panel", panel))

    private fun bubblePanel(p: SharedPreferences) {
        card(); title("玻璃悬浮球")
        val holder = FrameLayout(this).apply { background = rounded(Palette.RECORDING_SURFACE, 16) }
        box.addView(holder, LinearLayout.LayoutParams(-1, dp(94)))
        val sample = ImageView(this).apply { setImageResource(glyph(p)); scaleType = ImageView.ScaleType.FIT_CENTER }
        val diameter = bubbleDiameter(p)
        val size = dp(diameter)
        holder.addView(sample, FrameLayout.LayoutParams(size, size, Gravity.CENTER))
        label("悬浮球大小", 14, true)
        val sizeBar = SeekBar(this).apply {
            max = BubbleRules.MAX_DIAMETER - BubbleRules.MIN_DIAMETER
            progress = diameter - BubbleRules.MIN_DIAMETER; minimumHeight = dp(48)
            contentDescription = "悬浮球大小"; tint(this); box.addView(this)
        }
        sizeBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            private var dragging = false
            private fun save(value: Int) {
                val next = BubbleRules.MIN_DIAMETER + value
                if (next != bubbleDiameter(p)) p.edit().putInt(BubbleRules.DIAMETER_KEY, next).apply()
            }
            override fun onProgressChanged(bar: SeekBar, value: Int, user: Boolean) {
                val px = dp(BubbleRules.MIN_DIAMETER + value)
                sample.layoutParams = FrameLayout.LayoutParams(px, px, Gravity.CENTER)
                if (user && !dragging) save(value)
            }
            override fun onStartTrackingTouch(bar: SeekBar) { dragging = true }
            override fun onStopTrackingTouch(bar: SeekBar) { dragging = false; save(bar.progress) }
        })
        toggle("使用麦克风图标", p.getBoolean("glyph", false)).setOnCheckedChangeListener { _, on ->
            p.edit().putBoolean("glyph", on).apply(); sample.setImageResource(glyph(p))
        }
        val level = p.getInt("transparency", 45)
        val caption = label("透明度 $level% · 按住时自动变清晰", 14, false)
        sample.imageAlpha = Math.round(255 * BubbleRules.alpha(level))
        val bar = SeekBar(this).apply {
            max = 80; progress = level; minimumHeight = dp(48)
            contentDescription = "悬浮球透明度"; tint(this); box.addView(this)
        }
        bar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(b: SeekBar, value: Int, user: Boolean) {
                caption.text = "透明度 $value% · 按住时自动变清晰"
                sample.imageAlpha = Math.round(255 * BubbleRules.alpha(value))
                if (user) p.edit().putInt("transparency", value).apply()
            }
            override fun onStartTrackingTouch(b: SeekBar) {}
            override fun onStopTrackingTouch(b: SeekBar) {}
        })
        card(); title("显示位置")
        toggle("常驻前台", p.getBoolean("pin", true)).setOnCheckedChangeListener { _, on -> p.edit().putBoolean("pin", on).apply() }
        caption("关闭时只在普通文字框旁显示。密码框会隐藏。")
        val parent = box
        box = LinearLayout(this); parent.addView(box)
        val left = button("靠左") { p.edit().putBoolean("left", true).remove("horizontal").apply(); toast("已靠左") }
        val right = button("靠右") { p.edit().putBoolean("left", false).remove("horizontal").apply(); toast("已靠右") }
        for (btn in arrayOf(left, right)) {
            btn.layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(dp(3), dp(8), dp(3), dp(4)) }
        }
        box = parent
        button("恢复默认位置") { p.edit().remove("horizontal").remove("left").remove("height").apply(); toast("已恢复默认位置") }
        card(); title("长按 2 秒")
        toggle("中译英",p.getBoolean(HoldActions.TRANSLATE,true)).setOnCheckedChangeListener { _,on -> p.edit().putBoolean(HoldActions.TRANSLATE,on).apply() }
        toggle("本地录音",p.getBoolean(HoldActions.RECORD,true)).setOnCheckedChangeListener { _,on -> p.edit().putBoolean(HoldActions.RECORD,on).apply() }
        caption("两个开启：长按后左滑中译英、右滑录音；只开启一个：长按后松手直接进入；全部关闭：停用长按。未满 2 秒可拖动悬浮球。")
        card(); title("触控灵敏度")
        caption("上下左右自由拖动，松手即保存位置。手指容易晃动时选防误触。")
        val group = RadioGroup(this)
        box.addView(group)
        arrayOf("灵敏", "标准", "防误触").forEachIndexed { i, name -> radio(group, 100 + i, name) }
        group.check(100 + p.getInt("touch", 1))
        group.setOnCheckedChangeListener { _, id -> p.edit().putInt("touch", id - 100).apply() }
    }

    private fun tint(bar: SeekBar) {
        bar.progressTintList = ColorStateList.valueOf(Palette.PRIMARY)
        bar.thumbTintList = ColorStateList.valueOf(Palette.PRIMARY)
        bar.progressBackgroundTintList = ColorStateList.valueOf(Palette.OUTLINE)
    }

    fun preview() {
        val bubble = Bubble.instance ?: run { toast("先开启系统无障碍"); return }
        bubble.preview()
    }

    private fun checkPanel() {
        card(); title("当前状态")
        live = caption(state())
        if (Build.VERSION.SDK_INT >= 33)
            row("系统无障碍", "在系统设置中开启「豆豆语音悬浮球」") { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        micRow = row("麦克风", if (micGranted()) "✓ 已授权" else "未授权 · 点此允许") {
            if (!micGranted()) requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 4)
            else toast("麦克风已授权")
        }
        if (Build.VERSION.SDK_INT >= 33) {
            caption("保留常用键盘，只需允许麦克风并在无障碍中开启豆豆语音悬浮球。")
            return
        }
        card(); title("备用语音键盘")
        caption("请先在系统设置启用豆豆语音键盘，再选择它进行听写。")
        row("系统键盘设置", "启用豆豆语音键盘") { startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)) }
        row("切换键盘", "选择当前使用的输入法", Trail.NONE) { getSystemService(InputMethodManager::class.java).showInputMethodPicker() }
    }

    private var backupStatus:TextView?=null
    private val backupListener=SharedPreferences.OnSharedPreferenceChangeListener{_,_->refreshBackup()}
    private fun refreshBackup(){
        val p=LocalBackup.prefs(this)
        val time=p.getLong("time",0)
        backupStatus?.text=(if(p.getBoolean("failed",false))"上次备份失败，请检查空间后重试。\n" else "")+
            (if(LocalBackup.enabled(this) && !p.getBoolean("scheduled",false))"每日任务未启动，仍会在内容变化后备份。\n" else "")+
            if(time==0L)"尚未备份" else "上次备份  "+LocalBackup.format(time)+"\n"+
                p.getInt("notes",0)+" 条记录 · "+p.getInt("words",0)+" 条词库内容\n"+p.getString("name","")
    }
    override fun onDestroy(){
        if(backupStatus!=null)LocalBackup.prefs(this).unregisterOnSharedPreferenceChangeListener(backupListener)
        super.onDestroy()
    }
    private fun storagePanel(){
        card();title("本地备份")
        caption("备份长期保留的文字、待办、个人词表、手动纠错和已确认的学习规则。不含普通临时记录、录音和 API 配置。")
        if(Build.VERSION.SDK_INT>=29){
            val p=LocalBackup.prefs(this)
            caption("下载 / DouVoice  ·  卸载后保留\n文件未加密，请勿分享给他人。")
            toggle("自动备份",LocalBackup.enabled(this)).setOnCheckedChangeListener{_,on->
                p.edit().putBoolean("auto",on).apply()
                LocalBackup.schedule(this)
                if(on)backupNow() else toast("已暂停自动备份，已有文件保留")
            }
            caption("更改后自动保存，每天定期检查。自动备份保留 30 天，手动备份不自动清理。")
            backupStatus=caption("").apply{setTextIsSelectable(true)}
            p.registerOnSharedPreferenceChangeListener(backupListener);refreshBackup()
            button("立即备份",true){backupNow()}
        }else{
            caption("本机需手动选择保存位置。备份未加密，请妥善保管。")
            button("保存备份文件",true){exportFile(793,LocalBackup.fileName(),"application/octet-stream")}
        }
        card();title("恢复与导出")
        caption("重装后选择下载 / DouVoice 中最新的 .dvbackup 文件。恢复会合并记录，保留本机已有内容。")
        button("从备份恢复"){
            val pick=Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
                .putExtra(android.provider.DocumentsContract.EXTRA_INITIAL_URI,Uri.parse("content://com.android.externalstorage.documents/document/primary%3ADownload%2FDouVoice"))
            try{startActivityForResult(pick,790)}catch(_:ActivityNotFoundException){toast("找不到文件管理器")}
        }
        button("导出备忘录 TXT"){exportFile(791,"豆豆备忘录.txt","text/plain")}
        button("导出个人词库"){exportFile(792,"豆豆词库-"+LocalBackup.fileName(),"application/octet-stream")}
        card();title("语音记录")
        val capacity=button("普通记录保留 ${VoiceBook.capacity(this)} 条") {}
        capacity.setOnClickListener {
            val limits=listOf(100,500,1000)
            AlertDialog.Builder(this).setTitle("普通记录保留数量").setItems(limits.map{"$it 条"}.toTypedArray()){_,i->
                val value=limits[i]
                fun applyLimit(){
                    prefs(this).edit().putInt("recentCapacity",value).apply()
                    capacity.text="普通记录保留 $value 条"
                }
                if(value<VoiceBook.capacity(this)) AlertDialog.Builder(this)
                    .setMessage("下次清理时，超过 $value 条的普通记录会永久删除。确认缩减？")
                    .setPositiveButton("缩减"){_,_->applyLimit()}.setNegativeButton("取消",null).show()
                else applyLimit()
            }.show()
        }
        caption("备忘、长期保留的记录和待办长期保留，不占普通记录名额。")
    }
    private fun backupNow(){
        toast("正在备份")
        LocalBackup.save(this,true){ok->
            if(!isDestroyed && !isFinishing){refreshBackup();toast(if(ok)"已备份到下载 / DouVoice" else "备份失败，请检查剩余空间")}
        }
    }
    private fun exportFile(code:Int,name:String,mime:String){
        try{startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
            .setType(mime).putExtra(Intent.EXTRA_TITLE,name),code)}
        catch(_:ActivityNotFoundException){toast("无法打开文件管理器")}
    }
    private fun fileResult(code:Int,uri:Uri){
        if(uri.scheme!="content"){toast("请选择本机文件");return}
        if(code==790){
            LocalBackup.worker.execute{
                val archive=runCatching{contentResolver.openInputStream(uri)!!.use{MemoArchive.read(it)}}.getOrNull()
                runOnUiThread{
                    if(isFinishing || isDestroyed)return@runOnUiThread
                    if(archive==null){toast("备份损坏、格式不符或超过 16 MB，未更改数据");return@runOnUiThread}
                    frost.dialog(AlertDialog.Builder(this).setTitle("合并本地备份")
                        .setMessage("${archive.notes.size} 条记录 · ${archive.words} 条词库内容\n\n相同时间和正文的记录会跳过。词条冲突时保留本机版本。只恢复你信任的备份。")
                        .setNegativeButton("取消",null).setPositiveButton("恢复"){_,_->
                            VoiceBook.restore(this,archive,{n,w->
                                if(!isDestroyed && !isFinishing){
                                    val result=AlertDialog.Builder(this).setTitle("恢复完成")
                                        .setMessage("新增 $n 条记录和 $w 条词库内容。\n已有内容已保留。")
                                        .setPositiveButton("完成",null)
                                    if(Build.VERSION.SDK_INT>=29 && !LocalBackup.enabled(this)){
                                        result.setNegativeButton("开启自动备份"){_,_->
                                            LocalBackup.prefs(this).edit().putBoolean("auto",true).apply()
                                            LocalBackup.schedule(this)
                                            LocalBackup.dirty(this)
                                            recreate()
                                        }
                                    }
                                    frost.dialog(result.create())
                                }
                            },{toast("无法合并，请检查词库容量和本机空间")})
                        }.create())
                }
            }
        }else VoiceBook.snapshot(this,{toast("读取失败")}){archive->
            LocalBackup.worker.execute{
                val ok=runCatching{
                    val bytes=when(code){
                        791->archive.notes.joinToString("\n\n"){LocalBackup.format(it.time)+"\n"+it.text}.toByteArray()
                        792->archive.copy(notes=emptyList()).bytes()
                        else->archive.bytes()
                    }
                    contentResolver.openOutputStream(uri,"wt")!!.use{it.write(bytes)}
                }.isSuccess
                runOnUiThread{if(!isDestroyed)toast(if(ok)"导出完成" else "导出失败，请检查文件位置和空间")}
            }
        }
    }

    private fun diagnostics() {
        var lines=emptyList<String>()
        card();title("运行概览")
        val summary=caption("")
        caption("仅保留最近 1000 条事件，不含录音、正文和密钥。")
        button("导出诊断文件  ·  TXT",true) {
            val save = Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("text/plain")
                .putExtra(Intent.EXTRA_TITLE, "豆豆语音-诊断.txt")
            try { startActivityForResult(save, 43) } catch (_: ActivityNotFoundException) { toast("找不到系统文件保存界面") }
        }
        val clear=button("清空故障记录"){}
        frost.style(clear,negative=true)
        card();val heading=title("最近事件")
        val entries=vertical()
        box.addView(entries)
        var shown=0
        val more=button("再看 20 条"){}
        fun appendPage(){
            val end=minOf(lines.size,shown+20)
            for(i in shown until end){
                val parts=lines[i].split(" | ")
                if(parts.size<5)continue
                val entry=vertical().apply{
                    setPadding(dp(12),dp(10),dp(12),dp(10));background=frost.surface(16)
                }
                fun line(t:String,strong:Boolean){
                    entry.addView(TextView(this).apply{
                        text=t;textSize=if(strong)15f else 13f
                        if(strong)setTypeface(null,Typeface.BOLD)
                        setTextColor(if(strong)Palette.INK else Palette.SECONDARY);setTextIsSelectable(true)
                        setPadding(0,dp(2),0,dp(2))
                    })
                }
                line(parts[3]+" · "+parts[4],true)
                line(parts[0]+"  ·  "+parts[2],false)
                line(listOfNotNull("任务 "+parts[1],parts.getOrNull(5)?.takeUnless{it=="–"}?.let{"代码 "+it},parts.getOrNull(6)).joinToString("  ·  "),false)
                entries.addView(entry,LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(8)})
            }
            shown=end;more.visibility=if(end<lines.size)View.VISIBLE else View.GONE
        }
        fun refreshReport(){
            val report=VoiceJournal.report(this)
            summary.text=report.substringBefore("\n\n").lines().drop(2).joinToString("\n")
            lines=report.substringAfter("\n\n","").lines().drop(1).filter{it.contains(" | ")}
            heading.text=if(lines.isEmpty())"暂无故障记录" else "最近事件  ·  ${lines.size}"
            clear.visibility=if(lines.isEmpty())View.GONE else View.VISIBLE
            entries.removeAllViews();shown=0;appendPage()
        }
        more.setOnClickListener{appendPage()}
        clear.setOnClickListener{
            AlertDialog.Builder(this).setMessage("清空本机故障记录？已导出的文件不会删除。")
                .setPositiveButton("清空") { _, _ -> VoiceJournal.clear(this);refreshReport() }
                .setNegativeButton("取消", null).show()
        }
        refreshReport()
    }

    override fun onActivityResult(request: Int, result: Int, data: Intent?) {
        super.onActivityResult(request, result, data)
        if(request in 790..793){
            if(result==RESULT_OK && intent.getStringExtra("panel")=="storage")data?.data?.let{fileResult(request,it)}
            return
        }
        if(request==73 && result==RESULT_OK){
            book?.dictated(data?.getStringExtra("memoText").orEmpty(),data?.getStringExtra("memoOriginal").orEmpty())
            return
        }
        if(request==64 && result==RESULT_OK && data?.getBooleanExtra("home",false)==true){finish();return}
        if (request != 43 || result != RESULT_OK) return
        val uri = data?.data ?: return
        val report = VoiceJournal.report(this)
        Thread({
            try {
                (contentResolver.openOutputStream(uri, "wt") ?: throw java.io.IOException()).use {
                    it.write(report.toByteArray(Charsets.UTF_8))
                }
            } catch (_: Exception) {
                runOnUiThread { toast("导出失败，请重新选择保存位置") }
                return@Thread
            }
            runOnUiThread { toast("诊断 TXT 已保存") }
        }, "diagnostic-export").start()
    }

    private fun terms(p: SharedPreferences): MutableList<TermCorrections.Entry> =
        TermCorrections.read(p.getString(TermCorrections.PREF, "[]") ?: "[]").toMutableList()

    private fun termsPanel(p: SharedPreferences) {
        card(); title("记住一次纠错")
        caption("常听错的词 → 正确写法，存在本机。填了语境时，只在同一句出现提示词才改。开启 AI 润色时，润色服务收到的是纠错后的正文。")
        val rows = vertical()
        button("＋ 新增纠错") { termEditor(p, rows, -1) }
        box.addView(rows); refreshTerms(p, rows)
    }

    private fun refreshTerms(p: SharedPreferences, rows: LinearLayout) {
        val parent = box
        box = rows; rows.removeAllViews()
        val entries = terms(p)
        if (entries.isEmpty()) caption("还没有纠错词条")
        else entries.forEachIndexed { i, e ->
            row("${e.wrong} → ${e.right}", if (e.context.isNotEmpty()) "语境：" + e.context else "任何语境") { termEditor(p, rows, i) }
        }
        box = parent
    }

    private fun termEditor(p: SharedPreferences, rows: LinearLayout, index: Int) {
        val entries = terms(p)
        if (index < 0 && entries.size >= TermCorrections.LIMIT) {
            toast("最多 100 条，请先删掉不再用的词"); return
        }
        val old = if (index < 0) TermCorrections.Entry("", "", "") else entries[index]
        val parent = box
        val form = vertical().apply { setPadding(dp(20), dp(8), dp(20), dp(8)) }
        box = form
        val wrong = field("经常被听成", old.wrong, false, false)
        val right = field("正确写法", old.right, false, false)
        val context = field("适用语境（选填，多个用逗号隔开）", old.context, false, false)
        wrong.hint = "例：扣德克斯"; right.hint = "例：Codex"; context.hint = "例：代码，测试"
        wrong.filters = arrayOf(InputFilter.LengthFilter(60))
        right.filters = arrayOf(InputFilter.LengthFilter(60))
        context.filters = arrayOf(InputFilter.LengthFilter(120))
        box = parent
        val builder = AlertDialog.Builder(this).setTitle(if (index < 0) "记住一次纠错" else "编辑纠错").setView(form)
            .setNegativeButton("取消", null).setPositiveButton("保存", null)
        if (index >= 0) builder.setNeutralButton("删除") { _, _ ->
            AlertDialog.Builder(this).setMessage("删除这条纠错？").setNegativeButton("取消", null)
                .setPositiveButton("删除") { _, _ -> entries.removeAt(index); saveTerms(p, rows, entries) }.show()
        }
        val dialog = builder.create()
        dialog.show()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val e = TermCorrections.Entry(value(wrong), value(right), value(context))
            if (!e.valid()) {
                toast("请填不同的词，保留数字和否定；语境不能只填错词或正确词"); return@setOnClickListener
            }
            if (TermCorrections.duplicate(entries, e, index)) {
                wrong.error = "已有这条错词，可编辑原词条"; return@setOnClickListener
            }
            if (index < 0) entries.add(e) else entries[index] = e
            saveTerms(p, rows, entries); dialog.dismiss(); toast("已记住这条纠错")
        }
    }

    private fun saveTerms(p: SharedPreferences, rows: LinearLayout, entries: List<TermCorrections.Entry>) {
        p.edit().putString(TermCorrections.PREF, TermCorrections.encode(entries)).apply(); refreshTerms(p, rows)
    }

    private inner class Picker(p: SharedPreferences) {
        val catalog = ModelCatalog(p.getString("polishProfiles", "[]") ?: "[]", p.getString("url", OC) ?: OC,
            p.getString("model", "") ?: "", p.getString("key", "") ?: "")
        val provider = row("润色接口", "", run = ::pickProvider)
        val secret = field("API Key", "", true, false)
        private var generation = 0
        init {
            onEdit(secret) { generation++ }
            secret.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
        }
        val models = row("模型", "", run = ::pickModel)
        val hint = label("", 13, false)
        var speed: SpeedControl? = null
        var afterRender: (() -> Unit)? = null
        init { render() }

        fun remember() {
            val k = value(secret)
            if (catalog.active.key.isNotEmpty() && catalog.active.key != k) catalog.active.clearUnverifiedChoices()
            catalog.active.key = k
        }

        fun render() {
            generation++; speed?.reset()
            val a = catalog.active
            provider.note(ModelCatalog.name(a.url))
            secret.setText(a.key)
            models.note(if (a.model.isEmpty()) "未选择 · 点此选择" else a.model)
            hint.text = if (a.key.isEmpty()) "填入该接口的 Key，再选择模型。" else "切换模型会沿用此接口的 Key。"
            afterRender?.invoke()
        }

        private fun pickProvider() {
            remember()
            val urls = catalog.all.keys.toList()
            val names = (urls.map { ModelCatalog.name(it) } + "+ 添加兼容接口").toTypedArray()
            AlertDialog.Builder(this@Setup).setTitle("润色接口")
                .setSingleChoiceItems(names, urls.indexOf(catalog.active.url)) { dlg, i ->
                    dlg.dismiss()
                    if (i == urls.size) enter(true) else { catalog.use(urls[i]); render() }
                }.setNegativeButton("取消", null).show()
        }

        fun enter(address: Boolean) {
            val input = EditText(this@Setup).apply {
                setSingleLine(true); inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
                hint = if (address) "https://example.com/v1" else "填写完整模型 ID"
            }
            val dlg = AlertDialog.Builder(this@Setup).setTitle(if (address) "接口地址或 Base URL" else "手动填写模型")
                .setView(input).setPositiveButton("使用", null).setNegativeButton("取消", null).show()
            dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val s = value(input)
                if (address) {
                    val endpoint = ModelCatalog.endpoint(s)
                    if (endpoint.isEmpty() || URI.create(endpoint).rawQuery != null) {
                        input.error = "请填写不含密钥和查询参数的 HTTPS 地址"; return@setOnClickListener
                    }
                    catalog.use(endpoint)
                } else {
                    if (s.isEmpty() || s.length > 160) { input.error = "请检查模型 ID"; return@setOnClickListener }
                    catalog.active.select(s)
                }
                dlg.dismiss(); render()
            }
        }

        private fun pickModel() {
            remember()
            if (catalog.active.choices.isEmpty()) refreshModels() else showChoices()
        }

        private fun showChoices() {
            val a = catalog.active
            val items = a.choices.toTypedArray()
            val builder = AlertDialog.Builder(this@Setup).setTitle(a.listTitle())
                .setSingleChoiceItems(items, items.indexOf(a.model)) { dlg, i -> a.select(items[i]); dlg.dismiss(); render() }
                .setNeutralButton("手动填写") { _, _ -> enter(false) }.setNegativeButton("取消", null)
            if (ModelCatalog.modelsUrl(a.url).isNotEmpty()) builder.setPositiveButton("刷新列表") { _, _ -> refreshModels() }
            builder.show()
        }

        private fun refreshModels() {
            val a = catalog.active
            val key = a.key
            if (ModelCatalog.modelsUrl(a.url).isEmpty() || (key.isEmpty() && OC != a.url)) { showChoices(); return }
            val request = ++generation
            hint.text = "正在获取模型…"
            Thread({
                val ids = ArrayList<String>()
                val detail = try { ids.addAll(ModelCatalog.fetch(a.url, key)); "" }
                    catch (e: Net.HttpError) { "（HTTP ${e.code}）" }
                    catch (_: java.io.InterruptedIOException) { "（连接超时）" }
                    catch (_: java.net.UnknownHostException) { "（无法解析域名）" }
                    catch (_: org.json.JSONException) { "（返回格式异常）" }
                    catch (_: Exception) { "（连接失败）" }
                runOnUiThread {
                    if (isFinishing || isDestroyed || request != generation || a !== catalog.active || (OC != a.url && key != value(secret)))
                        return@runOnUiThread
                    if (ids.isEmpty()) {
                        val shown = if (OC == a.url) (if (a.onlineCatalog) "上次目录" else "官方备用目录") + " ${a.choices.size} 个" else "可手动填写"
                        hint.text = "刷新失败${detail}，当前显示${shown}。"; toast("刷新失败${detail}，$shown")
                    } else {
                        a.replaceOnline(ids); hint.text = "已获取 ${ids.size} 个模型"
                    }
                    models.view.post { if (!isFinishing && !isDestroyed && request == generation && a === catalog.active && hasWindowFocus()) showChoices() }
                }
            }, "model-list").start()
        }
    }

    private inner class SpeedControl(title: String, action: () -> Unit) {
        val start = button(title, run = action)
        private val status = label("", 13, false).apply { visibility = View.GONE }
        private var requestThread: Thread? = null
        private val clock = Handler(Looper.getMainLooper())
        private var timeout: Runnable? = null
        private var revision = 0

        fun show(message: String) { status.text = message; status.visibility = View.VISIBLE }

        private fun stop() {
            revision++
            timeout?.let(clock::removeCallbacks); timeout = null
            requestThread?.interrupt(); requestThread = null
            start.isEnabled = true
        }

        fun reset() { stop(); status.text = ""; status.visibility = View.GONE }

        fun run(model: String, audio: Boolean, probe: () -> Long) {
            if (requestThread != null) return
            val request = ++revision
            val began = SystemClock.elapsedRealtime()
            start.isEnabled = false; show("正在请求 $model…")
            val timer = Runnable {
                if (request != revision) return@Runnable
                stop()
                if (!isFinishing && !isDestroyed) show("${model}：12 秒内未收到响应")
            }
            timeout = timer
            val thread = Thread({
                val message = try { "${model}：实际响应 ${probe()} 毫秒" }
                    catch (e: Exception) { "${model}：测速失败（${maxOf(0, SystemClock.elapsedRealtime() - began)} 毫秒），${ModelSpeed.failure(e, audio)}" }
                runOnUiThread {
                    if (request != revision) return@runOnUiThread
                    stop()
                    if (!isFinishing && !isDestroyed) show(message)
                }
            }, if (audio) "speed-asr" else "speed-polish")
            requestThread = thread
            clock.postDelayed(timer, ModelSpeed.LIMIT_MS.toLong())
            thread.start()
        }
    }

    private fun onEdit(input: EditText, action: () -> Unit) {
        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { action() }
            override fun afterTextChanged(s: Editable?) {}
        })
    }

    /** 语音转写: provider choice, model/key, test; custom URL and vocab under 高级. */
    private fun asrPanel(p: SharedPreferences) {
        val savedAsr = p.getString("asr", WH) ?: WH
        val savedKey = p.getString("ak", "") ?: ""
        card(); title("转写方式")
        caption("云端转写发送音频；默认不发送热词，本机离线不上传。")
        val group = RadioGroup(this)
        box.addView(group)
        val OFFLINE = 201; val QWEN = 202; val AUDIO = 203
        radio(group, OFFLINE, "本机离线")
        radio(group, QWEN, "千问实时（边说边传）")
        radio(group, AUDIO, "音频 API（录完上传，OpenAI 兼容）")

        card(); title("接口")
        val asrGroup = box
        val am = field("转写模型", p.getString("am", "whisper-1"), false, false)
        val ak = field("转写 API Key", savedKey, true, false)
        val asrSpeed = SpeedControl("测试转写速度") {}
        caption("测速使用内置合成语音，不调用麦克风或发送词表；服务商可能计费，不会保存设置。")

        card()
        val advanced = collapsible("高级", "自定义转写地址、个人词表")
        box = advanced
        val urlBox = vertical(); box.addView(urlBox); box = urlBox
        val asr = field("转写 URL", savedAsr, false, false)
        box = advanced
        val vocab = field("个人词表：每行一个术语，仅按口述相关性用于润色", p.getString("vocab", ""), false, true)
        val hotwords=toggle("转写热词（手动词表）",p.getBoolean("asrManualHotwords070",false))
        caption("仅千问实时转写可用，默认关闭。开启后最多12个手动术语作为热词，不发送 AI 学习词库；热词过多可能导致误识别。")
        box = base

        val audio = HashMap<String, Array<String>>()
        fun change(target: String) {
            val old = value(asr)
            if (old == target) return
            if (!changedHost(savedAsr, old, savedKey, value(ak))) audio[old] = arrayOf(value(am), value(ak))
            val saved = audio[target]
            asr.setText(target); am.setText(saved?.get(0) ?: if (target == WH) "whisper-1" else Echo.MODEL)
            ak.setText(saved?.get(1) ?: "")
        }
        val cloudOn = p.getBoolean("cloud", false)
        group.check(if (!cloudOn) OFFLINE else if (Echo.URL == savedAsr) QWEN else AUDIO)
        fun showCloud(on: Boolean) {
            asrGroup.visibility = if (on) View.VISIBLE else View.GONE
            urlBox.visibility = if (on) View.VISIBLE else View.GONE
        }
        showCloud(cloudOn)
        var syncing = false
        group.setOnCheckedChangeListener { _, id ->
            if (syncing) return@setOnCheckedChangeListener
            asrSpeed.reset()
            syncing = true
            when (id) {
                QWEN -> change(Echo.URL)
                AUDIO -> if (value(asr) == Echo.URL) change(WH)
            }
            syncing = false
            showCloud(id != OFFLINE)
        }
        // A URL typed under 高级 keeps the radio honest.
        onEdit(asr) {
            if (syncing || group.checkedRadioButtonId == OFFLINE) return@onEdit
            syncing = true
            group.check(if (value(asr) == Echo.URL) QWEN else AUDIO)
            syncing = false
        }
        for (input in arrayOf(asr, am, ak)) onEdit(input, asrSpeed::reset)
        asrSpeed.start.setOnClickListener {
            val url = value(asr); val model = value(am); val key = value(ak)
            if (changedHost(savedAsr, url, savedKey, key)) {
                asrSpeed.show("转写域名已变化，请填写对应的 Key。"); return@setOnClickListener
            }
            if (!ModelSpeed.validAsr(url, key, model)) {
                asrSpeed.show("请检查转写地址、模型和 Key。"); return@setOnClickListener
            }
            asrSpeed.run(model, true) {
                val pcm = ModelSpeed.readSample(resources.openRawResource(R.raw.model_speed_sample))
                ModelSpeed.asr(url, key, model, pcm)
            }
        }
        pinned {
            button("保存", primary = true) {
                val cloud = group.checkedRadioButtonId != OFFLINE
                if (cloud && !Echo.valid(value(asr), value(am), value(ak))) {
                    toast("请检查语音转写配置"); return@button
                }
                if (changedHost(savedAsr, value(asr), savedKey, value(ak))) {
                    toast("转写域名已变化，请更换对应的 Key"); return@button
                }
                p.edit().putBoolean("cloud", cloud).remove(Flow.PREF)
                    .putString("asr", value(asr)).putString("am", value(am)).putString("ak", value(ak))
                    .putString("vocab", value(vocab)).putBoolean("asrManualHotwords070",hotwords.isChecked).apply()
                finish()
            }
        }
    }

    /** AI 润色: toggle, provider/model/key, speed test; reasoning tier and custom endpoint under 高级. */
    private fun polishPanel(p: SharedPreferences) {
        card()
        val enableEnglish = intent.getBooleanExtra("enableEnglish", false)
        val clean = toggle("AI 润色", enableEnglish || p.getBoolean("clean", false))
        caption("开启后，转写文字会发送到所选润色服务，按 Echo 语义方式整理；失败时保留原文、不自动填入。已经发送给服务商的转写文字无法撤回。")
        val outer = base
        val polishGroup = vertical()
        outer.addView(polishGroup)
        base = polishGroup
        card(); title("接口与模型")
        val picker = Picker(p)
        var prefsByModel = p.getString(PolishReasoning.PREF, "{}") ?: "{}"
        val polishSpeed = SpeedControl("测试润色速度") {}
        caption("测速只发送内置测试文字，不发送草稿或词表。")
        picker.speed = polishSpeed

        var translateByModel = p.getString(PolishReasoning.TRANSLATE_PREF, "{}") ?: "{}"

        card()
        val advanced = collapsible("高级", "推理档位、自定义接口地址")
        box = advanced
        val reasoning = row("润色推理", "") {}
        val translateReasoning = if (BuildConfig.TRANSLATION) row("英文直译推理", "") {} else null
        caption("仅显示已确认的模型原生档位，按模型保存。" + if (BuildConfig.TRANSLATION) "英文直译默认用模型最高原生档位。" else "")
        row("添加兼容接口地址", "OpenAI 兼容的 HTTPS 地址", Trail.NONE) { picker.remember(); picker.enter(true) }
        base = outer; box = base

        fun renderReasoning() {
            val a = picker.catalog.active
            val options = PolishReasoning.options(a.url, a.model)
            val chosen = PolishReasoning.saved(prefsByModel, a.url, a.model)
            reasoning.enabled = options.size > 1
            reasoning.note(PolishReasoning.label(chosen).orEmpty())
            translateReasoning?.enabled = options.size > 1
            translateReasoning?.note(PolishReasoning.label(PolishReasoning.savedTranslate(translateByModel, a.url, a.model)).orEmpty())
        }
        translateReasoning?.view?.setOnClickListener {
            val a = picker.catalog.active
            val (model, url) = a.model to a.url
            val options = PolishReasoning.options(url, model)
            val labels = options.map { PolishReasoning.label(it) }.toTypedArray()
            val selected = PolishReasoning.savedTranslate(translateByModel, url, model)
            AlertDialog.Builder(this).setTitle("英文直译推理档位")
                .setSingleChoiceItems(labels, options.indexOf(selected)) { dlg, idx ->
                    translateByModel = PolishReasoning.saveTranslate(translateByModel, url, model, options[idx])
                    dlg.dismiss(); renderReasoning()
                }.setNegativeButton("取消", null).show()
        }
        reasoning.view.setOnClickListener {
            val a = picker.catalog.active
            val (model, url) = a.model to a.url
            val options = PolishReasoning.options(url, model)
            val labels = options.map { PolishReasoning.label(it) }.toTypedArray()
            val selected = PolishReasoning.saved(prefsByModel, url, model)
            AlertDialog.Builder(this).setTitle("模型原生推理档位")
                .setSingleChoiceItems(labels, options.indexOf(selected)) { dlg, idx ->
                    prefsByModel = PolishReasoning.save(prefsByModel, url, model, options[idx])
                    dlg.dismiss(); polishSpeed.reset(); renderReasoning()
                }.setNegativeButton("取消", null).show()
        }
        picker.afterRender = ::renderReasoning; renderReasoning()
        onEdit(picker.secret, polishSpeed::reset)
        polishSpeed.start.setOnClickListener {
            val a = picker.catalog.active
            val url = a.url; val model = a.model; val key = value(picker.secret)
            if (!ModelSpeed.validPolish(url, key, model)) {
                polishSpeed.show("请输入有效的润色 Key，并选择模型。"); return@setOnClickListener
            }
            val effort = PolishReasoning.saved(prefsByModel, url, model)
            polishSpeed.run(model + " · " + PolishReasoning.label(effort), false) { ModelSpeed.polish(url, key, model, effort) }
        }
        polishGroup.visibility = if (clean.isChecked) View.VISIBLE else View.GONE
        clean.setOnCheckedChangeListener { _, on -> polishSpeed.reset(); polishGroup.visibility = if (on) View.VISIBLE else View.GONE }
        pinned {
            button("保存", primary = true) {
                picker.remember()
                val a = picker.catalog.active
                if (clean.isChecked && (!Net.valid(a.url) || a.model.isBlank() || a.key.isBlank())) { toast("请检查润色地址、Key 和模型"); return@button }
                p.edit().putBoolean("clean", clean.isChecked).remove(Flow.PREF)
                    .apply {
                        if (!clean.isChecked || enableEnglish) putBoolean(Translate.PREF, clean.isChecked && enableEnglish)
                        putString(PolishReasoning.TRANSLATE_PREF, translateByModel)
                    }
                    .putString("polishProfiles", picker.catalog.save()).putString(PolishReasoning.PREF, prefsByModel)
                    .putString("url", a.url).putString("model", a.model).putString("key", a.key).apply()
                finish()
            }
        }
    }
}
