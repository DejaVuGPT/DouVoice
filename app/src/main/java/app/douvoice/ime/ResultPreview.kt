package app.douvoice.ime

import android.app.KeyguardManager
import android.content.Context
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.view.*
import android.widget.*

/** A non-focusable accessibility overlay. Never requests editor focus or writes a draft. */
internal class ResultPreview(private val c:Context,private val value:String,private val source:String?,
                             private val recovery:Boolean,private val dismiss:(ResultPreview)->Unit,
                             private val pinAction:(ResultPreview)->Unit, private val resized:(ResultPreview)->Unit) {
    private val en=source!=null
    private val h=Handler(Looper.getMainLooper())
    private val metrics=c.resources.displayMetrics
    private fun dp(x:Int)=(x*metrics.density+.5f).toInt()
    private val dark=c.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK==Configuration.UI_MODE_NIGHT_YES
    private val ink=if(dark)Palette.SURFACE else Palette.INK
    private val accent=if(dark)Palette.RECORDING_ACCENT else Palette.PRIMARY
    private val root=LinearLayout(c)
    private var expanded=false
    private var pinned=false
    private var pinBusy=false
    private var visibleBodyLimit=3
    private var moved=false
    private var owner:WindowManager?=null
    private val width=minOf(dp(320),metrics.widthPixels-dp(24)).coerceAtLeast(1)
    private val maxBody=(metrics.heightPixels-dp(210)).coerceIn(dp(56),dp(260))
    private var bodyLimit=maxBody
    private val p=WindowManager.LayoutParams(width,-2,WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
        WindowManager.LayoutParams.FLAG_SECURE,PixelFormat.TRANSLUCENT).apply {
            gravity=Gravity.TOP or Gravity.LEFT
            softInputMode=WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING
        }
    private fun text(s:String,size:Int,color:Int)=TextView(c).apply {
        text=s;textSize=size.toFloat();setTextColor(color);gravity=Gravity.CENTER_VERTICAL
        setLineSpacing(dp(2).toFloat(),1f)
    }
    private fun button(s:String,action:(TextView)->Unit)=text(s,14,accent).apply {
        gravity=Gravity.CENTER;minWidth=dp(48);minimumHeight=dp(48);setTypeface(null,Typeface.BOLD)
        setOnClickListener { if(locked())dismiss(this@ResultPreview) else action(this) }
    }
    private fun locked()=c.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked!=false
    private val body=text(value,if(en)18 else 16,ink)
    private val sourceView=source?.let { text(it,14,if(dark)Palette.ON_INK_MUTED else Palette.SECONDARY).apply { setPadding(0,dp(8),0,0) } }
    private val scroll=ScrollView(c)
    private fun layoutBody() {
        val content=scroll.getChildAt(0)
        content.measure(View.MeasureSpec.makeMeasureSpec((width-dp(32)).coerceAtLeast(1),View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED))
        scroll.layoutParams=LinearLayout.LayoutParams(-1,minOf(bodyLimit,content.measuredHeight))
    }
    private val expire=Runnable {dismiss(this@ResultPreview)}
    private fun resetTimer(){
        h.removeCallbacks(expire)
        val ms=if(pinned || pinBusy) 0L else Translate.previewMillis(en,recovery,expanded)
        if(ms>0)h.postDelayed(expire,ms)
    }
    private val read=button("再读一次") {
        if(EnglishSpeech.playing(value)) EnglishSpeech.stop() else EnglishSpeech.play(c,value)
        updateRead()
    }
    private fun updateRead(){read.text=if(EnglishSpeech.playing(value))"停止朗读" else "再读一次"}
    private val listener:()->Unit={updateRead()}
    private val pinButton=button("📌"){ if(!pinBusy)pinAction(this) }.apply {
        textSize=20f;setTextColor(0xFFC62828.toInt());alpha=.70f;contentDescription="临时固定文字"
    }
    private val fullButton=button("查看全文"){ b->
        expanded=!expanded
        applyBody()
        b.text=if(expanded)"收起全文" else "查看全文"
        scroll.scrollTo(0,0);layoutBody();update();resetTimer();resized(this)
    }
    private fun applyBody(){
        body.maxLines=if(expanded)Int.MAX_VALUE else visibleBodyLimit
        body.ellipsize=if(expanded)null else TextUtils.TruncateAt.END
        sourceView?.maxLines=if(expanded)Int.MAX_VALUE else 1
        sourceView?.ellipsize=if(expanded)null else TextUtils.TruncateAt.END
    }
    private fun isOverflow():Boolean {
        val contentWidth=(width-dp(32)).coerceAtLeast(1)
        var fullHeight=0
        var linesCut=false
        for(v in listOfNotNull(body,sourceView)){
            val full=text(v.text.toString(),16,ink)
            full.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,v.textSize)
            full.setPadding(v.paddingLeft,v.paddingTop,v.paddingRight,v.paddingBottom)
            full.measure(View.MeasureSpec.makeMeasureSpec(contentWidth,View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED))
            fullHeight+=full.measuredHeight
            linesCut=linesCut || full.lineCount>(if(v===body)visibleBodyLimit else 1)
        }
        return Preview64Rules.canExpand(linesCut,fullHeight,bodyLimit)
    }
    fun pinPending(value:Boolean){pinBusy=value;pinButton.isEnabled=!value;resetTimer()}
    fun setPinned(value:Boolean){
        pinned=value;pinPending(false);pinButton.alpha=if(value)1f else .70f
        pinButton.background=if(value)GradientDrawable().apply{setColor(0x22C62828);cornerRadius=dp(12).toFloat()} else null
        pinButton.contentDescription=if(value)"取消临时固定" else "临时固定文字"
        if(value){expanded=false;visibleBodyLimit=2;moved=false;applyBody();fullButton.text="查看全文"}
        resetTimer()
    }
    private fun refreshFullButton(){fullButton.visibility=if(expanded || isOverflow())View.VISIBLE else View.GONE}
    init {
        root.orientation=LinearLayout.VERTICAL
        root.setPadding(dp(16),0,dp(16),0)
        root.background=GradientDrawable().apply {
            cornerRadius=dp(20).toFloat();setColor(if(dark)0xF01A343A.toInt() else 0xF2F6FFFD.toInt())
            setStroke(dp(1),if(dark)0x44FFFFFF else 0x33116A5D)
        }
        root.elevation=dp(5).toFloat()
        val top=LinearLayout(c)
        val title=text(when {recovery->"未确认填入 · 可复制";en->"中文  →  English";else->"✓  语音记录"},14,accent)
        top.addView(pinButton,LinearLayout.LayoutParams(dp(48),dp(48)))
        top.addView(title,LinearLayout.LayoutParams(0,-1,1f))
        top.addView(button("×"){ if(en && EnglishSpeech.playing(value))EnglishSpeech.stop();dismiss(this@ResultPreview) }.apply {
            contentDescription="关闭";textSize=22f
        })
        root.addView(top,LinearLayout.LayoutParams(-1,dp(48)))
        title.setOnClickListener { resetTimer() }
        title.setOnTouchListener(object:View.OnTouchListener{
            var dx=0f;var dy=0f;var dragged=false
            override fun onTouch(v:View,e:MotionEvent):Boolean{
                when(e.actionMasked){
                    MotionEvent.ACTION_DOWN->{dragged=false;dx=e.rawX-p.x;dy=e.rawY-p.y;h.removeCallbacks(expire)}
                    MotionEvent.ACTION_MOVE->{dragged=true;moved=true;p.x=(e.rawX-dx).toInt();p.y=(e.rawY-dy).toInt();update()}
                    MotionEvent.ACTION_UP->if(dragged)resetTimer() else v.performClick()
                    MotionEvent.ACTION_CANCEL->resetTimer()
                }
                return true
            }
        })
        val content=LinearLayout(c).apply { orientation=LinearLayout.VERTICAL }
        applyBody()
        content.addView(body,LinearLayout.LayoutParams(-1,-2))
        sourceView?.let {content.addView(it)}
        scroll.addView(content)
        root.addView(scroll)
        layoutBody()
        val actions=LinearLayout(c)
        actions.addView(fullButton,LinearLayout.LayoutParams(0,-2,1f))
        if(en) actions.addView(read,LinearLayout.LayoutParams(0,-2,1f))
        refreshFullButton()
        actions.addView(button(if(en)"复制英文" else "复制"){ b->
            if(copyVoice(c,value)) {
                b.text="已复制";h.removeCallbacks(expire)
                if(!en && !pinned && !pinBusy)h.postDelayed(expire,1000)
                else h.postDelayed({b.text="复制英文"},1000)
            } else b.text="重试复制"
        },LinearLayout.LayoutParams(0,-2,1f))
        root.addView(actions)
    }
    private fun height():Int {
        root.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED))
        return root.measuredHeight
    }
    private fun clamp(){
        p.x=p.x.coerceIn(0,maxOf(0,metrics.widthPixels-width))
        p.y=p.y.coerceIn(dp(4),maxOf(dp(4),metrics.heightPixels-height()-dp(56)))
    }
    private fun update(){
        clamp()
        try {owner?.updateViewLayout(root,p)} catch(_:RuntimeException){dismiss(this@ResultPreview)}
    }
    fun show(w:WindowManager,a:WindowManager.LayoutParams) {
        if(pinned)return
        if(locked()){dismiss(this@ResultPreview);return}
        if(!moved){
            p.x=a.x+(a.width-width)/2
            p.y=if(a.y>height()+dp(16)) a.y-height()-dp(10) else a.y+a.height+dp(10)
        }
        if(owner!=null){if(!moved)update();return}
        clamp()
        try {
            w.addView(root,p);owner=w
            if(en){EnglishSpeech.listener=listener;updateRead()}
            root.alpha=0f;root.translationY=dp(6).toFloat()
            root.animate().alpha(1f).translationY(0f).setDuration(160).start()
            resetTimer()
        }catch(_:RuntimeException){dismiss(this@ResultPreview)}
    }
    /** Place two compact independent cards without obscuring the active recorder. */
    fun showPinned(w:WindowManager,top:Int):Int{
        if(!pinned || locked())return 0
        bodyLimit=minOf(maxBody,(metrics.heightPixels/2-dp(148)).coerceAtLeast(dp(30)))
        layoutBody();refreshFullButton()
        if(!moved){p.x=metrics.widthPixels-width-dp(8);p.y=top}
        clamp()
        if(owner!=null)update() else try{
            w.addView(root,p);owner=w
            root.alpha=1f;root.translationY=0f
            if(en){EnglishSpeech.listener=listener;updateRead()}
        }catch(_:RuntimeException){dismiss(this)}
        return height()
    }
    fun suspendCard(){
        h.removeCallbacks(expire)
        if(EnglishSpeech.listener===listener)EnglishSpeech.listener=null
        runCatching{owner?.removeViewImmediate(root)}
        owner=null
    }
    fun close(){
        h.removeCallbacksAndMessages(null)
        if(EnglishSpeech.listener===listener)EnglishSpeech.listener=null
        runCatching{owner?.removeViewImmediate(root)}
        owner=null
    }
}
