package app.douvoice.ime

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONObject

/** Learned entries are separate from the user's existing manual glossary; one revision is reversible. */
internal object LearningStore {
    const val PREF="learningRules067"
    const val ENABLED="learningTermsEnabled069"
    private const val BACKUP="learningPrevious067"
    private const val HITS="learningHits067"
    private const val PENDING="learningPending067"
    private fun prefs(c:Context)=Setup.prefs(c)
    fun rules(c:Context)=LearningRules.read(prefs(c).getString(PREF,"[]").orEmpty())
    fun pending(c:Context)=LearningRules.read(prefs(c).getString(PENDING,"[]").orEmpty())
    @Synchronized fun savePending(c:Context,items:List<LearnedRule>):Boolean =
        prefs(c).edit().putString(PENDING,LearningRules.encode(items)).commit()
    @Synchronized fun discardPending(c:Context):Boolean=prefs(c).edit().remove(PENDING).commit()
    @Synchronized fun replace(c:Context,next:List<LearnedRule>):Boolean {
        val p=prefs(c);return p.edit().putString(BACKUP,p.getString(PREF,"[]")).putString(PREF,LearningRules.encode(next)).commit()
    }
    @Synchronized fun accept(c:Context,selected:List<LearnedRule>):Boolean {
        val p=prefs(c)
        val chosen=selected.map{it.key}.toSet()
        val accepted=LearningRules.merge(rules(c),selected,TermCorrections.read(p.getString(TermCorrections.PREF,"[]").orEmpty()))
        return p.edit().putString(BACKUP,p.getString(PREF,"[]")).putString(PREF,LearningRules.encode(accepted))
            .putString(PENDING,LearningRules.encode(pending(c).filter{it.key !in chosen})).commit()
    }
    @Synchronized fun revise(c:Context,key:String,value:LearnedRule):Boolean {
        val current=rules(c)
        if(!LearningRules.valid(value) || current.none{it.key==key})return false
        val without=current.filter{it.key!=key}
        if(LearningRules.merge(without,listOf(value),TermCorrections.read(prefs(c).getString(TermCorrections.PREF,"[]").orEmpty())).size!=current.size)return false
        return replace(c,current.map{if(it.key==key)value else it})
    }
    @Synchronized fun undo(c:Context):Boolean {
        val p=prefs(c);val previous=p.getString(BACKUP,null)?:return false
        return p.edit().putString(PREF,previous).remove(BACKUP).commit()
    }
    @Synchronized fun clear(c:Context):Boolean = prefs(c).edit().remove(PREF).remove(BACKUP).remove(HITS).remove(PENDING).commit()
    @Synchronized fun hit(c:Context,keys:List<String>){
        if(keys.isEmpty())return
        val p=prefs(c);val j=try{JSONObject(p.getString(HITS,"{}").orEmpty())}catch(_:Exception){JSONObject()}
        for(key in keys.distinct())j.put(key,(j.optLong(key,0)+1).coerceAtMost(1000000))
        val allowed=rules(c).map{it.key}.toSet()
        val next=JSONObject();for(k in allowed)if(j.has(k))next.put(k,j.optLong(k))
        p.edit().putString(HITS,next.toString()).apply()
    }
    fun hits(c:Context,key:String)=try{JSONObject(prefs(c).getString(HITS,"{}").orEmpty()).optLong(key)}catch(_:Exception){0L}
}
