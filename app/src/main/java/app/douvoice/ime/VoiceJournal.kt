package app.douvoice.ime

import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageManager
import java.net.SocketTimeoutException
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

object VoiceJournal {
    enum class Step { CAPTURE, TRANSCRIBE, POLISH, INSERT, RETRY, TOTAL, CONNECT, RESPONSE_WAIT, RESTORE, WRITE, TRANSLATE, STORAGE, SPEECH, ASR_LINK, POLISH_LINK, POLISH_PLAN }
    enum class Reason {
        OVERLAY_CARD, VISIBLE_CARD, CARD_NOT_OPEN, MIC_PERMISSION, MIC_FAILED, CAPTURE_LOST, TOO_SHORT, NO_OFFLINE_SERVICE, ASR_SETTINGS,
        ASR_OFFLINE_ERROR, ASR_FAILED, EMPTY_TRANSCRIPT, TIMEOUT, NETWORK, RECONNECTING, RETRY_EXPIRED,
        ASR_CONNECT_TIMEOUT, ASR_SEND_STALLED, ASR_READY_TIMEOUT, ASR_FINISH_ACK_TIMEOUT, ASR_UNEXPECTED_FINISH, CHUNK_COUNT, REASONING_DEFAULT, REASONING_NONE, REASONING_LOW, REASONING_MEDIUM, REASONING_HIGH, REASONING_MAX, REASONING_XHIGH, REASONING_ENABLED, COMPLETED, POLISH_APPLIED, RETRY_ASR, RETRY_POLISH, POLISH_OFF, SHORT_REPLY, POLISH_SETTINGS,
        POLISH_UNCHANGED, POLISH_UNCHANGED_ROUGH, EMPTY_RESPONSE, AUTH, NOT_FOUND, LIMIT, HTTP, RESPONSE, GUARDED_NUMBER, UNUTTERED_TERMS,
        CANCELLED, INTERRUPTED, TARGET_CHANGED, TARGET_UNAVAILABLE, INPUT_REJECTED, WINDOW_PENDING,
        WRITE_REQUESTED, WRITE_CONFIRMED, WRITE_EMPTY, POLISH_INCOMPLETE, STORAGE_FAILURE, VOICE_UNAVAILABLE, SPEECH_FAILURE
    }

    private val next = AtomicLong(System.currentTimeMillis())
    private const val CAP = 1000

    @JvmStatic fun task(): Long = next.incrementAndGet()
    @JvmStatic fun prefs(c: Context): SharedPreferences = c.getSharedPreferences("diagnostics", Context.MODE_PRIVATE)
    @JvmStatic fun code(n: Int): Int = if (n in 100..599 || n in 1..15) n else 0
    @JvmStatic fun from(e: Exception): Reason = when (e) {
        is Net.HttpError -> when (e.code) {
            401, 403 -> Reason.AUTH
            404 -> Reason.NOT_FOUND
            429 -> Reason.LIMIT
            else -> Reason.HTTP
        }
        is Net.IncompletePolish -> Reason.POLISH_INCOMPLETE
        is Net.ResponseTooLarge -> Reason.RESPONSE
        is EchoPolishError.UnutteredTerms -> Reason.UNUTTERED_TERMS
        is EchoPolishError -> Reason.RESPONSE
        is Echo.UnexpectedFinish -> Reason.ASR_UNEXPECTED_FINISH
        is Echo.AsrStalled -> when(e.phase){
            "connect_timeout"->Reason.ASR_CONNECT_TIMEOUT; "send_stalled"->Reason.ASR_SEND_STALLED; "ready_timeout"->Reason.ASR_READY_TIMEOUT; else->Reason.ASR_FINISH_ACK_TIMEOUT
        }
        is SocketTimeoutException -> Reason.TIMEOUT
        is IOException -> Reason.NETWORK
        else -> Reason.RESPONSE
    }
    @JvmStatic fun code(e: Exception): Int = if (e is Net.HttpError) code(e.code) else 0

    internal fun localFailure(c:Context,reason:Reason) {
        val step=if(reason==Reason.STORAGE_FAILURE) Step.STORAGE else Step.SPEECH
        add(c,task(),false,step,reason,0)
    }

