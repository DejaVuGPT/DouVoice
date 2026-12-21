package app.douvoice.ime

/** Chinese dictation -> English output (Echo 1.5.0 "英文直译"). */
object Translate {
    /** Saved once on the home screen and read at the start of each recording. */
    const val PREF = "translateDefault"
    @JvmStatic fun english(clean: Boolean, saved: Boolean) = clean && saved
    @JvmStatic fun label(clean: Boolean, saved: Boolean) = if (english(clean, saved)) "中转英" else "中文"

    /** Echo refuses to start an English recording unless AI is on and the LLM is configured. */
    @JvmStatic fun ready(enabled: Boolean, configured: Boolean): Boolean = enabled && configured

    /** The saved output language applies to the entire recording. */
    @JvmStatic fun mode(english: Boolean): OutputMode = if (english) OutputMode.TRANSLATE_TO_ENGLISH else OutputMode.POLISH
}
