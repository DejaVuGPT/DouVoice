package app.douvoice.ime

object PolishDelivery {
    /**
     * Echo 1.5.0 always outputs text: the polished draft, or the transcript when polishing is
     * off, skipped or failed (Echo's default fallbackToRawOnPolishError = true).
     */
    @JvmStatic fun autoFill(enabled: Boolean, reason: VoiceJournal.Reason): Boolean =
        if (enabled) reason in setOf(VoiceJournal.Reason.POLISH_APPLIED, VoiceJournal.Reason.POLISH_UNCHANGED, VoiceJournal.Reason.SHORT_REPLY) else reason == VoiceJournal.Reason.POLISH_OFF
}
