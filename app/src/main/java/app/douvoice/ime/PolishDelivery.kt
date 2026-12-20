package app.douvoice.ime

object PolishDelivery {
    @JvmStatic fun autoFill(enabled: Boolean, reason: VoiceJournal.Reason): Boolean =
        !enabled || reason == VoiceJournal.Reason.POLISH_APPLIED ||
            reason == VoiceJournal.Reason.POLISH_UNCHANGED ||
            reason == VoiceJournal.Reason.SHORT_REPLY // the optional old non-Chinese local mode
}