    @JvmStatic @JvmOverloads
    fun add(c: Context, id: Long, bubble: Boolean, step: Step, reason: Reason?, n: Int, elapsed: Long = -1, memo:Boolean=false) =
        synchronized(VoiceJournal::class.java) {
            if (id <= 0 || reason == null) return@synchronized
            val p = prefs(c)
            val entry=when(step){Step.STORAGE,Step.SPEECH->"本机";else->if(memo)"语音备忘" else if(bubble)"悬浮球" else "键盘"}
            val row = "${System.currentTimeMillis()}\t$id\t$entry\t${step.name}\t${reason.name}\t${code(n)}" +
                (if (elapsed < 0) "" else "\t$elapsed")
            p.edit().putString("events", append(row, p.getString("events", "").orEmpty())).apply()
        }

    @JvmStatic
    fun append(row: String, old: String): String = buildString(row.length+old.length+1) {
        append(row)
        var end = old.length
        while (end>0 && old[end-1]=='\n') end--
        var at = -1
        for (i in 1 until CAP) {
            at = old.indexOf('\n',at+1)
            if (at<0 || at>=end) break
            if (i==CAP-1) end=at
        }
        if (end>0) append('\n').append(old,0,end)
    }

    @JvmStatic fun clear(c: Context) = synchronized(VoiceJournal::class.java) {
        prefs(c).edit().remove("events").apply()
    }

    @JvmStatic fun report(c: Context): String {
        val version = try {
            c.packageManager.getPackageInfo(c.packageName, 0).versionName?.takeIf { it.isNotEmpty() } ?: BuildConfig.VERSION_NAME
        } catch (_: PackageManager.NameNotFoundException) { BuildConfig.VERSION_NAME }
        return report(prefs(c).getString("events", "").orEmpty(),
            "$version (${BuildConfig.VERSION_CODE}) · "+(if(BuildConfig.FLAVOR=="ocr")"Plus" else "常规")+" · Android API "+android.os.Build.VERSION.SDK_INT)
    }

    @JvmStatic fun polishSummary(events: String): String {
        var applied = 0
        var unchanged = 0
        var fallback = 0
        var skipped = 0
        var interrupted = 0
        val seen = HashSet<String>()
        for (row in events.split('\n')) {
            val cols = row.split('\t')
            if (cols.size < 6 || cols[3] != "POLISH" || !seen.add(cols[1])) continue
            when (cols[4]) {
                "POLISH_APPLIED" -> applied++
                "POLISH_UNCHANGED" -> unchanged++
                "POLISH_OFF", "SHORT_REPLY", "POLISH_SETTINGS" -> skipped++
                "CANCELLED", "INTERRUPTED", "TARGET_CHANGED" -> interrupted++
                "TIMEOUT", "NETWORK", "RESPONSE", "AUTH", "NOT_FOUND", "LIMIT", "HTTP",
                "EMPTY_RESPONSE", "GUARDED_NUMBER", "UNUTTERED_TERMS", "POLISH_INCOMPLETE", "POLISH_UNCHANGED_ROUGH" -> fallback++
            }
        }
        val attempted = applied + unchanged + fallback
        val english = translateSummary(events)
        if (attempted + skipped + interrupted == 0) return if (english.isEmpty()) "最近记录暂无润色结果。" else english
        return "最近保留记录：AI 润色完成 $applied，AI 检查无须修改 $unchanged，AI 异常未完成 $fallback" +
            "（$fallback/$attempted 次已结束的 AI 润色）；未走 AI $skipped，中止或切换目标 $interrupted。" +
            (if (english.isEmpty()) "" else "\n$english")
    }

    /** English translation runs; empty when there are none. */
    @JvmStatic fun translateSummary(events: String): String {
        var done = 0; var failed = 0; var notReady = 0; var interrupted = 0
        val seen = HashSet<String>()
        for (row in events.split('\n')) {
            val cols = row.split('\t')
            if (cols.size < 6 || cols[3] != "TRANSLATE" || !seen.add(cols[1])) continue
            when (cols[4]) {
                "POLISH_APPLIED", "POLISH_UNCHANGED" -> done++
                "POLISH_SETTINGS" -> notReady++
                "CANCELLED", "INTERRUPTED", "TARGET_CHANGED" -> interrupted++
                else -> failed++
            }
        }
        if (done + failed + notReady + interrupted == 0) return ""
        return "英文直译：完成 $done，失败未填入 $failed，AI 未就绪未启动 $notReady，中止 $interrupted。"
    }

