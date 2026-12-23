package app.douvoice.ime

/** One immutable settings snapshot per recording. Only parse the glossary on first use. */
class SessionConfig @JvmOverloads constructor(values: Map<String, *>, outputEnglish:Boolean?=null) {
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
    fun audio(cacheDir: java.io.File): AudioSession {
        val endpoint = getString("asr", Setup.WH)
        val words = if (endpoint == Echo.URL) vocab.terms.joinToString("\n") else ""
        return AudioSession(endpoint,getString("ak",""),getString("am","whisper-1"),words,null,null,cacheDir)
    }

    fun needsModel(text:String, translate:Boolean=english) = enabled && configured &&
        (translate || Graphemes.count(text.trim(),EchoPolisher.MIN_CHARS_TO_POLISH) >= EchoPolisher.MIN_CHARS_TO_POLISH)

    fun prepare(raw:String):String = TermCorrections.apply(raw,
        if (needsModel(raw)) corrections.filter { it.context.isNotEmpty() } else corrections)

    /** Explicit history actions override the live language and never borrow live context. */
    internal fun process(text:String, app:String?, history:String?, call:PolishCall, translate:Boolean=english):PolishResult {
        val effort = when {
            !enabled || !configured -> PolishReasoning.DEFAULT
            translate -> PolishReasoning.savedTranslate(getString(PolishReasoning.TRANSLATE_PREF,"{}"),url,model)
            else -> PolishReasoning.saved(getString(PolishReasoning.PREF,"{}"),url,model)
        }
        val settings = EchoPolisher.Settings(model,if(enabled && configured) vocab else Vocab(),url,effort,
            if(translate) OutputMode.TRANSLATE_TO_ENGLISH else OutputMode.POLISH)
        val edit = EchoPolish.Edit { body,child -> Net.streamPolish(url,key,body,child) }
        return if (translate) EchoPolish.translate(text,enabled,configured,app,settings,call,edit)
        else EchoPolish.run(text,enabled,configured,app,history,settings,call,edit)
    }

    private companion object {
        val KEYS=setOf("asr","ak","am","cloud","clean","url","key","model","vocab",TermCorrections.PREF,
            PolishReasoning.PREF,PolishReasoning.TRANSLATE_PREF,Translate.PREF,Translate.READ)
    }
}
