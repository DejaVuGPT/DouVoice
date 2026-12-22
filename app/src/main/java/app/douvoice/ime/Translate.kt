package app.douvoice.ime

/** Chinese dictation -> English output (Echo 1.5.0 "英文直译"). */
object Translate {
    @JvmStatic fun speechParts(text:String, limit:Int):List<String> {
        require(limit >= 2)
        val parts = ArrayList<String>()
        var at = 0
        while (at < text.length) {
            var end = minOf(at + limit,text.length)
            if (end < text.length) {
                val space = text.lastIndexOf(' ',end-1)
                if (space > at) end = space + 1
                else if (text[end-1].isHighSurrogate()) end--
            }
            parts.add(text.substring(at,end))
            at = end
        }
        return parts
    }
    const val READ = "readOnTranslation61"
    const val SPEED = "englishSpeechRate"
    @JvmStatic fun shouldRead(enabled:Boolean, translated:Boolean, success:Boolean) = enabled && translated && success
    @JvmStatic fun previewMillis(english:Boolean,recovery:Boolean,expanded:Boolean):Long =
        if(english || recovery || expanded) 0L else 4000L
    @JvmStatic fun rate(percent:Int) = percent.coerceIn(70,140)/100f
    /** Saved once on the home screen and read at the start of each recording. */
    const val PREF = "translateDefault"
    @JvmStatic fun english(clean: Boolean, saved: Boolean) = clean && saved
    @JvmStatic fun label(clean: Boolean, saved: Boolean) = if (english(clean, saved)) "中转英" else "中文"

    /** Echo refuses to start an English recording unless AI is on and the LLM is configured. */
    @JvmStatic fun ready(enabled: Boolean, configured: Boolean): Boolean = enabled && configured

    /** The saved output language applies to the entire recording. */
    @JvmStatic fun mode(english: Boolean): OutputMode = if (english) OutputMode.TRANSLATE_TO_ENGLISH else OutputMode.POLISH
}
