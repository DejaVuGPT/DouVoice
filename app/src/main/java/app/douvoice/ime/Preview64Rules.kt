package app.douvoice.ime

object Preview64Rules {
    const val MAX_PINNED=2
    @JvmStatic fun canPin(current:Int)=current in 0 until MAX_PINNED
    @JvmStatic fun canExpand(linesClipped:Boolean,measuredFullHeight:Int,availableBodyHeight:Int)=
        linesClipped || measuredFullHeight>availableBodyHeight
}
