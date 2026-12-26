package app.douvoice.ime

import java.util.Calendar
import java.util.Locale

/** Temporary local index for the learning screen only. Never passed to dictation. */
internal data class MemoryLine(val id:Long,val stamp:Long,val text:String)
internal class LearningMemory(history:List<MemoryLine>, now:Long) {
    private val midnight=Calendar.getInstance().apply {
        timeInMillis=now; set(Calendar.HOUR_OF_DAY,0);set(Calendar.MINUTE,0)
        set(Calendar.SECOND,0);set(Calendar.MILLISECOND,0)
    }
    private val today=midnight.timeInMillis
    private val yesterday=midnight.apply{add(Calendar.DATE,-1)}.timeInMillis
    private val recent=history.filter {
        it.stamp in (now-WINDOW)..now && it.text.isNotBlank() && LearningRules.safeText(it.text)
    }.distinctBy{it.id}.sortedByDescending{it.id}
    fun period(line:MemoryLine)=when {
        line.stamp>=today -> "今天"
        line.stamp>=yesterday -> "昨天"
        else -> "近 30 天"
    }
    private fun features(text:String):Set<String> {
        val result=mutableSetOf<String>()
        for(m in terms.findAll(text.lowercase(Locale.ROOT))){
            val s=m.value
            if(s.first() in '一'..'鿿') s.windowed(2).filterTo(result){it !in noise}
            else result.add(s)
        }
        return result
    }
    // Rank locally by shared subject matter. Adjacency never suffices on its own.
    fun related(inputs:List<LearningInput>):List<MemoryLine>{
        val excluded=inputs.map{it.id}.toSet()
        val selected=inputs.map{it.after}.toSet()
        val keys=inputs.flatMap{features(it.before+" "+it.after)}.toSet()
        val previous=recent.filter{it.id in excluded}.flatMap{source->
            recent.asSequence().filter{it.id<source.id && source.stamp-it.stamp in 0L..180000L}.take(2).map{it.id}.toList()
        }.toSet()
        return recent.asSequence().filter{it.id !in excluded && it.text !in selected}
            .mapNotNull{line->
                val overlap=features(line.text).filter{it in keys}
                val weight=overlap.sumOf{if(it.first().isLetter() && it.first()<'一') 3L else 1L}
                if(weight<2 && !(weight==1L && line.id in previous))null
                else line to (weight.coerceAtMost(8)*3 + (if(line.id in previous)8 else 0) +
                    (if(line.stamp>=today)4 else if(line.stamp>=yesterday)3 else 0))
            }.sortedByDescending{it.second}.map{it.first}.distinctBy{it.text}.take(3).toList()
    }
    /** Require a real spelling edit or two different utterances. No audio or model drafts. */
    fun screen(rules:List<LearnedRule>,inputs:List<LearningInput>):List<LearnedRule>{
        return rules.mapNotNull{r->
            if(r.kind=="correction")return@mapNotNull r
            if(r.kind!="word")return@mapNotNull null
            val pattern=TermCorrections.mention(r.right)
            val matching=inputs.filter{pattern.matcher(it.after).find()}
            val edited=matching.any{it.edited && it.known && !it.before.contains(r.right) && it.after.contains(r.right)}
            val ids=inputs.map{it.id}.toSet()
            val evidence=matching.map{normalize(it.after)}.toMutableSet()
            for(line in recent)if(line.id !in ids && pattern.matcher(line.text).find())evidence.add(normalize(line.text))
            if(edited || evidence.size>=2 && matching.isNotEmpty())r.copy(evidence=evidence.size) else null
        }
    }
    private fun normalize(text:String)=text.lowercase(Locale.ROOT).filter{it.isLetterOrDigit()}
    companion object {
        const val WINDOW=30L*86400000
        private val terms=Regex("[a-z][a-z0-9_+.-]{1,39}|[一-鿿]{2,}")
        private val noise=setOf("我们","一个","这个","那个","帮我","一下","看一","看看","现在","今天","昨天","然后","需要","可以","怎么","什么","就是","的话","觉得","你看","问题","处理","能不","不能")
    }
}
