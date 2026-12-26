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
        private val NAME = Regex("[0-9]{8}-[0-9]{6}-[0-9]{3}(?:\\.m4a|-interrupted\\.wav)")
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

    private val frost by lazy { Frost(this) }
    private var files = emptyArray<File>()
    private var player: MediaPlayer? = null
    private var current: String? = null
    private var pendingExport: String? = null
    private var preparing = false
    private var exporting = false
    @Volatile private var replayWorker:Thread?=null
    private val replayToken=java.util.concurrent.atomic.AtomicInteger()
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
        frost.style(this,label=="播放" || label=="停止",label=="删除")
        setOnClickListener { action() }
    }

    public override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        pendingExport = state?.getString("pendingExport")
        val root = vertical()
        root.background=frost.backdrop()
        root.setPadding(dp(16), dp(8), dp(16), dp(8))
        root.setOnApplyWindowInsetsListener { view, insets ->
            if (Build.VERSION.SDK_INT >= 30) {
                val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                view.setPadding(dp(16) + bars.left, dp(8) + bars.top, dp(16) + bars.right, dp(8) + bars.bottom)
            }
            insets
        }
        if (Build.VERSION.SDK_INT < 30) root.fitsSystemWindows = true
        root.addView(LinearLayout(this).apply{
            gravity=Gravity.CENTER_VERTICAL
            addView(button("‹",::finish).apply{
                textSize=28f;contentDescription="返回";background=frost.press(frost.surface(24))
            },LinearLayout.LayoutParams(dp(48),dp(48)))
            addView(this@LocalRecordLibrary.text("本地录音",24,INK).apply{
                setTypeface(null,Typeface.BOLD);isAccessibilityHeading=true;setPadding(dp(12),0,0,0)
            })
        })
        root.addView(button("开始录音"){
            startActivity(Intent(this,LocalRecordActivity::class.java).putExtra("fromLibrary",true))
        },LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(16)})
        root.addView(text("录音只保存在本机，不会自动上传或转写。",14,MUTED).apply{
            setPadding(dp(4),dp(16),dp(4),dp(12))
        })
        notice = text("", 14, MUTED).apply {
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            background=frost.surface();setPadding(dp(18),dp(20),dp(18),dp(20));setLineSpacing(dp(5).toFloat(),1f);gravity=Gravity.CENTER;setTextColor(INK);textSize=16f
        }
        root.addView(notice,LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=dp(12)})
        val list = ListView(this).apply {
            frost.cardList(this)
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
        notice.setCompoundDrawablesWithIntrinsicBounds(0,if(files.isEmpty()) R.drawable.memo_wave else 0,0,0)
        notice.compoundDrawablePadding=dp(10)
        notice.text = if (files.isEmpty()) "还没有本地录音\n\n点上方「开始录音」。\n结束后点「保存到手机」。"
            else "${files.size} 条录音 · 可导出音频到系统文件"
        adapter.notifyDataSetChanged()
    }

    private fun row(file: File): View {
        val name = file.name
        val time = title(name) + if(name.endsWith("-interrupted.wav")) " · 录音中断" else ""
        val card = vertical()
        card.background = frost.surface()
        card.clipToOutline=true
        card.setPadding(dp(14), dp(16), dp(14), dp(14))
        card.addView(text(time, 17, INK).apply { setTypeface(null, Typeface.BOLD) })
        card.addView(text(name.substringAfterLast(".").uppercase()+"   ·   "+android.text.format.Formatter.formatFileSize(this,file.length()),13,MUTED).apply{setPadding(0,dp(4),0,dp(12))})
        val actions = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        card.addView(actions)
        val playback = if (name != current) "播放" else if (preparing) "取消播放" else "停止"
        addAction(actions, playback, time) { if (name == current) stopPlayback() else play(name) }
        addAction(actions, "导出", time) { export(name) }
        if(name.endsWith("-interrupted.wav")) {
            card.addView(button("重新转写"){confirmReplay(name)})
            val partial=File(folder(),name+".txt")
            if(partial.isFile) card.addView(button("查看已确认转写"){
                AlertDialog.Builder(this).setTitle("中断前已确认文字").setMessage(runCatching{partial.readText()}.getOrDefault("无法读取")).setPositiveButton("关闭",null).show()
            })
        }
        addAction(actions, "删除", time) { confirmDelete(name) }
        return card
    }
    private fun addAction(row: LinearLayout, title: String, time: String, action: () -> Unit) {
        val item = button(title, action).apply { contentDescription = "$title，$time 的录音" }
        row.addView(item, LinearLayout.LayoutParams(0, -2, 1f).apply{if(row.childCount>0)marginStart=dp(6)})
    }
    private fun confirmReplay(name:String) {
        if(replayWorker!=null) {toast("已有转写任务");return}
        val snapshot=SessionConfig(Setup.prefs(this).all)
        if(!snapshot.getBoolean("cloud",false) || !Echo.valid(snapshot.getString("asr",Setup.WH),
            snapshot.getString("am","whisper-1"),snapshot.getString("ak",""))) {
            toast("请先配置云端转写服务");return
        }
        val file=resolve(name)?:return
        AlertDialog.Builder(this).setTitle("重新转写这段录音？")
            .setMessage("仅此录音会发送到你当前配置的语音识别服务。识别结果保存到语音记录，不自动填字。")
            .setNegativeButton("取消",null).setPositiveButton("转写"){_,_->replay(file,snapshot)}.show()
    }
    private fun replay(file:File,snapshot:SessionConfig) {
        val token=replayToken.incrementAndGet()
        val dialog=AlertDialog.Builder(this).setMessage("正在重新转写… 原录音不变")
            .setNegativeButton("取消"){d,_->d.cancel()}.setOnCancelListener{replayToken.incrementAndGet();replayWorker?.interrupt()}.show()
        val worker=Thread({
            var out:String?=null
            try {
                snapshot.audio(cacheDir).use { audio ->
                    FileInputStream(file).use { input ->
                        val header=ByteArray(44)
                        java.io.DataInputStream(input).readFully(header)
                        val bytes=java.nio.ByteBuffer.wrap(header).order(java.nio.ByteOrder.LITTLE_ENDIAN)
                        if(bytes.getInt(0)!=0x46464952 || bytes.getInt(8)!=0x45564157 || bytes.getInt(12)!=0x20746d66 ||
                            bytes.getInt(16)!=16 || bytes.getShort(20).toInt()!=1 || bytes.getShort(22).toInt()!=1 ||
                            bytes.getInt(24)!=16000 || bytes.getShort(34).toInt()!=16 || bytes.getInt(36)!=0x61746164)
                            throw IOException("Unsupported WAV")
                        val size=bytes.getInt(40).toLong() and 0xffffffffL
                        if(size<=0 || size%2!=0L || size!=file.length()-44)throw IOException("Incomplete WAV")
                        val buf=ByteArray(32000);var left=size
                        val src=java.io.DataInputStream(input)
                        while(left>0) {
                            if(Thread.currentThread().isInterrupted || token!=replayToken.get())throw java.io.InterruptedIOException()
                            val n=minOf(left,buf.size.toLong()).toInt()
                            src.readFully(buf,0,n);audio.append(buf,n);left-=n
                        }
                        out=audio.result()
                    }
                }
            } catch(_:Exception) {}
            runOnUiThread {
                replayWorker=null
                if(isDestroyed || isFinishing)return@runOnUiThread
                dialog.dismiss()
                if(token!=replayToken.get())return@runOnUiThread
                val text=out.orEmpty().trim()
                if(text.isEmpty())toast("重新转写未完成，原录音仍保留")
                else {
                    VoiceBook.begin(this,text)
                    AlertDialog.Builder(this).setTitle("转写完成").setMessage(text).setPositiveButton("关闭",null)
                        .setNeutralButton("复制"){_,_->copyVoice(this,text)}.show()
                }
            }
        },"saved-recording-transcribe")
        replayWorker=worker
        worker.start()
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
        if (exporting || replayWorker!=null) { toast("录音任务正在处理，请稍候"); return }
        AlertDialog.Builder(this).setTitle("删除这条录音？").setMessage("删除豆豆语音内的录音，不影响已导出的副本。")
            .setNegativeButton("取消", null).setPositiveButton("删除") { _, _ ->
                if (name == current) stopPlayback()
                if (resolve(name)?.delete() != true) toast("无法删除这条录音") else File(folder(),name+".txt").delete()
                reload()
            }.show()
    }
    private fun export(name: String) {
        if (exporting || pendingExport != null) { toast("已有导出任务"); return }
        if (resolve(name) == null) { toast("找不到该录音"); return }
        stopPlayback()
        val out = Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
            .setType(if(name.endsWith(".wav")) "audio/wav" else "audio/mp4").putExtra(Intent.EXTRA_TITLE, "DouVoice-$name")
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
    override fun onPause() {stopPlayback();replayToken.incrementAndGet();replayWorker?.interrupt();super.onPause()}
    private fun toast(message: String) { Toast.makeText(this, message, Toast.LENGTH_SHORT).show() }
}