    @JvmStatic fun report(events: String, version: String): String = buildString {
        append("豆豆语音诊断 / ").append(version)
        append("\n仅设备内记录；不含音频、转写文字、密钥或输入应用。\n").append(polishSummary(events))
        append("\n\n时间（手机当地时间） | 任务 | 入口 | 阶段 | 状态 | 代码 | 耗时\n")
        if (events.isEmpty()) { append("暂无诊断记录。"); return@buildString }
        val format = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT)
        for (row in events.split('\n')) {
            val cols = row.split('\t')
            if (cols.size != 6 && cols.size != 7) continue
            try {
                val step = Step.valueOf(cols[3])
                val reason = Reason.valueOf(cols[4])
                val stamp=cols[0].toLong()
                val task=cols[1].toLong()
                val n = code(cols[5].toInt())
                val elapsed=if(cols.size==7)maxOf(0L,cols[6].toLong()) else null
                append(format.format(Date(stamp))).append(" | ").append(task).append(" | ")
                    .append(when(cols[2]){"语音备忘"->"语音备忘";"悬浮球"->"悬浮球";"本机"->"本机";else->"键盘"}).append(" | ")
                    .append(label(step)).append(" | ").append(label(step, reason))
                if (elapsed!=null) append(" | ").append(if (n == 0) "–" else n).append(" | ")
                    .append(elapsed).append(" ms")
                else if (n != 0) append(" | ").append(n)
                append('\n')
            } catch (_: IllegalArgumentException) {}
        }
    }

    @JvmStatic fun label(step: Step): String = when (step) {
        Step.CAPTURE -> "录音"; Step.TRANSCRIBE -> "转写"; Step.POLISH -> "润色"
        Step.RESTORE -> "恢复输入框"; Step.WRITE -> "提交文字"
        Step.CONNECT -> "润色建立连接"; Step.RESPONSE_WAIT -> "润色发送至响应头"
        Step.RETRY -> "网络重试"; Step.TOTAL -> "全流程"; Step.INSERT -> "填字"
        Step.STORAGE -> "记录存储"; Step.SPEECH -> "英文朗读"
        Step.TRANSLATE -> "英文直译"
        Step.ASR_LINK -> "识别连接"
        Step.POLISH_LINK -> "润色连接及恢复"
        Step.POLISH_PLAN -> "润色请求"
    }

    @JvmStatic fun label(step: Step, reason: Reason): String {
        if (step == Step.TRANSLATE) return when (reason) {
            Reason.POLISH_APPLIED -> "英文直译完成"
            Reason.POLISH_UNCHANGED -> "英文直译完成 · 与原文相同"
            Reason.POLISH_SETTINGS -> "英文直译未启动 · AI 未就绪"
            Reason.CANCELLED, Reason.INTERRUPTED, Reason.TARGET_CHANGED, Reason.TARGET_UNAVAILABLE -> label(reason)
            Reason.EMPTY_TRANSCRIPT -> "英文直译未填入 · ${label(reason)}"
            else -> "英文直译失败·未填入 · ${label(reason)}"
        }
        if (step != Step.POLISH) return label(reason)
        return when (reason) {
            Reason.SHORT_REPLY -> "本地整理完成 · 常用短句"
            Reason.POLISH_SETTINGS -> "未填入 · AI 配置不完整"
            Reason.POLISH_UNCHANGED -> "AI 检查无须修改"
            Reason.TIMEOUT, Reason.EMPTY_RESPONSE, Reason.AUTH, Reason.NOT_FOUND, Reason.LIMIT, Reason.HTTP,
            Reason.NETWORK, Reason.RESPONSE, Reason.GUARDED_NUMBER, Reason.UNUTTERED_TERMS, Reason.POLISH_INCOMPLETE -> "AI 异常 · ${label(reason)}"
            else -> label(reason)
        }
    }

    @JvmStatic fun label(r: Reason): String = when (r) {
        Reason.STORAGE_FAILURE -> "语音记录读写失败"
        Reason.VOICE_UNAVAILABLE -> "英语语音或引擎不可用"
        Reason.SPEECH_FAILURE -> "朗读播放失败"
        Reason.OVERLAY_CARD -> "原输入窗口悬浮录音"
        Reason.VISIBLE_CARD -> "前台兼容录音"
        Reason.ASR_CONNECT_TIMEOUT -> "建连超时"; Reason.ASR_SEND_STALLED -> "音频发送停滞"; Reason.ASR_READY_TIMEOUT -> "识别未就绪"; Reason.ASR_FINISH_ACK_TIMEOUT -> "收尾确认超时"; Reason.ASR_UNEXPECTED_FINISH -> "未请求提前结束";
        Reason.CHUNK_COUNT -> "分块数（值）"; Reason.REASONING_DEFAULT -> "服务商默认推理"; Reason.REASONING_NONE -> "关闭推理"; Reason.REASONING_LOW -> "low"; Reason.REASONING_MEDIUM -> "medium"; Reason.REASONING_HIGH -> "high"; Reason.REASONING_MAX -> "max"; Reason.REASONING_XHIGH -> "xhigh"; Reason.REASONING_ENABLED -> "启用推理";
        Reason.COMPLETED -> "完成"; Reason.POLISH_APPLIED -> "AI 润色完成"
        Reason.RETRY_ASR -> "转写重试（本次尝试）"; Reason.RETRY_POLISH -> "润色重试（本次尝试）"
        Reason.CARD_NOT_OPEN -> "录音卡未打开"; Reason.MIC_PERMISSION -> "麦克风未授权"
        Reason.MIC_FAILED -> "录音失败"; Reason.CAPTURE_LOST -> "麦克风采集中断"; Reason.TOO_SHORT -> "录音太短"
        Reason.NO_OFFLINE_SERVICE -> "系统离线识别不可用"; Reason.ASR_SETTINGS -> "转写未配置"
        Reason.ASR_OFFLINE_ERROR -> "系统离线识别报错"; Reason.ASR_FAILED -> "转写失败"
        Reason.EMPTY_TRANSCRIPT -> "未识别到有效文字"; Reason.TIMEOUT -> "超时"; Reason.NETWORK -> "连接异常"
        Reason.RECONNECTING -> "连接中断，尝试重连"; Reason.RETRY_EXPIRED -> "等待重试超时"
        Reason.POLISH_OFF -> "润色关闭，跳过"; Reason.SHORT_REPLY -> "常用短句，本地整理"
        Reason.POLISH_SETTINGS -> "润色配置不完整，保留原文"; Reason.POLISH_UNCHANGED -> "AI 已检查，未改动"
        Reason.POLISH_UNCHANGED_ROUGH -> "AI 原样返回口语稿，未自动填字"
        Reason.EMPTY_RESPONSE -> "接口返回空白"; Reason.AUTH -> "接口鉴权失败"; Reason.LIMIT -> "接口限流或额度不足"
        Reason.NOT_FOUND -> "接口地址或模型不存在"; Reason.HTTP -> "接口请求失败"; Reason.RESPONSE -> "接口处理出错"
        Reason.POLISH_INCOMPLETE -> "润色返回不完整，保留完整转写"; Reason.GUARDED_NUMBER -> "数字或否定词校验未通过"
        Reason.UNUTTERED_TERMS -> "疑似新增未口述术语，未填字"
        Reason.CANCELLED -> "手动取消"; Reason.INTERRUPTED -> "流程中止，未填入"
        Reason.WINDOW_PENDING -> "原窗口尚未恢复"; Reason.WRITE_CONFIRMED -> "已确认填入"
        Reason.WRITE_REQUESTED -> "已请求填字，未核实"; Reason.WRITE_EMPTY -> "请求后输入框仍为空"
        Reason.TARGET_CHANGED -> "原输入目标已变更"; Reason.TARGET_UNAVAILABLE -> "没有可用的输入框"
        Reason.INPUT_REJECTED -> "输入框未接收"
    }
}
