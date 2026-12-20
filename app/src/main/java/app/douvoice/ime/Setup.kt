package app.douvoice.ime

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.*
import android.content.ClipboardManager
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
        private var open = WeakReference<Setup>(null)
        @JvmStatic @Synchronized fun prefs(c: Context): SharedPreferences =
            c.getSharedPreferences("voice", Context.MODE_PRIVATE)
        @JvmStatic fun statusChanged() { open.get()?.sync() }
        @JvmStatic fun apiSummary(p: SharedPreferences): String =
            (if (p.getBoolean("cloud", false)) {
                if (Echo.URL == p.getString("asr", WH)) "千问实时转写" else "音频 API 转写"
            } else "本机离线转写") +
            (if (p.getBoolean("clean", false)) " · " + p.getString("model", "AI 润色") else " · 只输出原文")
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

    private lateinit var base: LinearLayout
    private lateinit var box: LinearLayout
    private var live: TextView? = null
    private var summary: TextView? = null
    private var lastPolish: TextView? = null
    private var draft: Button? = null
    private var permissions: Button? = null

    private fun sync() {
        permissions?.text = when {
            Build.VERSION.SDK_INT < 33 -> "权限与键盘设置"
            Bubble.instance == null || checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED ->
                "开启麦克风与无障碍权限"
            else -> "权限管理"
        }
        draft?.visibility = if (BubbleCapture.recovery == null) View.GONE else View.VISIBLE
        lastPolish?.text = if (PolishResult.last.isEmpty()) "尚未测试润色" else "最近一次：" + PolishResult.last
        live?.text = state()
        summary?.text = apiSummary(prefs(this))
    }

    private fun dp(n: Int) = Math.round(n * resources.displayMetrics.density)

    private fun state(): String {
        if (Build.VERSION.SDK_INT < 33) return "悬浮球需要 Android 13 以上；仍可用语音键盘"
        if (Bubble.instance != null) {
            if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED)
                return "无障碍已连接 · 还需允许麦克风"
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

    public override fun onResume() { super.onResume(); open = WeakReference(this); sync() }
    public override fun onPause() { if (open.get() === this) open.clear(); super.onPause() }

    private fun vertical() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

    private fun label(s: String, size: Int, strong: Boolean) = TextView(this).apply {
        text = s; textSize = size.toFloat()
        setTextColor((if (strong) 0xFF102F37 else 0xFF526970).toInt())
        if (strong) setTypeface(null, Typeface.BOLD)
        setLineSpacing(dp(2).toFloat(), 1f); setPadding(0, dp(4), 0, dp(6))
        box.addView(this)
    }

    private fun rounded(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color); cornerRadius = dp(radius).toFloat()
    }

    private fun button(title: String, run: () -> Unit) = Button(this).apply {
        text = title; isAllCaps = false; textSize = 15f; minHeight = dp(52)
        val primary = title.startsWith("保存")
        stateListAnimator = null
        gravity = (if (primary) Gravity.CENTER_HORIZONTAL else Gravity.START) or Gravity.CENTER_VERTICAL
        setTextColor(if (primary) Color.WHITE else 0xFF146859.toInt())
        setPadding(dp(10), dp(4), dp(10), dp(4))
        background = RippleDrawable(ColorStateList.valueOf(0x24147868),
            rounded((if (primary) 0xFF116A5D else 0xFFF0F7F5).toInt(), 14), null)
        if (!primary && !title.startsWith("‹")) {
            val arrow = getDrawable(R.drawable.arrow)
            arrow?.setTint(0xFF49766E.toInt())
            setCompoundDrawablesRelativeWithIntrinsicBounds(null, null, arrow, null)
        }
        box.addView(this, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(5); bottomMargin = dp(3) })
        setOnClickListener { run() }
    }

    private fun banner() {
        card()
        box.background = rounded(0xFF102F37.toInt(), 24)
        box.setPadding(dp(20), dp(18), dp(20), dp(18))
        val row = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        box.addView(row)
        val mark = ImageView(this).apply {
            setImageResource(R.drawable.mark); background = rounded(0xFF20454A.toInt(), 17)
        }
        row.addView(mark, LinearLayout.LayoutParams(dp(54), dp(54)))
        val title = vertical().apply { setPadding(dp(14), 0, 0, 0) }
        row.addView(title, LinearLayout.LayoutParams(0, -2, 1f))
        title.addView(TextView(this).apply {
            text = "豆豆语音"; textSize = 25f; setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
        })
        title.addView(TextView(this).apply {
            text = VersionLabel.format(BuildConfig.VERSION_NAME, BuildConfig.FLAVOR, packageName)
            textSize = 13f
            setTextColor(0xFFBDE5DF.toInt())
            setPadding(0, dp(2), 0, 0)
        })
        summary = label(apiSummary(prefs(this)), 14, false).apply {
            setTextColor(0xFF9EF1D5.toInt()); setPadding(0, dp(18), 0, 0)
        }
        lastPolish = label("尚未测试润色", 13, false).apply { setTextColor(0xFF9EF1D5.toInt()) }
    }

    private fun card() {
        box = vertical()
        box.background = rounded(Color.WHITE, 22)
        box.setPadding(dp(16), dp(14), dp(16), dp(14))
        base.addView(box, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(14) })
    }

    private fun toggle(title: String, on: Boolean) = Switch(this).apply {
        text = title; setTextColor(0xFF173B42.toInt()); textSize = 16f; isChecked = on; minHeight = dp(48)
        box.addView(this)
    }

    private fun field(title: String, value: String?, secret: Boolean, multi: Boolean): EditText {
        label(title, 13, false)
        return EditText(this).apply {
            setText(value); setSingleLine(!multi); textSize = 15f
            if (secret) {
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
                imeOptions = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
            } else if ("URL" in title) inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            background = rounded(0xFFF2F5F6.toInt(), 12); setTextColor(0xFF102F37.toInt())
            setPadding(dp(12), dp(12), dp(12), dp(12)); minHeight = dp(48)
            if (multi) minLines = 2
            isSaveEnabled = false; box.addView(this)
        }
    }

    private fun toast(v: String) = Toast.makeText(this, v, Toast.LENGTH_SHORT).show()
    private fun value(e: EditText) = e.text.toString().trim { it <= ' ' }

    private fun clip() {
        val d = BubbleCapture.recovery ?: run { toast("暂无待复制草稿"); return }
        val c = ClipData.newPlainText("豆豆语音草稿", d)
        c.description.extras = PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
        getSystemService(ClipboardManager::class.java).setPrimaryClip(c)
        BubbleCapture.recovery = null; sync(); toast("草稿已复制")
    }

    public override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val p = prefs(this)
        val sc = ScrollView(this).apply { isFillViewport = true }
        base = vertical().apply {
            setBackgroundColor(0xFFF2F5F6.toInt()); setPadding(dp(14), dp(12), dp(14), dp(12))
            isFocusableInTouchMode = true
        }
        sc.addView(base); setContentView(sc); base.requestFocus()
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        if (Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false)
            base.setOnApplyWindowInsetsListener { _, i ->
                val bars = i.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                val ime = i.getInsets(WindowInsets.Type.ime())
                base.setPadding(dp(14) + bars.left, dp(12) + bars.top, dp(14) + bars.right, dp(12) + maxOf(bars.bottom, ime.bottom))
                i
            }
            base.requestApplyInsets()
        }
        box = base
        when (intent.getStringExtra("panel")) {
            "api" -> {
                window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                header("服务设置"); apiPanel(p); return
            }
            "terms" -> { header("专用词库"); termsPanel(p); return }
            "bubble" -> { header("悬浮球设置"); bubblePanel(p); return }
            "diagnostics" -> { header("故障记录"); diagnostics(); return }
            "check" -> { header("权限管理"); checkPanel(); return }
        }
        banner(); card()
        if (Build.VERSION.SDK_INT >= 33) {
            toggle("语音悬浮球", p.getBoolean("bubble", true)).setOnCheckedChangeListener { _, on ->
                p.edit().putBoolean("bubble", on).apply()
                if (on && Bubble.instance == null) { toast("请开启系统无障碍"); openPanel("check") }
                else sync()
            }
            label("点球听写，点 ✓ 填入；长按 3 秒开始本地录音。", 14, false)
            if (ScreenTextBridge.available()) {
                toggle("双击截屏取字", p.getBoolean("doubleTapOcr",true)).setOnCheckedChangeListener { _, on ->
                    p.edit().putBoolean("doubleTapOcr",on).apply()
                }
                label("关闭后单击直接听写，无需等待第二次点击。",14,false)
            }
            button("外观与手势") { openPanel("bubble") }
        } else label("此系统可使用豆豆语音键盘，请在权限管理中启用。", 14, false)
        draft = button("复制未填入的草稿", ::clip).apply {
            visibility = if (BubbleCapture.recovery == null) View.GONE else View.VISIBLE
        }
        button("本地录音") { startActivity(Intent(this, LocalRecordLibrary::class.java)) }
        card(); label("服务与权限", 18, true)
        button("语音转写与润色") { openPanel("api") }
        button("专用词库") { openPanel("terms") }
        permissions = button("权限管理") { openPanel("check") }
        card(); label("版本更新", 18, true)
        updatePanel()
    }

    private fun updatePanel() {
        val version = BuildConfig.VERSION_NAME
        val plus = BuildConfig.FLAVOR == "ocr"
        val status = label("手动查询 GitHub Releases。不自动下载或安装。", 12, false)
        var checking = false
        button("检查更新") {
            if (checking) return@button
            checking = true
            status.text = "正在检查…"
            Thread({
                val result = runCatching { ReleaseUpdates.check(version,plus) }
                runOnUiThread {
                    checking = false
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    status.text = result.fold({ found ->
                        if (found == null) "已是当前渠道最新版本（$version）。" else "发现新版本 $found，可打开 GitHub Releases 选择安装包。"
                    }, { "暂时无法连接 GitHub，或已达到请求上限。请稍后重试。" })
                }
            },"release-check").start()
        }
        button("打开 GitHub Releases ↗") {
            val uri = Uri.parse(ReleaseUpdates.PAGE)
            try { startActivity(Intent(Intent.ACTION_VIEW,uri).addCategory(Intent.CATEGORY_BROWSABLE)) }
            catch (_: ActivityNotFoundException) { toast("找不到可打开链接的浏览器") }
        }
    }

    private fun header(title: String) {
        button("‹  返回", ::finish).setBackgroundColor(Color.TRANSPARENT)
        label(title, 25, true).setPadding(dp(5), 0, 0, dp(16))
    }

    private fun openPanel(panel: String) = startActivity(Intent(this, Setup::class.java).putExtra("panel", panel))

    private fun bubblePanel(p: SharedPreferences) {
        card(); label("玻璃悬浮球", 18, true)
        val holder = FrameLayout(this).apply { background = rounded(0xFF20454A.toInt(), 16) }
        box.addView(holder, LinearLayout.LayoutParams(-1, dp(94)))
        val sample = ImageView(this).apply { setImageResource(glyph(p)); scaleType = ImageView.ScaleType.FIT_CENTER }
        val diameter = bubbleDiameter(p)
        val size = dp(diameter)
        holder.addView(sample, FrameLayout.LayoutParams(size, size, Gravity.CENTER))
        label("悬浮球大小", 14, true)
        val sizeBar = SeekBar(this).apply {
            max = BubbleRules.MAX_DIAMETER - BubbleRules.MIN_DIAMETER
            progress = diameter - BubbleRules.MIN_DIAMETER; minHeight = dp(48)
            contentDescription = "悬浮球大小"; box.addView(this)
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
            max = 80; progress = level; minHeight = dp(48)
            contentDescription = "悬浮球透明度"; box.addView(this)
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
        card(); label("显示位置", 18, true)
        toggle("常驻前台", p.getBoolean("pin", true)).setOnCheckedChangeListener { _, on -> p.edit().putBoolean("pin", on).apply() }
        label("关闭时只在普通文字框旁显示。密码框会隐藏。", 14, false)
        val parent = box
        box = LinearLayout(this); parent.addView(box)
        val left = button("靠左") { p.edit().putBoolean("left", true).remove("horizontal").apply() }
        val right = button("靠右") { p.edit().putBoolean("left", false).remove("horizontal").apply() }
        for (btn in arrayOf(left, right)) {
            btn.gravity = Gravity.CENTER; btn.setCompoundDrawables(null, null, null, null)
            btn.layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(dp(3), dp(5), dp(3), 0) }
        }
        box = parent
        card(); label("触控灵敏度", 18, true)
        label("上下左右自由拖动，松手即保存位置。手指容易晃动时选防误触。", 14, false)
        val group = RadioGroup(this)
        box.addView(group)
        arrayOf("灵敏", "标准", "防误触").forEachIndexed { i, name ->
            group.addView(RadioButton(this).apply { id = 100 + i; text = name; minHeight = dp(48) })
        }
        group.check(100 + p.getInt("touch", 1))
        group.setOnCheckedChangeListener { _, id -> p.edit().putInt("touch", id - 100).apply() }
        button("恢复默认位置") { p.edit().remove("horizontal").remove("left").remove("height").apply() }
    }

    fun preview() {
        val bubble = Bubble.instance ?: run { toast("先开启系统无障碍"); return }
        bubble.preview()
    }

    private fun checkPanel() {
        card(); live = label(state(), 14, false)
        if (Build.VERSION.SDK_INT >= 33) button("开启系统无障碍") { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        button("故障记录和导出") { openPanel("diagnostics") }
        button("检查麦克风权限") {
            if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED)
                requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 4)
            else toast("麦克风已授权")
        }
        if (Build.VERSION.SDK_INT >= 33) {
            label("保留常用键盘，只需允许麦克风并在无障碍中开启豆豆语音悬浮球。", 14, false)
            return
        }
        card(); label("备用语音键盘", 18, true)
        label("请先在系统设置启用豆豆语音键盘，再选择它进行听写。", 14, false)
        button("打开系统键盘设置") { startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)) }
        button("切换键盘") { getSystemService(InputMethodManager::class.java).showInputMethodPicker() }
    }

    private fun diagnostics() {
        card(); label("保留最近 50 条填字、失败、跳过或回退记录。只存在手机，不自动上传。", 14, false)
        button("导出诊断 TXT") {
            val save = Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("text/plain")
                .putExtra(Intent.EXTRA_TITLE, "豆豆语音-诊断.txt")
            try { startActivityForResult(save, 43) } catch (_: ActivityNotFoundException) { toast("找不到系统文件保存界面") }
        }
        val report = label(VoiceJournal.report(this), 13, false).apply { setTextIsSelectable(true) }
        button("清空记录") {
            AlertDialog.Builder(this).setMessage("清空本机故障记录？已导出的文件不会删除。")
                .setPositiveButton("清空") { _, _ -> VoiceJournal.clear(this); report.text = VoiceJournal.report(this) }
                .setNegativeButton("取消", null).show()
        }
    }

    override fun onActivityResult(request: Int, result: Int, data: Intent?) {
        super.onActivityResult(request, result, data)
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
        card(); label("记住一次纠错", 18, true)
        label("保存常听错的词和正确写法。语境可填「代码，测试」等提示词，只改同一句里出现提示词的错词。留空表示精确命中就改。", 13, false)
        label("词条保存在本机，不读取聊天记录。启用云润色时，发给润色服务的是纠错后的本次听写正文和原有个人词表。", 13, false)
        val rows = vertical()
        button("新增纠错") { termEditor(p, rows, -1) }
        box.addView(rows); refreshTerms(p, rows)
    }

    private fun refreshTerms(p: SharedPreferences, rows: LinearLayout) {
        val parent = box
        box = rows; rows.removeAllViews()
        val entries = terms(p)
        if (entries.isEmpty()) label("还没有纠错词条", 13, false)
        else entries.forEachIndexed { i, e ->
            button("${e.wrong} → ${e.right}") { termEditor(p, rows, i) }
            if (e.context.isNotEmpty()) label("语境：" + e.context, 12, false)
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
        val provider = button("", ::pickProvider)
        val secret = field("API Key", "", true, false)
        private var generation = 0
        init {
            onEdit(secret) { generation++ }
            secret.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
        }
        val models = button("", ::pickModel)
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
            provider.text = "接口    " + ModelCatalog.name(a.url)
            secret.setText(a.key)
            models.text = if (a.model.isEmpty()) "选择模型" else "模型    " + a.model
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

        private fun enter(address: Boolean) {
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
                    models.post { if (!isFinishing && !isDestroyed && request == generation && a === catalog.active && hasWindowFocus()) showChoices() }
                }
            }, "model-list").start()
        }
    }

    private inner class SpeedControl(title: String, action: () -> Unit) {
        val start = button(title, action)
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

    private fun apiPanel(p: SharedPreferences) {
        card()
        val clean = toggle("AI 润色", p.getBoolean("clean", false))
        label("中文由 AI 整理；润色未完成不会自动填入。悬浮球和备用键盘只在已确认的同一输入会话，给短句带上近期最多两条整理稿作纠词参考。", 12, false)
        val polishGroup = vertical()
        box.addView(polishGroup); box = polishGroup
        val picker = Picker(p)
        var prefsByModel = p.getString(PolishReasoning.PREF, "{}") ?: "{}"
        var mode = Flow.mode(p.getString(Flow.PREF, "均衡"))
        fun modeName(value: String) = when (value) {
            "极速" -> "轻度整理"; "深度" -> "深度整理"; else -> "语义整理"
        }
        val modeButton = button("润色模式    " + modeName(mode)) {}
        modeButton.setOnClickListener {
            AlertDialog.Builder(this).setTitle("润色模式")
                .setSingleChoiceItems(arrayOf("轻度整理 · 保留句式，纠错去重", "语义整理 · 理顺改口与补充", "深度整理 · 按事项整理长口述"), Flow.modes.indexOf(mode)) { dlg, i ->
                    mode = Flow.modes[i]
                    modeButton.text = "润色模式    " + modeName(mode)
                    dlg.dismiss()
                }.show()
        }
        val reasoning = button("") {}
        label("仅显示已确认的模型原生档位。按模型保存，点「确认」后应用到听写。", 12, false)
        label("润色模式对中文和非中文生效；推理档由模型支持情况决定。测速只发送内置测试文字，不发送草稿或词表。", 12, false)
        val polishSpeed = SpeedControl("测试润色模型速度") {}
        picker.speed = polishSpeed
        fun renderReasoning() {
            val a = picker.catalog.active
            val options = PolishReasoning.options(a.url, a.model)
            val chosen = PolishReasoning.saved(prefsByModel, a.url, a.model)
            reasoning.isEnabled = options.size > 1
            reasoning.text = "润色推理    " + PolishReasoning.label(chosen)
        }
        reasoning.setOnClickListener {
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
        label("完整句子可提前润色，取消无法撤回已发送的文字。", 12, false)
        polishGroup.visibility = if (clean.isChecked) View.VISIBLE else View.GONE
        clean.setOnCheckedChangeListener { _, on -> polishSpeed.reset(); polishGroup.visibility = if (on) View.VISIBLE else View.GONE }
        card()
        val savedAsr = p.getString("asr", WH) ?: WH
        val savedKey = p.getString("ak", "") ?: ""
        val asrButton = button("语音转写    " + if (p.getBoolean("cloud", false)) {
            if (Echo.URL == savedAsr) "千问实时" else "音频 API"
        } else "离线") {}
        val details = vertical().apply { visibility = View.GONE }
        box.addView(details)
        asrButton.setOnClickListener { details.visibility = if (details.visibility == View.VISIBLE) View.GONE else View.VISIBLE }
        box = details
        val cloud = toggle("云端转写", p.getBoolean("cloud", false))
        label("千问实时上传音频和词表。兼容模式在结束后上传录音。关闭后使用本机识别。", 13, false)
        val asrGroup = vertical()
        box.addView(asrGroup); box = asrGroup
        val asr = field("转写 URL", savedAsr, false, false)
        val am = field("转写模型", p.getString("am", "whisper-1"), false, false)
        val ak = field("转写 API Key", savedKey, true, false)
        val audio = HashMap<String, Array<String>>()
        fun change(target: String) {
            val old = value(asr)
            if (old == target) return
            if (!changedHost(savedAsr, old, savedKey, value(ak))) audio[old] = arrayOf(value(am), value(ak))
            val saved = audio[target]
            asr.setText(target); am.setText(saved?.get(0) ?: if (target == WH) "whisper-1" else Echo.MODEL)
            ak.setText(saved?.get(1) ?: "")
        }
        button("千问实时") { change(Echo.URL) }
        button("OpenAI 录完转写") { change(WH) }
        label("测速使用内置合成语音，不调用麦克风或发送词表。服务商可能计费，结果不会保存设置。", 12, false)
        val asrSpeed = SpeedControl("测试转写模型速度") {}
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
        asrGroup.visibility = if (cloud.isChecked) View.VISIBLE else View.GONE
        cloud.setOnCheckedChangeListener { _, on -> asrSpeed.reset(); asrGroup.visibility = if (on) View.VISIBLE else View.GONE }
        card()
        val terms = button("个人词表") {}
        val words = vertical().apply { visibility = View.GONE }
        box.addView(words); box = words
        terms.setOnClickListener { words.visibility = if (words.visibility == View.VISIBLE) View.GONE else View.VISIBLE }
        val vocab = field("每行一个术语，随转写或润色请求发送", p.getString("vocab", ""), false, true)
        box = base
        val confirm = button("保存") {
            picker.remember()
            val a = picker.catalog.active
            if (clean.isChecked && (!Net.valid(a.url) || a.model.isBlank() || a.key.isBlank())) { toast("请检查润色地址、Key 和模型"); return@button }
            if (cloud.isChecked && !Echo.valid(value(asr), value(am), value(ak))) {
                details.visibility = View.VISIBLE; toast("请检查语音转写配置"); return@button
            }
            if (changedHost(savedAsr, value(asr), savedKey, value(ak))) {
                details.visibility = View.VISIBLE; toast("转写域名已变化，请更换对应的 Key"); return@button
            }
            p.edit().putBoolean("cloud", cloud.isChecked).putBoolean("clean", clean.isChecked).putString(Flow.PREF, mode)
                .putString("asr", value(asr)).putString("am", value(am)).putString("ak", value(ak))
                .putString("polishProfiles", picker.catalog.save()).putString(PolishReasoning.PREF, prefsByModel)
                .putString("url", a.url).putString("model", a.model).putString("key", a.key).putString("vocab", value(vocab)).apply()
            finish()
        }
        confirm.text = "确认"
    }
}
