package app.douvoice.ime

import android.app.AlertDialog
import android.content.*
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.*
import android.text.*
import android.view.*
import android.widget.*
import java.text.SimpleDateFormat
import java.util.*

internal fun copyVoice(c:Context,text:String):Boolean {
    val clip=ClipData.newPlainText("豆豆语音",text)
    clip.description.extras=PersistableBundle().apply {
        putBoolean("android.content.extra.IS_SENSITIVE",true)
    }
    return try {
        c.getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(clip)
        if(Build.VERSION.SDK_INT<33) Toast.makeText(c,"已复制",Toast.LENGTH_SHORT).show()
        true
    } catch(_:RuntimeException) {
        Toast.makeText(c,"系统未接受复制，请从语音记录中重试",Toast.LENGTH_SHORT).show()
        false
    }
}

internal class BookHome(private val c:Setup,private val mode:Int) {
    private fun dp(v:Int)=(v*c.resources.displayMetrics.density+.5f).toInt()
    private fun row(vertical:Boolean=false)=LinearLayout(c).apply {
        orientation=if(vertical) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
        gravity=Gravity.CENTER_VERTICAL
    }
    private fun label(s:String,size:Int=15,color:Int=Palette.INK,bold:Boolean=false)=TextView(c).apply {
        text=s; textSize=size.toFloat(); setTextColor(color)
        if(bold) setTypeface(null,Typeface.BOLD)
        gravity=Gravity.CENTER_VERTICAL
    }
    private fun LinearLayout.flex(v:View)=addView(v,LinearLayout.LayoutParams(0,-2,1f))
    private fun link(s:String,action:()->Unit)=label(s,14,Palette.PRIMARY,true).apply {
        gravity=Gravity.CENTER; minHeight=dp(48);minWidth=dp(48)
        setPadding(dp(7),0,dp(7),0)
        setOnClickListener { action() }
    }
    private fun card()=GradientDrawable().apply { setColor(Palette.SURFACE);cornerRadius=dp(17).toFloat() }
    private val rows=ArrayList<Any>()
    private val list=ListView(c)
    private val date=SimpleDateFormat("M月d日  HH:mm",Locale.CHINA)
    private var query=""
    private var limit=100
    private var recentExpanded=Setup.prefs(c).getBoolean("homeRecentExpanded",false)
    private var recentPage=Setup.prefs(c).getInt("homeRecentPage",0)
    private var jumpToRecent=false
    private data class PageFooter(val page:Int,val total:Int)
    private fun page(index:Int){
        recentPage=index
        Setup.prefs(c).edit().putInt("homeRecentPage",recentPage).apply()
        jumpToRecent=true;refresh()
    }
    @Volatile private var serial=0
    private var live=false
    private val reload:()->Unit={ refresh() }
    private val handler=Handler(Looper.getMainLooper())
    private val searchTask=Runnable { refresh() }
    private fun open(panel:String){
        val i=Intent(c,Setup::class.java).putExtra("panel",panel)
        if(panel=="settings" && mode==3)c.startActivityForResult(i.putExtra("fromRecords",true),64)
        else c.startActivity(i)
    }
    private fun alive()=!c.isFinishing && !c.isDestroyed
    private fun full(n:Note,show:(Note)->Unit)=VoiceBook.full(c,n.id){ if(live && alive()) show(it) }
    private var editing:EditText?=null
    private var editId:Long?=null
    private var saving=false
    private var modelCall:PolishCall?=null
    private var progress:AlertDialog?=null
    fun remember(out:Bundle) {
        if(!saving) editing?.let {
            out.putString("noteDraft",it.text.toString())
            out.putLong("noteRow",editId?:0)
        }
    }
    fun restore(state:Bundle?) {
        val value=state?.getString("noteDraft")?:return
        val id=state.getLong("noteRow")
        edit(if(id>0) Note(id,0,value,false,false,false) else null,value)
    }
    private fun edit(n:Note?,initial:String=n?.body.orEmpty()) {
        editId=n?.id
        val field=EditText(c).apply {
            setText(initial);minLines=4;maxLines=12;gravity=Gravity.TOP
            setPadding(dp(22),dp(12),dp(22),dp(12));hint="记下你的想法"
            inputType=InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        }
        val d=AlertDialog.Builder(c).setTitle(if(n==null)"新建记录" else "编辑记录")
            .setView(field).setNegativeButton("取消",null).setPositiveButton("保存并长期保留",null).show()
        editing=field
        d.setOnDismissListener { if(editing===field) editing=null }
        d.getButton(-1).setOnClickListener { b ->
            val text=field.text.toString().trim()
            if(text.isBlank()){ field.error="请输入内容";return@setOnClickListener }
            if(saving)return@setOnClickListener
            saving=true
            fun enable(on:Boolean){
                b.isEnabled=on;field.isEnabled=on;d.getButton(-2).isEnabled=on;d.setCancelable(on)
            }
            enable(false)
            VoiceBook.save(c,editId,text,{saving=false;if(alive())enable(true)}, if(n!=null && text!=initial)VoiceBook.EditLearning(n.body,initial) else null) { saved ->
                saving=false
                if(alive()){
                    if(saved)d.dismiss() else {
                        editId=null;enable(true);field.error="原记录已移除，内容仍在，可另存"
                        d.getButton(-1).text="另存为新记录"
                    }
                }
            }
        }
    }
    private fun transform(n:Note,en:Boolean) {
        if(modelCall!=null)return
        val session=SessionConfig(Setup.prefs(c).all)
        if(!session.enabled || !session.configured){
            Toast.makeText(c,"请在设置中配置并启用 AI 润色",Toast.LENGTH_LONG).show()
            return
        }
        val call=PolishCall()
        modelCall=call
        val dialog=AlertDialog.Builder(c).setMessage(if(en)"正在翻译…" else "正在润色…")
            .setNegativeButton("取消"){d,_->d.cancel()}.setOnCancelListener{if(modelCall===call){modelCall=null;progress=null};call.cancel()}.show()
        progress=dialog
        Thread {
            val r=session.process(if(en) n.body else n.raw.ifBlank { n.body },null,null,call,en)
            handler.post {
                if(alive())dialog.dismiss()
                if(!live || !alive() || modelCall!==call)return@post
                modelCall=null
                progress=null
                if(!r.fill || (!en && r.why!=VoiceJournal.Reason.POLISH_APPLIED)){
                    Toast.makeText(c,if(r.fill)r.status else if(en) "翻译未完成，原文已保留" else "润色未完成，原文已保留",Toast.LENGTH_LONG).show()
                    return@post
                }
                val preview=AlertDialog.Builder(c).setTitle(if(en)"英文译文" else "润色结果").setMessage(r.text)
                    .setPositiveButton("另存"){_,_->edit(null,r.text)}
                    .setNegativeButton("复制"){_,_->copyVoice(c,r.text)}
                if(en)preview.setNeutralButton("朗读"){_,_->EnglishSpeech.play(c,r.text)}
                else preview.setNeutralButton("编辑原记录"){_,_->edit(n,r.text)}
                preview.show()
            }
        }.start()
    }
    private fun menu(n:Note) {
        val choices=linkedMapOf<String,()->Unit>("复制" to {copyVoice(c,n.body)})
        if(!n.kept) choices["长期保留"]={ VoiceBook.action(c,n.id,VoiceBook.Action.KEEP) }
        if(n.kept && !n.plan && !n.everPinned) choices["取消长期保留"]={
            AlertDialog.Builder(c).setMessage("取消后按原时间排序，超过最近 100 条的记录可能立即清除。").setPositiveButton("继续"){_,_->VoiceBook.action(c,n.id,VoiceBook.Action.UNKEEP)}.setNegativeButton("取消",null).show()
        }
        choices["编辑"]={edit(n)}
        if(!n.plan) choices["加入计划"]={VoiceBook.action(c,n.id,VoiceBook.Action.PLAN)}
        if(n.plan) choices["移到计划顶部"]={VoiceBook.action(c,n.id,VoiceBook.Action.TOP)}
        choices["重新润色"]={transform(n,false)}
        choices["翻译成英文"]={transform(n,true)}
        choices["英文朗读"]={EnglishSpeech.play(c,n.body)}
        if(n.plan) choices["移出计划，保留记录"]={ VoiceBook.action(c,n.id,VoiceBook.Action.REMOVE) }
        if(n.raw.isNotBlank() || n.modelBody.isNotBlank()) choices["查看原始文字"]={
            val raw=n.raw.ifBlank{n.body}
            val versions=if(n.modelBody.isNotBlank()) "原始转写\n"+raw+"\n\n输入法初稿\n"+n.modelBody+"\n\n当前保存文字\n"+n.body else raw
            AlertDialog.Builder(c).setTitle("文字版本").setMessage(versions).setPositiveButton("复制原文"){_,_->copyVoice(c,raw)}.setNegativeButton("关闭",null).show()
        }
        choices["分享"]={ c.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,n.body),"分享文字")) }
        choices["删除"]={
            AlertDialog.Builder(c).setMessage("删除这条记录及对应计划？").setPositiveButton("删除"){_,_->VoiceBook.action(c,n.id,VoiceBook.Action.DELETE)}.setNegativeButton("取消",null).show()
        }
        AlertDialog.Builder(c).setItems(choices.keys.toTypedArray()){_,i->choices.values.elementAt(i)()}.show()
    }
    private fun show(n:Note) {
        AlertDialog.Builder(c).setTitle("语音记录").setMessage(n.body)
            .setPositiveButton("关闭",null).setNeutralButton("复制"){_,_->copyVoice(c,n.body)}
            .setNegativeButton("编辑"){_,_->edit(n)}.show()
    }
    private inner class Tile:LinearLayout(c) {
        val stamp=label("",13,Palette.SECONDARY)
        val body=label("",16)
        val more=link("•••"){}.apply { contentDescription="更多记录操作" }
        val keptLabel=label("",13,0xFFC62828.toInt(),true)
        init {
            orientation=VERTICAL; background=card();setPadding(dp(14),0,dp(12),dp(10))
            addView(row().apply { flex(stamp);addView(keptLabel);addView(more) })
            body.maxLines=3;body.ellipsize=TextUtils.TruncateAt.END;body.setLineSpacing(dp(3).toFloat(),1f)
            addView(body,LayoutParams(-1,-2))
        }
        fun bind(n:Note) {
            stamp.text=date.format(Date(n.time))+if(n.kept && !n.everPinned)"  ·  已保留" else ""
            keptLabel.text=if(n.everPinned)if(Bubble.instance?.isPinned(n.id)==true)"📌 置顶" else "📌 曾置顶" else "";keptLabel.visibility=if(n.everPinned)View.VISIBLE else View.GONE
            body.text=n.body
            body.setOnClickListener { full(n){ show(it) } }
            body.setOnLongClickListener { full(n){copyVoice(c,it.body)};true }

            more.setOnClickListener { full(n){ menu(it) } }
        }
    }
    private val adapter=object:BaseAdapter(){
        override fun getCount()=rows.size
        override fun getItem(i:Int)=rows[i]
        override fun getItemId(i:Int)=i.toLong()
        override fun getViewTypeCount()=3
        override fun getItemViewType(i:Int)=when(rows[i]){is Note->0;is Pair<*,*>->1;else->2}
        override fun getView(i:Int,v:View?,parent:ViewGroup):View {
            val item=rows[i]
            if(item is Note) return ((v as? Tile)?:Tile()).apply { bind(item) }
            if(item is Pair<*,*>) {
                val n=item.first as Note
                return row().apply {
                    background=card()
                    addView(CheckBox(c).apply {
                        isChecked=n.done;minHeight=dp(48);contentDescription="计划完成状态"
                        setOnClickListener { VoiceBook.action(c,n.id,VoiceBook.Action.TOGGLE) }
                    })
                    flex(label(n.body,15,if(n.done) Palette.SECONDARY else Palette.INK).apply {
                        maxLines=2;ellipsize=TextUtils.TruncateAt.END;minHeight=dp(48)
                        if(n.done) paintFlags=paintFlags or android.graphics.Paint.STRIKE_THRU_TEXT_FLAG
                        setOnClickListener { full(n){ edit(it) } }
                    })
                    addView(link("•••"){full(n){menu(it)}}.apply { contentDescription="更多计划操作" })
                }
            }
            if(item is PageFooter) return row().apply {
                addView(link("‹ 上页"){page(item.page-1)}.apply{isEnabled=item.page>0;alpha=if(isEnabled)1f else .35f})
                flex(label("${item.page+1} / ${item.total}",14,Palette.SECONDARY).apply{gravity=Gravity.CENTER})
                addView(link("下页 ›"){page(item.page+1)}.apply{isEnabled=item.page+1<item.total;alpha=if(isEnabled)1f else .35f})
            }
            if(item=="更多") return link("加载更多"){limit+=100;refresh()}
            return row().apply {
                flex(label(item.toString(),16,Palette.INK,true))
                if(item=="工作计划")addView(link("全部 ›"){open("plans")})
                if(item.toString().startsWith("最近语音")){
                    addView(link("AI 学习"){open("learning")})
                    addView(link(if(recentExpanded)"收起 ˄" else "展开 ˅"){
                        recentExpanded=!recentExpanded
                        Setup.prefs(c).edit().putBoolean("homeRecentExpanded",recentExpanded).apply()
                        refresh()
                    })
                    addView(link("全部 ›"){open("records")})
                }
            }
        }
    }
    fun mount(root:LinearLayout) {
        root.setPadding(0,0,0,0)
        val title=when(mode){1->"工作计划";2->"长期保留";3->"语音记录";else->"豆豆语音"}
        val search=EditText(c).apply {
            hint="搜索记录";visibility=View.GONE;isSingleLine=true
            addTextChangedListener(object:TextWatcher{
                override fun beforeTextChanged(s:CharSequence?,a:Int,b:Int,d:Int){}
                override fun onTextChanged(s:CharSequence?,a:Int,b:Int,d:Int){}
                override fun afterTextChanged(s:Editable?){
                    query=s.toString().trim();limit=100;serial++
                    handler.removeCallbacks(searchTask);handler.postDelayed(searchTask,200)
                }
            })
        }
        root.addView(row().apply {
            setPadding(dp(16),dp(8),dp(8),dp(6))
            if(mode!=0)addView(link("返回"){c.finish()})
            if(mode==0) flex(row().apply {
                val width=c.resources.configuration.screenWidthDp
                addView(label(title,if(width in 1..349)18 else 22,Palette.INK,true).apply {
                    maxWidth=dp(((width-168)/2).coerceAtLeast(56))
                },LinearLayout.LayoutParams(-2,-2))
                flex(label("开源开发者 @DejaVuGPT",if(width in 1..349)10 else 11,Palette.PRIMARY).apply {
                    setPadding(dp(6),0,dp(2),0); minHeight=dp(48)
                    contentDescription="开源开发者 @DejaVuGPT，打开 X 主页"
                    setOnClickListener {
                        val profile=Intent(Intent.ACTION_VIEW,android.net.Uri.parse("https://x.com/DejaVuGPT")).addCategory(Intent.CATEGORY_BROWSABLE)
                        try { c.startActivity(profile) } catch(_:ActivityNotFoundException) {
                            Toast.makeText(c,"找不到可打开链接的浏览器",Toast.LENGTH_SHORT).show()
                        }
                    }
                })
            }) else flex(label(title,22,Palette.INK,true))
            addView(link("搜索"){ if(search.visibility==View.VISIBLE){search.setText("");search.visibility=View.GONE}
                else {search.visibility=View.VISIBLE;search.requestFocus()} })
            if(mode==0 || mode==3){
                addView(link("＋"){edit(null)}.apply{contentDescription="新建记录"})
                addView(link("⚙"){open("settings")}.apply{textSize=22f;contentDescription="设置"})
            }
        })
        root.addView(search,LinearLayout.LayoutParams(-1,-2).apply{setMargins(dp(16),0,dp(16),0)})
        if(mode==3) root.addView(row().apply{
            setPadding(dp(16),0,dp(16),dp(6))
            flex(label("全部记录",14,Palette.PRIMARY,true));flex(link("长期保留"){open("kept")})
            flex(link("本地录音"){c.startActivity(Intent(c,LocalRecordLibrary::class.java))})
        })
        rows.add("正在加载记录…")
        list.adapter=adapter;list.divider=android.graphics.drawable.ColorDrawable(0);list.dividerHeight=dp(8)
        list.setPadding(dp(14),0,dp(14),dp(14));list.clipToPadding=false
        root.addView(list,LinearLayout.LayoutParams(-1,0,1f))
        if(mode==0 || mode==3)root.addView(row().apply{
            setPadding(dp(12),dp(4),dp(12),dp(8))
            background=card()
            flex(link("首页"){if(mode!=0)c.finish()}.apply{isSelected=mode==0;if(isSelected)background=card().apply{setColor(Palette.PRIMARY_TONAL)}})
            flex(link("记录"){if(mode==0)open("records")}.apply{isSelected=mode==3;if(isSelected)background=card().apply{setColor(Palette.PRIMARY_TONAL)}})
        },LinearLayout.LayoutParams(-1,-2))
    }
    fun resume(){live=true;VoiceBook.changed=reload;refresh()}
    fun pause(){
        live=false
        serial++
        handler.removeCallbacks(searchTask)
        if(VoiceBook.changed===reload)VoiceBook.changed=null
        modelCall?.cancel()
        modelCall=null
        progress?.dismiss()
        progress=null
    }
    private fun refresh(){
        val version=++serial
        VoiceBook.list(c,mode,query,limit+1,{serial!=version}){(plans,notes)->
            if(!live || version!=serial || !alive())return@list
            val top=list.firstVisiblePosition==0 && (list.getChildAt(0)?.top?:0)>=0
            rows.clear()
            if(mode==0 && query.isEmpty()){rows.add("工作计划");plans.forEach{rows.add(it to true)};if(plans.isEmpty())rows.add("暂无未完成计划")}
            if(mode==0 && query.isEmpty())rows.add("最近语音  ·  "+notes.size)
            if(mode!=0 || query.isNotEmpty() || recentExpanded){
                if(notes.isEmpty())rows.add(if(query.isNotEmpty())"未找到记录" else if(mode==0)"说完点 ✓，文字自动保存在这里" else "暂无记录")
                if(mode==0 && query.isEmpty()){
                    val pageCount=HomePages.count(notes.size)
                    recentPage=HomePages.clamp(recentPage,notes.size)
                    notes.drop(recentPage*HomePages.SIZE).take(HomePages.SIZE).forEach{rows.add(it)}
                    if(pageCount>1)rows.add(PageFooter(recentPage,pageCount))
                }else notes.take(limit).forEach { rows.add(if(mode==1) it to true else it) }
                if(mode!=0 && notes.size>limit || mode==0 && query.isNotEmpty() && notes.size>limit)rows.add("更多")
            }
            adapter.notifyDataSetChanged()
            if(jumpToRecent && mode==0 && query.isEmpty()){
                jumpToRecent=false
                val header=rows.indexOfFirst{it is String && it.startsWith("最近语音")}
                if(header>=0)list.setSelection(header)
            }else if(top) list.setSelection(0)
        }
    }
}
