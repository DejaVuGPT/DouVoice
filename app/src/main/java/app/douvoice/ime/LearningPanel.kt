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
    private lateinit var summary:TextView
    private lateinit var effect:TextView
    private fun dp(v:Int)=kotlin.math.round(v*c.resources.displayMetrics.density).toInt()
    private fun caption(text:String)=TextView(c).apply{
        this.text=text;textSize=14f;setTextColor(Palette.SECONDARY);setPadding(dp(8),dp(8),dp(8),dp(8))
    }
    private fun item(text:String,action:()->Unit){
        root.addView(Button(c).apply{
            this.text=text;isAllCaps=false;minimumHeight=dp(48);setOnClickListener{action()}
        },LinearLayout.LayoutParams(-1,-2))
    }
    private fun alive()=live && !c.isFinishing && !c.isDestroyed
    fun mount(){
        root.addView(caption("学习依据是你的人工纠错。未编辑历史只可推荐术语。默认在本机保存，不自动上传历史或监控其他应用。"))
        summary=caption("");root.addView(summary)
        effect=caption("");root.addView(effect)
        item("分析近期记录"){select()}
        item("待确认规则"){review(LearningStore.pending(c))}
        item("管理学习成果"){manage()}
        item("撤销上次学习规则更改"){if(LearningStore.undo(c)){refresh();toast("已恢复上次规则")}else toast("没有可撤销的规则")}
        item("清空 AI 学习"){
            AlertDialog.Builder(c).setTitle("清空学习").setMessage("删除学习规则、回退版本、本地纠错样本和本地命中次数；保留原始语音历史及手动词库。")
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
            effect.text="留存听写：近7天 ${n[0]} 条，人工修订 ${n[1]} 条；前7天 ${n[2]} 条，人工修订 ${n[3]} 条。\n仅统计保留记录，不代表全部准确率或学习因果效果。"
        }
        VoiceBook.learning(c){samples->
            if(!alive())return@learning
            val usable=samples.mapNotNull(LearningRules::input)
            val corrected=usable.count{it.edited}
            summary.text="本机可学习样本 ${usable.size} 条（人工纠错 ${corrected} 条）\n已启用规则 ${rules.count{it.enabled}} 条 · 已停用 ${rules.count{!it.enabled}} 条 · 待确认 ${LearningStore.pending(c).size} 条\n本地纠错命中 ${rules.sumOf{LearningStore.hits(c,it.key)}} 次（非准确率）"
        }
    }
    private fun select(){
        if(call!=null)return
        val config=SessionConfig(Setup.prefs(c).all)
        VoiceBook.learning(c){samples->
            if(!alive())return@learning
            val inputs=samples.mapNotNull(LearningRules::input).take(LearningRules.SAMPLE_LIMIT)
            if(inputs.isEmpty()){toast("暂无可分析记录；可在语音记录中编辑纠错");return@learning}
            val labels=inputs.map{i->
                if(i.edited)"人工修改（"+(if(i.known)"已知来源" else "旧记录")+")\n"+i.before+" → "+i.after
                else "旧记录／仅术语候选\n"+i.after
            }.toTypedArray()
            val chosen=BooleanArray(inputs.size){inputs[it].edited && inputs[it].known}
            AlertDialog.Builder(c).setTitle("选择学习片段")
                .setMultiChoiceItems(labels,chosen){_,idx,checked->chosen[idx]=checked}
                .setNegativeButton("取消",null).setPositiveButton("确认所选"){_,_->
                    val selected=inputs.filterIndexed{idx,_->chosen[idx]}
                    if(selected.isEmpty()){toast("请选择至少一个片段");return@setPositiveButton}
                    // The next explicit tap authorizes only these exact bounded snippets.
                    AlertDialog.Builder(c).setTitle("发送所选学习片段？")
                        .setMessage("将你选中的 ${selected.size} 条片段发往当前 AI 润色服务分析，服务商可能计费。不会发送其它历史或原始录音。明显敏感的片段已在本机排除。")
                        .setNegativeButton("取消",null).setPositiveButton("开始分析"){_,_->analyze(config,selected)}.show()
                }.show()
        }
    }
    private fun analyze(config:SessionConfig,inputs:List<LearningInput>){
        if(call!=null || !alive())return
        if(!config.enabled || !config.configured){toast("请先开启并配置 AI 润色服务；未发送任何片段");return}
        val active=PolishCall()
        call=active
        progress=AlertDialog.Builder(c).setMessage("正在分析所选片段…")
            .setNegativeButton("取消"){_,_->active.cancel();call=null;progress=null}
            .setOnCancelListener{active.cancel();call=null;progress=null}.show()
        Thread({
            val result=runCatching{config.analyzeLearning(inputs,active)}
            h.post{
                if(!alive() || call!==active)return@post
                call=null;progress?.dismiss();progress=null
                result.fold({rules->
                    val known=LearningStore.rules(c).map{it.key}.toSet()
                    val new=pendingMerge(LearningStore.pending(c),rules.filter{it.key !in known})
                    if(LearningStore.savePending(c,new)){refresh();review(new)}else toast("候选保存失败，原词库不变")
                },{toast("学习未完成，原词库不变，可重试")})
            }
        },"manual-learning").start()
    }
    private fun pendingMerge(old:List<LearnedRule>,new:List<LearnedRule>)=(new+old).distinctBy{it.key}.take(LearningRules.RULE_LIMIT)
    private fun review(rules:List<LearnedRule>){
        if(rules.isEmpty()){toast("未发现有依据的新规则，原词库不变");return}
        val checked=BooleanArray(rules.size)
        val labels=rules.map{r->r.title+"\n依据 "+r.evidence+" 条"+if(r.evidence==1)"（单条证据，需明确确认）" else ""}.toTypedArray()
        AlertDialog.Builder(c).setTitle("待确认学习规则")
            .setMultiChoiceItems(labels,checked){_,i,v->checked[i]=v}
            .setNegativeButton("稍后审核",null).setNeutralButton("全部丢弃"){_,_->if(LearningStore.discardPending(c))refresh()else toast("保存失败")}
            .setPositiveButton("应用所选"){_,_->
                val selected=rules.filterIndexed{i,_->checked[i]}
                if(selected.isEmpty()){toast("没有选择规则");return@setPositiveButton}
                val before=LearningStore.rules(c).size
                if(LearningStore.accept(c,selected)){
                    val added=LearningStore.rules(c).size-before
                    toast("新增 ${added} 条规则；重复或冲突规则已跳过")
                    refresh()
                }else toast("保存失败，原词库不变")
            }.show()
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
            if(!LearningRules.valid(next)){toast("词条或语境不合规；不能替换数字事实或敏感内容");return@setOnClickListener}
            if(LearningStore.revise(c,r.key,next)){d.dismiss();refresh()}else toast("规则冲突或保存失败；原规则保留")
        }
    }
    private fun manage(){
        val rules=LearningStore.rules(c)
        if(rules.isEmpty()){toast("还没有已确认的学习规则");return}
        val labels=rules.map{r->(if(r.enabled)"已启用 · " else "已停用 · ")+r.title+"\n"+(if(r.manual)"人工修订" else "证据 ${r.evidence} 条")+" · 本地命中 ${LearningStore.hits(c,r.key)} 次"}.toTypedArray()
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
