package app.douvoice.ime

object BubbleRules {
    const val MIN_DIAMETER = 48
    const val DEFAULT_DIAMETER = 54
    const val MAX_DIAMETER = 76
    const val DIAMETER_KEY = "bubbleSizeDp"
    const val LEGACY_SIZE_KEY = "bubbleSize"

    // Ignore floating keyboards and transient zero-sized IME surfaces.
    @JvmStatic fun keyboardTop(width: Int, height: Int, left: Int, top: Int, right: Int, bottom: Int, minTop: Int): Int {
        if (width <= 0 || height <= 0 || top < minTop || top >= height || bottom <= top || bottom < height - height / 8) return height
        val covered = minOf(right, width) - maxOf(0, left)
        return if (covered >= width * 3 / 4) top else height
    }

    // Only extend the wait for a missing window or our own recording card.
    @JvmStatic fun waitForWindow(original: Int, active: Int, ownCard: Boolean, attempt: Int) =
        original >= 0 && active != original && (active < 0 || ownCard) && attempt < 30

    @JvmStatic fun waitForEditor(sameWindow:Boolean, conflicting:Boolean, tries:Int, total:Int) =
        sameWindow && !conflicting && tries < 15 && total < 40
    @JvmStatic fun waitForTap(available:Boolean, enabled:Boolean) = available && enabled
    @JvmStatic fun unchanged(before:String?,now:CharSequence?) = before==null || (now!=null && before.contentEquals(now))
    @JvmStatic fun verifyAgain(blank:Boolean, current:Boolean, pass:Int) = blank && current && pass == 0
    // A separate dp preference keeps the previous small/medium/large selection on upgrade.
    @JvmStatic fun diameter(savedDp: Int, legacySize: Int) = when {
        savedDp > 0 -> clamp(savedDp, MIN_DIAMETER, MAX_DIAMETER)
        legacySize == 0 -> 48
        legacySize == 2 -> 66
        else -> DEFAULT_DIAMETER
    }

    @JvmStatic fun edge(span: Int, diameter: Int, margin: Int) = maxOf(margin, span - diameter - margin)
    @JvmStatic fun bottom(screen: Int, keyboard: Int, diameter: Int, keyboardGap: Int, screenGap: Int) =
        minOf(screen - diameter - screenGap, keyboard - diameter - keyboardGap)
    @JvmStatic fun positionFraction(x: Int, width: Int, size: Int, margin: Int) =
        maxOf(0f, minOf(1f, (x - margin).toFloat() / maxOf(1, width - size - 2 * margin)))
    @JvmStatic fun threshold(mode: Int, slop: Int) = when (mode) {
        0 -> maxOf(1, slop * 2 / 3)
        2 -> slop * 2
        else -> slop
    }
    @JvmStatic fun alpha(level: Int) = (100 - clamp(level, 0, 80)) / 100f
    @JvmStatic fun position(fraction: Float, width: Int, size: Int, margin: Int) =
        margin + Math.round(maxOf(0f, minOf(1f, fraction)) * maxOf(0, width - size - 2 * margin))
    @JvmStatic fun clamp(y: Int, top: Int, bottom: Int) = maxOf(top, minOf(bottom, y))
    @JvmStatic fun show(preview: Boolean, blocked: Boolean, pinned: Boolean, editor: Boolean, node: Boolean) =
        !blocked && (preview || pinned || editor || node)

    @JvmStatic fun target(editor: Boolean, sameWindow: Boolean, oldPackage: String?, newPackage: String?, oldField: Int, newField: Int,
                          hasNode: Boolean, sameNode: Boolean, sameSession: Boolean, start: Int, end: Int, nowStart: Int, nowEnd: Int,
                          composingStart: Int): Boolean {
        val sameIdentity = if (hasNode) sameNode else oldField > 0 || sameSession
        val sameSelection = start == nowStart && end == nowEnd && (start >= 0 && end >= 0 || sameSession)
        val sameField = oldField == newField || hasNode && sameNode
        return editor && sameWindow && oldPackage != null && oldPackage == newPackage && sameField &&
            sameIdentity && sameSelection && composingStart < 0
    }
    @JvmStatic fun customTextNode(editable: Boolean, matchingTextEditor: Boolean, nodeType: Int, knownPlainText: Boolean) =
        editable && (knownPlainText || nodeType == 0 && matchingTextEditor)
    @JvmStatic fun noNewSelection(start: Int, end: Int, nowStart: Int, nowEnd: Int) =
        start <= 0 && end <= 0 && nowStart <= 0 && nowEnd <= 0
    @JvmStatic fun canRefocus(noEditor: Boolean, sameWindow: Boolean, originalNode: Boolean, otherFocusedEditor: Boolean,
                              originallyEmpty: Boolean, alreadyTried: Boolean) =
        noEditor && sameWindow && originalNode && !otherFocusedEditor && originallyEmpty && !alreadyTried
    @JvmStatic fun retryAtFocusedEditor(foreground: Boolean, textEditor: Boolean, commit: Boolean, safeSet: Boolean) =
        foreground && ((textEditor && commit) || safeSet)
    // Use the normal editor callback for a long WeChat draft only when both existing write routes were safe.
    @JvmStatic fun prioritizeLongWeChatIme(pkg: String?, value: String, sameEditor: Boolean, sameSession: Boolean,
                                         safeSet: Boolean, hasConnection: Boolean) =
        pkg == "com.tencent.mm" && sameEditor && sameSession && safeSet && hasConnection &&
            value.codePointCount(0, value.length) >= 80

    @JvmStatic fun directEntry(eligible: Boolean, unchanged: Boolean, focused: Boolean, samePackage: Boolean) =
        eligible && unchanged && focused && samePackage
    @JvmStatic fun confirmedEmptyInsert(refreshed: Boolean, sameTarget: Boolean, hint: Boolean, actual: CharSequence?, expected: String) =
        refreshed && sameTarget && !hint && actual != null && expected.isNotEmpty() && expected.contentEquals(actual)
    @JvmStatic fun emptyFieldFallback(sameNode: Boolean, foreground: Boolean, safeType: Boolean, action: Boolean,
                                      initiallyEmpty: Boolean, stillEmpty: Boolean, composing: Boolean) =
        sameNode && foreground && safeType && action && initiallyEmpty && stillEmpty && !composing
}
