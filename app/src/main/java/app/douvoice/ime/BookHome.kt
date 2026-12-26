package app.douvoice.ime

import android.app.AlertDialog
import android.content.*
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.*
import android.text.*
import android.view.*
import android.widget.*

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
        background=frost.press()
        setOnClickListener { action() }
    }
    private val frost=Frost(c)
    private fun card()=frost.surface()
    private val rows=ArrayList<Any>()
    private val list=ListView(c)
    
    private var query=""
    private var limit=100
    private var recentExpanded=Setup.prefs(c).getBoolean("homeRecentExpanded",true)
    private val recent=RecentWindow()
    private var jumpToRecent=false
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
    private var memoRaw=""
    private var editId:Long?=null
    private var saving=false
    private var modelCall:PolishCall?=null
    private var progress:AlertDialog?=null
    fun remember(out:Bundle) {
        if(!saving) editing?.let {
            out.putString("noteDraft",it.text.toString())
            out.putString("memoRaw",memoRaw)
            out.putLong("noteRow",editId?:0)
        }
    }
    fun restore(state:Bundle?) {
        val value=state?.getString("noteDraft")?:return
        val id=state.getLong("noteRow")
        edit(if(id>0) Note(id,0,value,false,false,false) else null,value,state.getString("memoRaw").orEmpty())
    }
    fun dictated(text:String,raw:String) {
        if(text.isBlank())Toast.makeText(c,"没有识别到内容",Toast.LENGTH_SHORT).show()
        else edit(null,text,raw)
    }
    fun dictate(){
        if(c.getSystemService(android.app.KeyguardManager::class.java)?.isKeyguardLocked!=false ||
            c.getSystemService(PowerManager::class.java)?.isInteractive!=true)return
        if(c.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)!=android.content.pm.PackageManager.PERMISSION_GRANTED){
            c.requestPermissions(arrayOf(android.Manifest.permission.RECORD_AUDIO),78)
            return
        }
        c.startActivityForResult(Intent(c,BubbleCapture::class.java).putExtra("voiceMemo",true)
            .putExtra("forceEnglish",false).putExtra("task",VoiceJournal.task()),73)
    }
    private fun edit(n:Note?,initial:String=n?.body.orEmpty(),raw:String="") {
        editId=n?.id
        memoRaw=raw
        val field=EditText(c).apply {
            setText(initial);minLines=4;maxLines=9;gravity=Gravity.TOP
            textSize=17f;setTextColor(Palette.INK);setHintTextColor(Palette.SECONDARY)
            setLineSpacing(dp(4).toFloat(),1f);background=frost.surface(18)
            setPadding(dp(16),dp(14),dp(16),dp(14));hint="记下想法、灵感或待办…"
            inputType=InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        }
        val cancel=Button(c).apply { text="取消";frost.style(this) }
        val save=Button(c).apply { text="保存";frost.style(this,primary=true) }
        // Keep actions outside the scrolling content and the system alert button panel.
        val editor=row(true).apply{
            setPadding(dp(18),dp(20),dp(18),dp(18))
            if(n==null)addView(label(if(raw.isNotEmpty())"语音备忘" else "新建备忘",19,Palette.INK,true)
                .apply{setPadding(dp(2),0,0,dp(12))},LinearLayout.LayoutParams(-1,-2))
            addView(ScrollView(c).apply{addView(field,FrameLayout.LayoutParams(-1,-2))},
                LinearLayout.LayoutParams(-1,-2,1f))
            addView(row().apply{
                isBaselineAligned=false
                flex(cancel)
                addView(Space(c),dp(12),1)
                flex(save)
            },LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(16)})
        }
        val d=frost.dialog(AlertDialog.Builder(c).setView(editor).create())
        cancel.setOnClickListener { d.cancel() }
        d.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or
            (if(initial.isEmpty() || n!=null)WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE
             else WindowManager.LayoutParams.SOFT_INPUT_STATE_UNCHANGED))
        d.setCanceledOnTouchOutside(false)
        editing=field
        if(initial.isEmpty() || n!=null){
            field.setSelection(initial.length)
            field.requestFocus()
        }
        d.setOnDismissListener { if(editing===field) editing=null }
        save.setOnClickListener { b ->
            val text=field.text.toString().trim()
            if(text.isBlank()){ field.error="请输入内容";return@setOnClickListener }
            if(saving)return@setOnClickListener
            saving=true
            fun enable(on:Boolean){
                b.isEnabled=on;field.isEnabled=on;cancel.isEnabled=on;d.setCancelable(on)
            }
            enable(false)
            VoiceBook.save(c,editId,text,{saving=false;if(alive())enable(true)}, if(n!=null && text!=initial)VoiceBook.EditLearning(n.body,initial) else null,memoOriginal=memoRaw) { saved ->
                saving=false
                if(alive()){
                    if(saved){
                        d.dismiss()
                        if(mode==0 && query.isEmpty() && n==null){
                            recentExpanded=true;recent.reset();jumpToRecent=true;refresh()
                        }
                    } else {
                        editId=null;enable(true);field.error="原记录已移除，内容仍在，可另存"
                        save.text="另存为新记录"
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
            val r=session.process(n.body,null,null,call,en)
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
                frost.dialog(preview.create())
            }
        }.start()
    }
    private var selecting=false
    private var deleting=false
    private val selected=mutableSetOf<Long>()
    private lateinit var navigation:View
    private lateinit var selectionBar:View
    private lateinit var countLabel:TextView
    private lateinit var deleteButton:TextView

    private fun updateSelection(){
        if(mode!=0)return
        navigation.visibility=if(selecting)View.GONE else View.VISIBLE
        selectionBar.visibility=if(selecting)View.VISIBLE else View.GONE
        val hasTask=rows.any{it is Note && it.plan && it.id in selected}
        countLabel.text="已选 ${selected.size} 条"+if(hasTask)"\n含关联待办" else ""
        deleteButton.isEnabled=selected.isNotEmpty() && !deleting
        deleteButton.alpha=if(deleteButton.isEnabled)1f else .4f
    }
    private fun selectMode(enabled:Boolean){
        if(deleting)return
        selecting=enabled
        selected.clear()
        updateSelection()
        adapter.notifyDataSetChanged()
    }
    private fun deleteSelection(){
        val ids=selected.toSet()
        if(ids.isEmpty() || deleting)return
        deleting=true
        updateSelection()
        VoiceBook.deleteSelected(c,ids,{
            deleting=false
            selectMode(false)
        },{
            deleting=false
            updateSelection()
        })
    }
    private fun confirmDelete(n:Note) {
        val dialog=frost.dialog(AlertDialog.Builder(c).setTitle("删除这条记录？")
            .setMessage(if(n.plan)"对应的待办也会删除。删除后无法撤销。" else "删除后无法撤销。")
            .setNegativeButton("取消",null)
            .setPositiveButton("删除"){_,_->VoiceBook.action(c,n.id,VoiceBook.Action.DELETE)}.create())
        frost.style(dialog.getButton(AlertDialog.BUTTON_POSITIVE),negative=true)
    }
    private fun menu(n:Note,anchor:View,task:Boolean=false) {
        val choices=linkedMapOf<String,()->Unit>()
        if(task){
            choices["复制"]={copyVoice(c,n.body)}
        }
        choices["分享"]={NoteShare.open(c,n.body,anchor,frost)}
        if(!n.kept) choices["长期保留"]={ VoiceBook.action(c,n.id,VoiceBook.Action.KEEP) }
        if(n.kept && !n.plan && !n.everPinned) choices["取消长期保留"]={
            AlertDialog.Builder(c).setMessage("取消后按原时间排序，超过最近 ${VoiceBook.capacity(c)} 条的记录可能立即清除。").setPositiveButton("继续"){_,_->VoiceBook.action(c,n.id,VoiceBook.Action.UNKEEP)}.setNegativeButton("取消",null).show()
        }
        if(n.plan && !n.done) choices["移到待办顶部"]={VoiceBook.action(c,n.id,VoiceBook.Action.TOP)}
        choices["AI 润色"]={transform(n,false)}
        choices["翻译成英文"]={transform(n,true)}
        choices["英文朗读"]={EnglishSpeech.play(c,n.body)}
        if(n.plan) choices["移出待办，保留记录"]={ VoiceBook.action(c,n.id,VoiceBook.Action.REMOVE) }
        val versions=listOf("最初文字" to n.raw,"输入法初稿" to n.modelBody,"当前文字" to n.body)
            .filter{it.second.isNotBlank()}.distinctBy{it.second}
        if(versions.size>1)choices["查看文字版本"]={
            frost.dialog(AlertDialog.Builder(c).setTitle("文字版本")
                .setMessage(versions.joinToString("\n\n"){it.first+"\n"+it.second})
                .setPositiveButton("复制原文"){_,_->copyVoice(c,versions.first().second)}.setNegativeButton("关闭",null).create())
        }
        if(task)choices["删除"]={confirmDelete(n)}
        frost.menu(anchor,choices)
    }
    private fun show(n:Note) {
        frost.dialog(AlertDialog.Builder(c).setTitle("语音记录").setMessage(n.body)
            .setPositiveButton("关闭",null).setNeutralButton("复制"){_,_->copyVoice(c,n.body)}
            .setNegativeButton("编辑"){_,_->edit(n)}.create())
    }
    private inner class Tile:LinearLayout(c) {
        val check=CheckBox(c).apply {
            isClickable=false
            isFocusable=false
            buttonTintList=android.content.res.ColorStateList.valueOf(Palette.PRIMARY)
        }
        val stamp=label("",13,Palette.SECONDARY)
        val body=label("",16)
        val change=link("编辑"){}
        val plan=link("待办"){}
        val copy=link("复制"){}
        val remove=link("删除"){}.apply { setTextColor(frost.danger) }
        val more=link("•••"){}.apply { contentDescription="更多记录操作" }
        val controls=row().apply { flex(copy);flex(change);flex(plan);flex(remove) }
        val keptLabel=label("",12,Palette.PRIMARY,true)
        init {
            orientation=VERTICAL; background=frost.press(card());clipToOutline=true;setPadding(dp(14),0,dp(12),dp(3))
            addView(row().apply { addView(check,dp(44),dp(48));flex(stamp);addView(keptLabel);addView(more) })
            body.background=frost.press(radius=10)
            body.maxLines=3;body.ellipsize=TextUtils.TruncateAt.END;body.setLineSpacing(dp(3).toFloat(),1f)
            addView(body,LayoutParams(-1,-2))
            addView(View(c).apply{setBackgroundColor(0x18102f37)},LayoutParams(-1,1).apply{topMargin=dp(12)})
            addView(controls)
        }
        fun bind(n:Note) {
            copy.setOnClickListener { full(n){copyVoice(c,it.body)} }
            remove.setOnClickListener { full(n){confirmDelete(it)} }
            change.setOnClickListener { full(n){edit(it)} }
            more.tag=n.id
            plan.text=if(!n.plan)"待办" else if(n.done)"已完成" else "待办中"
            plan.setOnClickListener { full(n){if(it.plan)edit(it) else VoiceBook.action(c,it.id,VoiceBook.Action.PLAN)} }
            val format=when {
                android.text.format.DateUtils.isToday(n.time)->"今天 HH:mm"
                android.text.format.DateUtils.isToday(Calendar.getInstance().apply{timeInMillis=n.time;add(Calendar.DATE,1)}.timeInMillis)->"昨天 HH:mm"
                else->"yyyy年M月d日 HH:mm"
            }
            stamp.text=java.text.SimpleDateFormat(format,Locale.CHINA).format(Date(n.time))
            keptLabel.text=if(n.everPinned)if(Bubble.instance?.isPinned(n.id)==true)"📌 置顶" else "📌 曾置顶" else if(n.kept && !n.plan)"已保留" else "";keptLabel.visibility=if(keptLabel.text.isNotEmpty())View.VISIBLE else View.GONE
            body.text=n.body
            check.visibility=if(selecting)View.VISIBLE else View.GONE
            check.isChecked=n.id in selected
            check.contentDescription="选择 ${stamp.text} 的记录"
            controls.visibility=if(selecting)View.GONE else View.VISIBLE
            more.visibility=controls.visibility
            if(selecting){
                body.setOnClickListener(null)
                body.setOnLongClickListener(null)
                body.isClickable=false
                body.isLongClickable=false
                setOnClickListener {
                    if(!deleting){
                        if(!selected.add(n.id))selected.remove(n.id)
                        check.isChecked=n.id in selected
                        updateSelection()
                    }
                }
                return
            }
            setOnClickListener(null)
            isClickable=false
            body.setOnClickListener { full(n){ show(it) } }
            body.setOnLongClickListener { full(n){copyVoice(c,it.body)};true }

            more.setOnClickListener { full(n){ if(more.tag==it.id)menu(it,more) } }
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
                    background=frost.press(card());clipToOutline=true
                    setPadding(dp(12),dp(6),dp(8),dp(6))
                    setOnClickListener{full(n){edit(it)}}
                    addView(CheckBox(c).apply {
                        isChecked=n.done;minHeight=dp(48);minWidth=dp(44);contentDescription="待办完成状态"
                        buttonTintList=android.content.res.ColorStateList.valueOf(Palette.PRIMARY)
                        setOnClickListener { VoiceBook.action(c,n.id,VoiceBook.Action.TOGGLE) }
                    })
                    flex(label(n.body,15,if(n.done) Palette.SECONDARY else Palette.INK).apply {
                        background=frost.press(radius=12)
                        maxLines=2;ellipsize=TextUtils.TruncateAt.END;minHeight=dp(48)
                        if(n.done) paintFlags=paintFlags or android.graphics.Paint.STRIKE_THRU_TEXT_FLAG
                        setOnClickListener { full(n){ edit(it) } }
                    })
                    addView(link("•••"){}.apply {
                        contentDescription="更多待办操作"
                        setOnClickListener { anchor->full(n){menu(it,anchor,true)} }
                    })
                }
            }
            if(item is RecentWindow.More)return link("加载更多"){
                if(recent.append(item))refresh()
            }.apply{background=frost.press(card())}
            if(item=="恢复备份")return link("从本地备份恢复"){open("storage")}.apply{background=frost.press(card())}
            if(item=="快捷备忘")return row().apply {
                setPadding(0,dp(6),0,dp(6))
                flex(link("语音备忘"){dictate()}.apply {
                    frost.style(this,true);minimumHeight=dp(56)
                    setCompoundDrawablesWithIntrinsicBounds(R.drawable.memo_mic,0,0,0)
                    compoundDrawablePadding=dp(4);setPadding(dp(20),0,dp(14),0)
                })
                addView(Space(c),LinearLayout.LayoutParams(dp(10),1))
                flex(link("录音"){c.startActivity(Intent(c,LocalRecordLibrary::class.java))}.apply {
                    frost.style(this);minimumHeight=dp(56);background=frost.press(card())
                })
            }
            if(item=="更多") return link("加载更多"){limit+=100;refresh()}
            return row().apply {
                flex(label(item.toString(),16,Palette.INK,true))
                if(item=="待办")addView(link("全部 ›"){open("plans")})
                if(item.toString().startsWith("最近记录")){
                    if(selecting)return@apply
                    if(recentExpanded && rows.any{it is Note})addView(link("多选"){selectMode(true)})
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
        if(mode==0) NoteShare.clean(c)
        val title=when(mode){1->"待办";2->"长期保留";3->"语音记录";else->"豆豆语音"}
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
                if(width>=365)addView(ImageView(c).apply {
                    setImageResource(R.mipmap.launcher)
                },LinearLayout.LayoutParams(dp(40),dp(40)).apply{marginEnd=dp(8)})
                flex(row(true).apply {
                    addView(label(title,21,Palette.INK,true))
                    addView(label("开源 · @DejaVuGPT",12,Palette.PRIMARY,true))
                })
                minimumHeight=dp(48)
                contentDescription="豆豆语音，开源作者 @DejaVuGPT，关于项目"
                setOnClickListener { open("about") }
            }) else flex(label(title,22,Palette.INK,true))
            addView(link("搜索"){ if(selecting)selectMode(false); if(search.visibility==View.VISIBLE){search.setText("");search.visibility=View.GONE}
                else {search.visibility=View.VISIBLE;search.requestFocus()} })
            if(mode==0 || mode==3){
                if(mode==3)addView(link("＋"){edit(null)}.apply{contentDescription="新建备忘"})
                addView(link("⚙"){open("settings")}.apply{textSize=22f;contentDescription="设置"})
            }
        })
        root.addView(search,LinearLayout.LayoutParams(-1,-2).apply{setMargins(dp(16),0,dp(16),0)})
        if(mode==3) root.addView(row().apply{
            setPadding(dp(16),0,dp(16),dp(6))
            flex(label("全部记录",14,Palette.PRIMARY,true).apply{gravity=Gravity.CENTER;minHeight=dp(48);background=card()});flex(link("长期保留"){open("kept")})
            flex(link("全部待办"){open("plans")})
        })
        rows.add("正在加载记录…")
        list.adapter=adapter;list.divider=android.graphics.drawable.ColorDrawable(0);list.dividerHeight=dp(8)
        list.setPadding(dp(14),0,dp(14),dp(14));list.clipToPadding=false
        frost.cardList(list)
        root.addView(list,LinearLayout.LayoutParams(-1,0,1f))
        if(mode==0){
            countLabel=label("",15,Palette.INK,true).apply{gravity=Gravity.CENTER}
            deleteButton=link("删除"){deleteSelection()}.apply{setTextColor(frost.danger)}
            selectionBar=row().apply{
                visibility=View.GONE
                background=card();clipToOutline=true
                setPadding(dp(12),dp(4),dp(12),dp(8))
                flex(link("取消"){selectMode(false)})
                flex(countLabel)
                flex(deleteButton)
            }
            root.addView(selectionBar,LinearLayout.LayoutParams(-1,-2))
        }
        if(mode==0 || mode==3)root.addView(row().apply{
            navigation=this
            setPadding(dp(12),dp(4),dp(12),dp(8))
            background=card();clipToOutline=true
            flex(link("首页"){if(mode!=0)c.finish()}.apply{isSelected=mode==0;if(isSelected)background=card().apply{setColor(Palette.PRIMARY_TONAL)}})
            flex(link("记录"){if(mode==0)open("records")}.apply{isSelected=mode==3;if(isSelected)background=card().apply{setColor(Palette.PRIMARY_TONAL)}})
        },LinearLayout.LayoutParams(-1,-2))
    }
    fun resume(){live=true;VoiceBook.changed=reload;refresh()}
    fun pause(){
        frost.close()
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
        val visible=if(mode==0 && query.isEmpty())recent.limit else limit
        VoiceBook.list(c,mode,query,visible+1,{serial!=version}){(plans,notes)->
            if(!live || version!=serial || !alive())return@list
            val top=list.firstVisiblePosition==0 && (list.getChildAt(0)?.top?:0)>=0
            rows.clear()
            if(mode==0 && query.isEmpty()){rows.add("快捷备忘");if(plans.isNotEmpty()){rows.add("待办");plans.forEach{rows.add(it to true)}}}
            if(mode==0 && query.isEmpty())rows.add("最近记录")
            if(mode!=0 || query.isNotEmpty() || recentExpanded){
                if(notes.isEmpty())rows.add(if(query.isNotEmpty())"未找到记录" else if(mode==0)"点「语音备忘」说几句，确认后再保存。" else "暂无记录")
                if(mode==0 && query.isEmpty()){
                    if(notes.isEmpty())rows.add("恢复备份")
                    notes.take(visible).forEach{rows.add(it)}
                    recent.footer(notes.size)?.let{rows.add(it)}
                }else notes.take(limit).forEach { rows.add(if(mode==1) it to true else it) }
                if(mode!=0 && notes.size>limit || mode==0 && query.isNotEmpty() && notes.size>limit)rows.add("更多")
            }
            if(selecting){
                selected.retainAll(rows.filterIsInstance<Note>().map{it.id}.toSet())
                if(rows.none{it is Note})selecting=false
                updateSelection()
            }
            adapter.notifyDataSetChanged()
            if(jumpToRecent && mode==0 && query.isEmpty()){
                jumpToRecent=false
                val header=rows.indexOfFirst{it is String && it.startsWith("最近记录")}
                if(header>=0)list.setSelection(header)
            }else if(top) list.setSelection(0)
        }
    }
}
