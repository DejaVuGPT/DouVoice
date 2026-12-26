package app.douvoice.ime

import android.app.AlertDialog
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.*

/** One entry: inspect local evidence, explicitly authorize a bounded request, review candidates. */
internal class LearningPanel(private val c:Setup,private val root:LinearLayout) {
    private val h=Handler(Looper.getMainLooper())
    private var live=true
    private var call:PolishCall?=null
    private var progress:AlertDialog?=null
    private var saving=false
    private lateinit var summary:TextView
    private val counters=ArrayList<TextView>()
    private lateinit var effect:TextView
    private fun dp(v:Int)=kotlin.math.round(v*c.resources.displayMetrics.density).toInt()
    private fun caption(text:String)=TextView(c).apply{
        this.text=text;textSize=14f;setTextColor(Palette.SECONDARY);setPadding(dp(8),dp(8),dp(8),dp(8))
    }
    private val frost=Frost(c)
    private lateinit var group:LinearLayout
    private fun section(name:String){
        group=LinearLayout(c).apply{
            orientation=LinearLayout.VERTICAL;background=frost.surface()
            setPadding(dp(12),dp(6),dp(12),dp(14))
            addView(caption(name).apply{textSize=16f;setTextColor(Palette.PRIMARY);setTypeface(null,android.graphics.Typeface.BOLD)})
        }
        root.addView(group,LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=dp(12)})
    }
    private fun item(text:String,action:()->Unit){
        group.addView(TextView(c).apply{
            this.text=text;frost.style(this,text=="分析新片段",text=="清空 AI 学习");setOnClickListener{action()}
        },LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(6)})
    }
    private fun alive()=live && !c.isFinishing && !c.isDestroyed
    fun mount(){
        section("个人词库")
        group.addView(Switch(c).apply{
            text="使用学习词库";textSize=17f;setTextColor(Palette.INK)
            isChecked=Setup.prefs(c).getBoolean(LearningStore.ENABLED,true)
            setOnCheckedChangeListener{_,on->Setup.prefs(c).edit().putBoolean(LearningStore.ENABLED,on).apply()}
            minimumHeight=dp(48);setPadding(dp(8),0,dp(8),0)
        })
        group.addView(caption("优先学习你改过的词。新词由你确认后加入，关闭不影响手动词库。"))
        val metrics=LinearLayout(c)
        for(name in listOf("待学习","已分析","待确认")){
            val tile=LinearLayout(c).apply{
                orientation=LinearLayout.VERTICAL;gravity=android.view.Gravity.CENTER
                background=frost.surface(16);setPadding(0,dp(10),0,0)
            }
            val value=TextView(c).apply{
                setTextColor(Palette.PRIMARY);textSize=22f;setTypeface(null,android.graphics.Typeface.BOLD)
                text="–"
            }
            counters.add(value);tile.addView(value)
            tile.addView(caption(name).apply{textSize=13f})
            metrics.addView(tile,LinearLayout.LayoutParams(0,-2,1f).apply{setMargins(dp(3),0,dp(3),0)})
        }
        group.addView(metrics,LinearLayout.LayoutParams(-1,-2).apply{setMargins(0,dp(6),0,dp(6))})
        summary=caption("").apply{textSize=14f;setTextColor(Palette.INK);setLineSpacing(dp(5).toFloat(),1f)}
        group.addView(summary)
        item("分析新片段"){select()}
        group.addView(caption("只学习专有名词。优先识别你改过的词和在不同语句中反复出现的词。"))
        section("审核与管理")
        item("待确认术语"){review(LearningStore.pending(c))}
        item("管理学习词库"){manage()}
        section("使用情况")
        effect=caption("");group.addView(effect)
        item("撤销上次更改"){if(LearningStore.undo(c)){refresh();toast("已恢复上次规则")}else toast("没有可撤销的规则")}
        item("清空 AI 学习"){
            AlertDialog.Builder(c).setTitle("清空学习").setMessage("删除学习规则、回退版本、本地纠错样本、分析状态和本地命中次数；保留原始语音历史及手动词库。")
                .setNegativeButton("取消",null).setPositiveButton("清空"){_,_->if(LearningStore.clear(c))VoiceBook.clearLearning(c){refresh()}else toast("保存失败")}.show()
        }
        refresh()
    }
    fun resume(){live=true;if(::summary.isInitialized)refresh()}
    fun pause(){live=false;call?.cancel();call=null;progress?.dismiss();progress=null}
    private fun toast(t:String)=Toast.makeText(c,t,Toast.LENGTH_SHORT).show()
    private fun refresh(){
        if(!alive())return
        val rules=LearningStore.rules(c)
        VoiceBook.learningStats(c){n->
            if(!alive())return@learningStats
            effect.text="近 7 天 ${n[0]} 条，人工修订 ${n[1]} 条\n前 7 天 ${n[2]} 条，人工修订 ${n[3]} 条。\n仅统计本机留存的听写记录。"
        }
        VoiceBook.learning(c){samples->
            if(!alive())return@learning
            val usable=samples.inputs
            val corrected=usable.count{it.edited}
            val counts=listOf(samples.pending,samples.analyzed,LearningStore.pending(c).count{LearningRules.usableTerm(it)})
            counters.forEachIndexed{i,v->v.text=counts[i].toString()}
            summary.text="本批 ${usable.size} 条，含 ${corrected} 条人工纠错\n已启用 ${rules.count{it.enabled}} 条规则  ·  已停用 ${rules.count{!it.enabled}} 条\n本地替换 ${rules.sumOf{LearningStore.hits(c,it.key)}} 次，不含 AI 润色"

        }
    }
    private fun select(){
        if(call!=null || saving)return
        val config=SessionConfig(Setup.prefs(c).all)
        VoiceBook.learning(c){samples->
            if(!alive())return@learning
            val inputs=samples.inputs
            if(inputs.isEmpty()){toast("没有新的待学习片段；新增语音或人工纠错后再学习");return@learning}
            val labels=inputs.map{i->
                if(i.edited)"人工修改（"+(if(i.known)"已知来源" else "旧记录")+")\n"+i.before+" → "+i.after
                else "转写或旧记录 · 仅提取术语\n"+i.after
            }.toTypedArray()
            val chosen=BooleanArray(inputs.size){inputs[it].edited && inputs[it].known}
            val box=LinearLayout(c).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(16),dp(4),dp(16),dp(4))}
            val bar=LinearLayout(c).apply{orientation=LinearLayout.HORIZONTAL;gravity=android.view.Gravity.CENTER_VERTICAL}
            val count=caption("")
            val toggle=Button(c).apply{frost.style(this);textSize=14f}
            bar.addView(count,LinearLayout.LayoutParams(0,-2,1f))
            bar.addView(toggle,LinearLayout.LayoutParams(-2,-2))
            box.addView(bar)
            val list=ListView(c).apply{
                selector=frost.press(radius=14);scrollBarSize=dp(2)
            choiceMode=ListView.CHOICE_MODE_MULTIPLE
                adapter=ArrayAdapter(c,android.R.layout.simple_list_item_multiple_choice,labels)
            }
            box.addView(list,LinearLayout.LayoutParams(-1,dp(256),1f))
            fun sync(){
                count.text="已选 "+chosen.count{it}+"/"+chosen.size+" · 待学习 "+samples.pending
                toggle.text=if(chosen.all{it})"取消全选" else "全选"
            }
            for(i in chosen.indices)list.setItemChecked(i,chosen[i])
            list.setOnItemClickListener{_,_,idx,_->chosen[idx]=list.isItemChecked(idx);sync()}
            toggle.setOnClickListener{
                val all=!chosen.all{it}
                for(i in chosen.indices){chosen[i]=all;list.setItemChecked(i,all)}
                sync()
            }
            sync()
            box.addView(caption("只将勾选的文字发给当前 AI 服务，可能计费。不发送录音或其他记录。"))
            val dialog=AlertDialog.Builder(c).setTitle("选择学习片段").setView(box)
                .setNegativeButton("取消",null).setPositiveButton("开始分析",null).create()
            frost.dialog(dialog)
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener{
                val selected=inputs.filterIndexed{idx,_->chosen[idx]}
                if(selected.isEmpty()){toast("请选择至少一个片段");return@setOnClickListener}
                dialog.dismiss()
                VoiceBook.learningMemory(c){memory->
                    if(alive() && !saving && call==null)analyze(config,selected,memory)
                }
            }
        }
    }
    private fun analyze(config:SessionConfig,inputs:List<LearningInput>,memory:LearningMemory){
        if(call!=null || saving || !alive())return
        if(!config.enabled || !config.configured){toast("请先开启并配置 AI 润色服务；未发送任何片段");return}
        val active=PolishCall()
        call=active
        progress=AlertDialog.Builder(c).setMessage("正在分析所选片段…")
            .setNegativeButton("取消"){_,_->active.cancel();call=null;progress=null}
            .setOnCancelListener{active.cancel();call=null;progress=null}.show()
        Thread({
            val result=runCatching{memory.screen(config.analyzeLearning(inputs,active),inputs)}
            h.post{
                if(!alive() || call!==active)return@post
                call=null;progress?.dismiss();progress=null
                result.fold({rules->
                    val known=LearningStore.rules(c).map{it.key}.toSet()
                    val new=pendingMerge(LearningStore.pending(c),rules.filter{it.key !in known})
                    if(LearningStore.savePending(c,new.filter{LearningRules.usableTerm(it)})){
                        // Mark only after a valid response and durable candidate save. No new rules is also a completed analysis.
                        saving=true
                        VoiceBook.markAnalyzed(c,inputs,{saving=false;toast("学习状态保存失败，可重试")}){
                            saving=false
                            if(alive()){refresh();review(new.filter{LearningRules.usableTerm(it)})}
                        }
                    }else toast("候选保存失败，原词库不变")
                },{toast("学习未完成，原词库不变，可重试")})
            }
        },"manual-learning").start()
    }
    private fun pendingMerge(old:List<LearnedRule>,new:List<LearnedRule>)=(new+old).distinctBy{it.key}.take(LearningRules.RULE_LIMIT)
    /** Same compact toolbar for candidates and enabled-state management. */
    private fun batchDialog(title:String,labels:Array<String>,chosen:BooleanArray,positive:String,
                            neutral:String?=null,neutralAction:(()->Unit)?=null,apply:(BooleanArray)->Boolean){
        val box=LinearLayout(c).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(16),dp(4),dp(16),dp(4))}
        val bar=LinearLayout(c).apply{orientation=LinearLayout.HORIZONTAL;gravity=android.view.Gravity.CENTER_VERTICAL}
        val count=caption("")
        val toggle=Button(c).apply{frost.style(this);textSize=14f}
        bar.addView(count,LinearLayout.LayoutParams(0,-2,1f));bar.addView(toggle,LinearLayout.LayoutParams(-2,-2));box.addView(bar)
        val list=ListView(c).apply{
            selector=frost.press(radius=14);scrollBarSize=dp(2)
            choiceMode=ListView.CHOICE_MODE_MULTIPLE
            adapter=ArrayAdapter(c,android.R.layout.simple_list_item_multiple_choice,labels)
        }
        box.addView(list,LinearLayout.LayoutParams(-1,dp(256),1f))
        fun sync(){
            count.text="已选 "+chosen.count{it}+"/"+chosen.size
            toggle.text=if(chosen.all{it})"取消全选" else "全选"
        }
        for(i in chosen.indices)list.setItemChecked(i,chosen[i])
        list.setOnItemClickListener{_,_,idx,_->chosen[idx]=list.isItemChecked(idx);sync()}
        toggle.setOnClickListener{
            val all=!chosen.all{it}
            for(i in chosen.indices){chosen[i]=all;list.setItemChecked(i,all)}
            sync()
        }
        sync()
        val builder=AlertDialog.Builder(c).setTitle(title).setView(box).setNegativeButton("取消",null).setPositiveButton(positive,null)
        if(neutral!=null && neutralAction!=null)builder.setNeutralButton(neutral){_,_->neutralAction()}
        val dlg=frost.dialog(builder.create())
        dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener{
            if(apply(chosen))dlg.dismiss()
        }
    }
    private fun labelFor(r:LearnedRule):String=when(r.kind){
        "word"->"术语：${r.right}"
        "correction"->"${r.wrong} → ${r.right}\n语境：${r.cue}"
        else->"旧风格规则："+r.title
    }
    private fun review(all:List<LearnedRule>){
        val rules=all.filter{LearningRules.usableTerm(it)}
        if(rules.isEmpty()){toast("没有新的待确认术语");return}
        val labels=rules.map{r->labelFor(r)+"\n依据 "+r.evidence+" 条"+if(r.evidence==1)"（请核对）" else ""}.toTypedArray()
        batchDialog("待确认术语",labels,BooleanArray(rules.size),"保存所选","全部丢弃",{
            if(LearningStore.discardPending(c))refresh()else toast("保存失败")
        }){checked->
            val selected=rules.filterIndexed{i,_->checked[i]}
            if(selected.isEmpty()){toast("请选择术语");false}
            else{
                val before=LearningStore.rules(c).size
                if(LearningStore.accept(c,selected)){
                    toast("已保存 "+(LearningStore.rules(c).size-before)+" 条；重复或冲突项已跳过")
                    refresh();true
                }else{toast("保存失败，原词库不变");false}
            }
        }
    }
    private fun revise(r:LearnedRule){
        val box=LinearLayout(c).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(20),dp(4),dp(20),dp(4))}
        fun field(name:String,v:String)=EditText(c).apply{hint=name;setText(v);setSingleLine(true);box.addView(this)}
        val wrong=if(r.kind=="correction")field("误听词",r.wrong)else null
        val right=field("正确词",r.right)
        val cue=if(r.kind=="correction")field("相关语境词",r.cue)else null
        val d=AlertDialog.Builder(c).setTitle("人工修订").setView(box).setNegativeButton("取消",null).setPositiveButton("保存",null).show()
        d.getButton(-1).setOnClickListener{
            val next=r.copy(wrong=wrong?.text?.toString()?.trim().orEmpty(),right=right.text.toString().trim(),cue=cue?.text?.toString()?.trim().orEmpty(),evidence=1,manual=true)
            if(!LearningRules.usableTerm(next)){toast("词条或语境不合规；不能替换数字事实或敏感内容");return@setOnClickListener}
            if(LearningStore.revise(c,r.key,next)){d.dismiss();refresh()}else toast("规则冲突或保存失败；原规则保留")
        }
    }
    private fun usage(r:LearnedRule)=if(r.kind=="correction")"本地替换 ${LearningStore.hits(c,r.key)} 次" else "仅供 AI 参考，不统计替换次数"
    private fun manage(){
        val rules=LearningStore.rules(c)
        if(rules.isEmpty()){toast("还没有已确认的学习规则");return}
        val labels=rules.map{r->labelFor(r)+"\n"+(if(r.manual)"人工修订" else "依据 ${r.evidence} 条")+" · "+usage(r)}.toTypedArray()
        batchDialog("勾选启用的术语",labels,BooleanArray(rules.size){rules[it].enabled},"保存","编辑词条",{editRules()}){checked->
            val selected=rules.mapIndexedNotNull{i,r->if(checked[i])r.key else null}.toSet()
            val keys=rules.map{it.key}.toSet()
            val next=LearningStore.rules(c).map{if(it.key in keys)it.copy(enabled=it.key in selected)else it}
            if(LearningStore.replace(c,next)){refresh();true}else{toast("保存失败");false}
        }
    }
    private fun editRules(){
        val rules=LearningStore.rules(c)
        if(rules.isEmpty())return
        val labels=rules.map{r->(if(r.enabled)"已启用 · " else "已停用 · ")+r.title+"\n"+(if(r.manual)"人工修订" else "证据 ${r.evidence} 条")+" · "+usage(r)}.toTypedArray()
        AlertDialog.Builder(c).setTitle("管理学习成果").setItems(labels){_,i->
            val r=rules[i]
            val actions=if(r.kind=="style")arrayOf(if(r.enabled)"停用" else "启用","删除规则")else arrayOf(if(r.enabled)"停用" else "启用","删除规则","人工修订")
            AlertDialog.Builder(c).setTitle(r.title).setItems(actions){_,action->
                if(action==2)revise(r) else {
                    val current=LearningStore.rules(c)
                    val next=if(action==0)current.map{if(it.key==r.key)it.copy(enabled=!it.enabled)else it}else current.filter{it.key!=r.key}
                    if(LearningStore.replace(c,next))refresh()else toast("保存失败")
                }
            }.setNegativeButton("返回",null).show()
        }.setNegativeButton("关闭",null).show()
    }
}
