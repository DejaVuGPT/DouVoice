package app.douvoice.ime

object PolishDelivery {
    /**
     * Echo 1.5.0 always outputs text: the polished draft, or the transcript when polishing is
     * off, skipped or failed (Echo's default fallbackToRawOnPolishError = true).
     */
    @JvmStatic fun autoFill(enabled: Boolean, reason: VoiceJournal.Reason): Boolean =
        reason != VoiceJournal.Reason.CANCELLED && reason != VoiceJournal.Reason.INTERRUPTED
}
