package app.douvoice.ime

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.*
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.nio.file.Files

/** Explicitly saved local recordings. No microphone, network, or background playback. */
class LocalRecordLibrary : Activity() {
    companion object {
        private const val EXPORT = 73
        private val NAME = Regex("[0-9]{8}-[0-9]{6}-[0-9]{3}\\.m4a")
        private val INK = Palette.INK
        private val MUTED = Palette.SECONDARY
        private val GREEN = Palette.PRIMARY

        @JvmStatic fun savedName(name: String?) = name != null && NAME.matches(name)
        @JvmStatic fun title(name: String) =
            name.substring(0,4) + "-" + name.substring(4,6) + "-" + name.substring(6,8) + "  " +
                name.substring(9,11) + ":" + name.substring(11,13) + ":" + name.substring(13,15)

        @JvmStatic fun savedFile(file: File) =
            savedName(file.name) && file.isFile && !Files.isSymbolicLink(file.toPath())
    }

    private var files = emptyArray<File>()
    private var player: MediaPlayer? = null
    private var current: String? = null
    private var pendingExport: String? = null
    private var preparing = false
    private var exporting = false
    private lateinit var adapter: BaseAdapter
    private lateinit var notice: TextView

    private fun dp(value: Int) = Math.round(resources.displayMetrics.density * value)
    private fun folder() = File(filesDir, "recordings")
    private fun resolve(name: String?): File? {
        if (name == null || !savedName(name)) return null
        return File(folder(), name).takeIf(::savedFile)
    }
    private fun vertical() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    private fun text(label: String, size: Int, color: Int) = TextView(this).apply {
        text = label
        textSize = size.toFloat()
        setTextColor(color)
        setLineSpacing(dp(2).toFloat(), 1f)
    }
    private fun button(label: String, action: () -> Unit) = Button(this).apply {
        text = label
        isAllCaps = false
        setTextColor(GREEN)
        textSize = 14f
        minHeight = dp(48)
        setOnClickListener { action() }
    }

