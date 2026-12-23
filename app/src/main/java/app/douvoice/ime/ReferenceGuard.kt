package app.douvoice.ime

import java.text.Normalizer
import java.util.Locale

/** Narrow high-confidence checks, not a general semantic judge.
 * No deletion of model output: reject a suspicious result and retry without auxiliary references.
 */
class ReferenceGuard(source:String,vocab:Vocab,preceding:String?,recent:String?,app:String?){
    private val raw=source
    private val scoped=vocab.scoped(source,preceding)
    private val allowed=(scoped.terms+scoped.mappings.map{it.second}+scoped.contextual.map{it.right}).distinct()
    private val contextNames=listOfNotNull(preceding,recent,app).flatMap{names.findAll(it).map{m->m.value}.toList()}
    private val candidates=(vocab.terms+vocab.mappings.map{it.second}+vocab.contextual.map{it.right}+contextNames)
        .distinctBy{compact(it)}.filter{named(it)&&!anchored(raw,it)&&allowed.none{a->compact(a)==compact(it)}}
    private val sourceEnglish=!raw.any{Character.UnicodeScript.of(it.code)==Character.UnicodeScript.HAN}
    fun suspect(output:String):Boolean{
        if(output.isBlank())return false
        val copied=candidates.filter{anchored(output,it)}
        // Mixed-language paraphrase can legitimately translate a single name. Reject a cluster,
        // or a single unanchored explicit reference in already-English speech.
        if(copied.size>=2 || sourceEnglish && copied.isNotEmpty())return true
        val items=listItems.findAll(output).filter{m->named(m.value.trim())}.toList()
        val unexplained=items.filter{m->!anchored(raw,m.value)&&allowed.none{a->compact(a)==compact(m.value)}} 
        // A compact inserted enumeration is especially characteristic of a glossary dump.
        // Do not treat a genuine source enumeration as new content merely because it was translated.
        val separators=raw.count{it in ",，、;；"}
        for(i in unexplained.indices){
            val batch=unexplained.drop(i).takeWhile{it.range.first-unexplained[i].range.first<=180}
                .map{compact(it.value)}.distinct()
            if(batch.size>=3 && (sourceEnglish || batch.size>=separators+2))return true
        }
        return false
    }
    companion object{
        private val names=Regex("(?<![A-Za-z0-9_])[A-Z][A-Za-z0-9_-]{1,30}(?:[ \\t]+[A-Z][A-Za-z0-9_-]{1,30}){0,2}(?![A-Za-z0-9_])")
        private val listItems=Regex("(?<![A-Za-z0-9_])[A-Z][A-Za-z0-9_-]{1,30}(?:[ \\t]+[A-Z][A-Za-z0-9_-]{1,30}){0,2}(?=\\s*[,，、])")
        private val ordinary=setOf("The","This","That","These","Those","There","They","Then","However","But","And","Yes","No","Okay","First","Second","Third","Finally","Also","Today","Tomorrow","Please","Thanks","Thank you","Actually","For example","In addition","In fact","In short","Of course","So","We","You","It","She","He","My","Our","Your","After","Before","When","While","If","Now","Next")
        private fun compact(s:String)=Normalizer.normalize(s,Normalizer.Form.NFKC).lowercase(Locale.ROOT).replace(Regex("[ \\t_-]+"),"")
        private fun named(s:String)=s.length in 2..80 && names.matches(s.trim()) && s.trim() !in ordinary && LearningRules.safeText(s)
        @JvmStatic fun anchored(text:String,term:String):Boolean{
            if(term.isBlank())return false
            if(TermCorrections.mention(term).matcher(text).find())return true
            if(!term.any{it in 'A'..'Z'||it in 'a'..'z'})return false
            // Spelling variants such as Chat GPT / ChatGPT are the same identifier, not an insertion.
            val t=compact(term)
            if(t.length<4)return false
            val pieces=term.trim().split(Regex("[ \\t_-]+")).filter{it.isNotBlank()}
            if(pieces.size>1 && TermCorrections.mention(t).matcher(text.replace(Regex("[_-]"),"")).find())return true
            val words=Regex("[A-Za-z0-9_]+").findAll(text).toList()
            for(i in words.indices){
                var joined=""
                for(j in i until minOf(words.size,i+4)){
                    if(j>i && !text.substring(words[j-1].range.last+1,words[j].range.first).matches(Regex("[ \\t_-]+")))break
                    joined+=compact(words[j].value)
                    if(joined==t)return true
                    if(joined.length>=t.length)break
                }
            }
            return false
        }
    }
}
