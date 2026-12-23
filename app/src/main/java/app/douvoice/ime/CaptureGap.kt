package app.douvoice.ime
class CaptureGap(private var lastMs:Long) {
    var lost=false
        private set
    fun observe(nowMs:Long,bytes:Int):Boolean {
        if(lost) return true
        val duration=if(bytes>0)(bytes+31L)/32L else 0
        if(bytes<0 || bytes%2!=0 || nowMs-lastMs-duration>=5000L) lost=true
        if(bytes>0 && !lost) lastMs=nowMs
        return lost
    }
}
