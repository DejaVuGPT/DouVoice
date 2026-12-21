package app.douvoice.ime

/** Design tokens from docs/design/design-tokens.json (design-1). Light only. */
object Palette {
    @JvmField val BACKGROUND = 0xFFEFF4F3.toInt()
    @JvmField val SURFACE = 0xFFFFFFFF.toInt()
    @JvmField val INK = 0xFF102F37.toInt()
    @JvmField val SECONDARY = 0xFF526970.toInt()
    @JvmField val PRIMARY = 0xFF116A5D.toInt()
    @JvmField val ON_PRIMARY = 0xFFFFFFFF.toInt()
    @JvmField val RECORDING_ACCENT = 0xFF8FF1CE.toInt()
    @JvmField val RECORDING_SURFACE = 0xFF162F36.toInt()
    @JvmField val WARNING = 0xFFFADBA1.toInt()
    @JvmField val OUTLINE = 0xFFD9E7E3.toInt()

    // Derived from the tokens above (tints of primary / ink), not new hues.
    /** Fill for secondary (tonal) buttons: primary at ~10% on surface. */
    @JvmField val PRIMARY_TONAL = 0xFFE4F0ED.toInt()
    /** Ripple: primary at ~14% alpha. */
    @JvmField val RIPPLE = 0x24116A5D
    /** Switch track when on: primary at 40% alpha. */
    @JvmField val PRIMARY_TRACK = 0x66116A5D
    /** Muted text on the ink banner. */
    @JvmField val ON_INK_MUTED = 0xFFBDE5DF.toInt()

    const val RADIUS_SMALL = 12
    const val RADIUS_CARD = 18
    const val RADIUS_CAPSULE = 26
    const val MIN_TOUCH = 48
    const val PAGE_TITLE_SP = 24
    const val SECTION_TITLE_SP = 16
    const val BODY_SP = 16
    const val CAPTION_SP = 13
    const val CARD_PADDING = 16
    const val ROW_GAP = 12
}
