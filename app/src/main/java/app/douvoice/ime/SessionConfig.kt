package app.douvoice.ime

/** One immutable settings snapshot per recording. Only parse the glossary on first use. */
class SessionConfig @JvmOverloads constructor(values: Map<String, *>, outputEnglish:Boolean?=null, private val learningObserver:((List<String>)->Unit)?=null) {
    private val fields = values.filterKeys { it in KEYS }
    fun getString(name: String, fallback: String) = fields[name] as? String ?: fallback
    fun getBoolean(name: String, fallback: Boolean) = fields[name] as? Boolean ?: fallback
    val enabled = getBoolean("clean", false)
    val english = outputEnglish ?: Translate.english(enabled, getBoolean(Translate.PREF, false))
    private val url = getString("url", Setup.DS)
    private val key = getString("key", "")
    private val model = getString("model", "")
    val configured = key.isNotBlank() && model.isNotBlank() && !key.any{it.isISOControl()} && !model.any{it.isISOControl()} && Net.valid(url)
    private val corrections by lazy { TermCorrections.read(getString(TermCorrections.PREF, "[]")) }
    private val vocab by lazy { Vocab.from(getString("vocab", ""), corrections) }
    private val learned by lazy {if(!getBoolean(LearningStore.ENABLED,true))emptyList() else LearningRules.read(getString(LearningStore.PREF,"[]")).filter{r->
        r.kind!="correction" || corrections.none{it.wrong.equals(r.wrong,true)}
    }}
    fun audio(cacheDir: java.io.File): AudioSession {
        val endpoint = getString("asr", Setup.WH)
        val words = asrHotwords(endpoint)
        return AudioSession(endpoint,getString("ak",""),getString("am","whisper-1"),words,null,null,cacheDir)
    }

    /** ASR cannot know the spoken context before decoding. Never feed all learned words as a global corpus. */
    @JvmOverloads fun asrHotwords(endpoint:String=getString("asr",Setup.WH)):String =
        if(endpoint==Echo.URL && getBoolean("asrManualHotwords070",false))
            vocab.terms.filter{LearningRules.safeText(it) && it.length<=40 && !LearningRules.everyday(it)}.distinct().take(12).joinToString("\n")
        else ""

    fun needsModel(text:String, translate:Boolean=english) = enabled && configured &&
        (translate || Graphemes.count(text.trim(),EchoPolisher.MIN_CHARS_TO_POLISH) >= EchoPolisher.MIN_CHARS_TO_POLISH)

    fun prepare(raw:String):String {
        val manual=TermCorrections.apply(raw,if(needsModel(raw))corrections.filter{it.context.isNotEmpty()}else corrections)
        // The model sees contextual suggestions, not replacements, when AI is available.
        // Only a unique, same-sentence mapping is eligible for conservative local fallback.
        if(needsModel(raw))return manual
        val selected=LearningRules.relevant(learned,manual).filter{it.kind=="correction"}
            .groupBy{it.wrong.lowercase(java.util.Locale.ROOT)}.values.filter{it.size==1}.flatten()
        val entries=selected.map{TermCorrections.Entry(it.wrong,it.right,it.cue)}
        val result=TermCorrections.apply(manual,entries)
        if(result!=manual)learningObserver?.invoke(selected.filter{r->
            TermCorrections.mention(r.wrong).matcher(manual).find() &&
                TermCorrections.apply(manual,listOf(TermCorrections.Entry(r.wrong,r.right,r.cue)))!=manual
        }.map{it.key})
        return result
    }

    @JvmOverloads fun analyzeLearning(inputs:List<LearningInput>,call:PolishCall,transport:EchoPolisher.Transport=EchoPolisher.Transport{body,child->Net.streamPolish(url,key,body,child)}):List<LearnedRule>{
        if(!enabled || !configured || inputs.isEmpty() || inputs.size>LearningRules.SAMPLE_LIMIT)return emptyList()
        val body=LearningRules.request(model,inputs)
        val effort=PolishReasoning.saved(getString(PolishReasoning.PREF,"{}"),url,model)
        if(!EchoPolisher.reasoningEnabled(effort))body.put("temperature",EchoPolisher.TEMPERATURE)
        val host=try{java.net.URI(url).host}catch(_:Exception){null}
        PolishReasoning.apply(body,host,Net.isGo(url),model,effort)
        val result=transport.send(body,call)
        check(LearningRules.validResponse(result)) { "Invalid learning response" }
        return LearningRules.parse(result,inputs)
    }

    /** Explicit history actions override the live language and never borrow live context. */
    internal fun process(text:String, app:String?, history:String?, call:PolishCall, translate:Boolean=english):PolishResult {
        val effort = when {
            !enabled || !configured -> PolishReasoning.DEFAULT
            translate -> PolishReasoning.savedTranslate(getString(PolishReasoning.TRANSLATE_PREF,"{}"),url,model)
            else -> PolishReasoning.saved(getString(PolishReasoning.PREF,"{}"),url,model)
        }
        // Keep the candidate inventory local; Vocab.scoped sends only source-anchored terms per chunk.
        val approved=learned.filter{it.enabled && LearningRules.usableTerm(it)}
        val adapted=Vocab((vocab.terms+approved.filter{it.kind=="word"}.map{it.right}).distinct(),vocab.mappings,approved.filter{it.kind=="correction"})
        val settings = EchoPolisher.Settings(model,if(enabled && configured) adapted else Vocab(),url,effort,
            if(translate) OutputMode.TRANSLATE_TO_ENGLISH else OutputMode.POLISH,
            if(translate)"" else LearningRules.stylePrompt(learned))
        val edit = EchoPolish.Edit { body,child -> Net.streamPolish(url,key,body,child) }
        return if (translate) EchoPolish.translate(text,enabled,configured,app,settings,call,edit)
        else EchoPolish.run(text,enabled,configured,app,history,settings,call,edit)
    }

    private companion object {
        val KEYS=setOf("asr","ak","am","cloud","clean","url","key","model","vocab",TermCorrections.PREF,
            PolishReasoning.PREF,PolishReasoning.TRANSLATE_PREF,Translate.PREF,Translate.READ,LearningStore.PREF,LearningStore.ENABLED,"asrManualHotwords070")
    }
}