    public override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        pendingExport = state?.getString("pendingExport")
        val root = vertical()
        root.setBackgroundColor(Palette.BACKGROUND)
        root.setPadding(dp(16), dp(8), dp(16), dp(8))
        root.setOnApplyWindowInsetsListener { view, insets ->
            if (Build.VERSION.SDK_INT >= 30) {
                val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                view.setPadding(dp(16) + bars.left, dp(8) + bars.top, dp(16) + bars.right, dp(8) + bars.bottom)
            }
            insets
        }
        if (Build.VERSION.SDK_INT < 30) root.fitsSystemWindows = true
        root.addView(button("返回", ::finish), LinearLayout.LayoutParams(-2, -2))
        root.addView(text("本地录音", 25, INK).apply {
            setTypeface(null, Typeface.BOLD)
            isAccessibilityHeading = true
        })
        root.addView(text("只显示已保存的录音，不会自动上传或转写。", 14, MUTED).apply {
            setPadding(0, dp(4), 0, dp(8))
        })
        notice = text("", 14, MUTED).apply {
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            setPadding(0, dp(3), 0, dp(7))
        }
        root.addView(notice)
        val list = ListView(this).apply {
            divider = null
            dividerHeight = dp(8)
            setItemsCanFocus(true)
        }
        root.addView(list, LinearLayout.LayoutParams(-1, 0, 1f))
        adapter = object : BaseAdapter() {
            override fun getCount() = files.size
            override fun getItem(position: Int) = files[position]
            override fun getItemId(position: Int) = position.toLong()
            override fun getView(p: Int, old: View?, parent: ViewGroup?) = row(files[p])
        }
        list.adapter = adapter
        setContentView(root)
        root.requestApplyInsets()
    }

    override fun onResume() { super.onResume(); reload() }

    private fun reload() {
        files = folder().listFiles { file -> savedFile(file) } ?: emptyArray()
        files.sortByDescending { it.name }
        notice.text = if (files.isEmpty()) "还没有录音。长按悬浮球 3 秒录音，结束后点「保存到手机」。"
            else "${files.size} 条录音 · 可导出音频到系统文件"
        adapter.notifyDataSetChanged()
    }

    private fun row(file: File): View {
        val name = file.name
        val time = title(name)
        val card = vertical()
        card.background = GradientDrawable().apply { setColor(Palette.SURFACE); cornerRadius = dp(Palette.RADIUS_CARD).toFloat() }
        card.setPadding(dp(12), dp(9), dp(12), dp(3))
        card.addView(text(time, 17, INK).apply { setTypeface(null, Typeface.BOLD) })
        val actions = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        card.addView(actions)
        val playback = if (name != current) "播放" else if (preparing) "取消播放" else "停止"
        addAction(actions, playback, time) { if (name == current) stopPlayback() else play(name) }
        addAction(actions, "导出", time) { export(name) }
        addAction(actions, "删除", time) { confirmDelete(name) }
        return card
    }
    private fun addAction(row: LinearLayout, title: String, time: String, action: () -> Unit) {
        val item = button(title, action).apply { contentDescription = "$title，$time 的录音" }
        row.addView(item, LinearLayout.LayoutParams(0, -2, 1f))
    }
    private fun play(name: String) {
        val file = resolve(name) ?: run { toast("找不到该录音"); reload(); return }
        stopPlayback()
        val media = MediaPlayer()
        player = media
        current = name
        preparing = true
        adapter.notifyDataSetChanged()
        try {
            media.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            media.setOnPreparedListener { prepared ->
                if (player !== prepared || isFinishing) return@setOnPreparedListener
                try { prepared.start(); preparing = false; adapter.notifyDataSetChanged() }
                catch (_: RuntimeException) { playbackFailed() }
            }
            media.setOnCompletionListener { if (player === it) stopPlayback() }
            media.setOnErrorListener { p, _, _ -> if (player === p) playbackFailed(); true }
            FileInputStream(file).use { media.setDataSource(it.fd) }
            media.prepareAsync()
        } catch (_: IOException) { playbackFailed() }
        catch (_: RuntimeException) { playbackFailed() }
    }
    private fun playbackFailed() { stopPlayback(); toast("无法播放这条录音") }
    private fun stopPlayback() {
        val existing = player
        player = null
        current = null
        preparing = false
        try { existing?.release() } catch (_: RuntimeException) {}
        if (::adapter.isInitialized) adapter.notifyDataSetChanged()
    }
    private fun confirmDelete(name: String) {
        if (exporting) { toast("正在导出，请稍候"); return }
        AlertDialog.Builder(this).setTitle("删除这条录音？").setMessage("删除豆豆语音内的录音，不影响已导出的副本。")
            .setNegativeButton("取消", null).setPositiveButton("删除") { _, _ ->
                if (name == current) stopPlayback()
                if (resolve(name)?.delete() != true) toast("无法删除这条录音")
                reload()
            }.show()
    }
    private fun export(name: String) {
        if (exporting || pendingExport != null) { toast("已有导出任务"); return }
        if (resolve(name) == null) { toast("找不到该录音"); return }
        stopPlayback()
        val out = Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
            .setType("audio/mp4").putExtra(Intent.EXTRA_TITLE, "DouVoice-$name")
        pendingExport = name
        try { startActivityForResult(out, EXPORT) }
        catch (_: RuntimeException) { pendingExport = null; toast("找不到系统文件保存界面") }
    }
    override fun onActivityResult(request: Int, result: Int, data: Intent?) {
        super.onActivityResult(request, result, data)
        if (request != EXPORT) return
        val name = pendingExport
        pendingExport = null
        val target = data?.data
        if (result != RESULT_OK || target == null) return
        val file = resolve(name) ?: run { toast("录音已不存在"); return }
        exporting = true
        Thread({
            try {
                FileInputStream(file).use { input ->
                    val out = contentResolver.openOutputStream(target, "wt") ?: throw IOException("Output unavailable")
                    out.use { input.copyTo(it, 16384); it.flush() }
                }
                finishExport("已导出录音")
            } catch (_: IOException) { finishExport("导出失败，原录音仍保留") }
            catch (_: RuntimeException) { finishExport("导出失败，原录音仍保留") }
        }, "local-recording-export").start()
    }
    private fun finishExport(message: String) {
        runOnUiThread { exporting = false; if (!isFinishing && !isDestroyed) toast(message) }
    }
    override fun onSaveInstanceState(out: Bundle) { super.onSaveInstanceState(out); out.putString("pendingExport", pendingExport) }
    override fun onPause() { stopPlayback(); super.onPause() }
    private fun toast(message: String) { Toast.makeText(this, message, Toast.LENGTH_SHORT).show() }
}
