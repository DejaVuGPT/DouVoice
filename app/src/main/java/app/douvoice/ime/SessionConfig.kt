package app.douvoice.ime

/** Single atomic preference snapshot. Never log or persist a second copy of credentials. */
class SessionConfig(values: Map<String, *>) {
    private val fields = values.filterKeys { it in setOf("asr","ak","am","cloud","clean","url","key","model","vocab",TermCorrections.PREF,PolishReasoning.PREF,PolishReasoning.TRANSLATE_PREF,Translate.PREF) }
    fun getString(name: String, fallback: String) = fields[name] as? String ?: fallback
    fun getBoolean(name: String, fallback: Boolean) = fields[name] as? Boolean ?: fallback
    fun audio(cacheDir: java.io.File) = AudioSession(getString("asr", Setup.WH),getString("ak",""),getString("am","whisper-1"),getString("vocab",""),null,null,cacheDir)
}
