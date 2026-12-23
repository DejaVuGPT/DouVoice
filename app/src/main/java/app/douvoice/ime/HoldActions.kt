package app.douvoice.ime

/** Only a completed hold may choose an action; the caller owns tap and drag classification. */
object HoldActions {
    const val TRANSLATE="holdTranslate64"
    const val RECORD="holdRecord64"
    enum class Action { NONE, TRANSLATE, RECORD }
    @JvmStatic fun choose(translate:Boolean,record:Boolean,dx:Float,dy:Float,threshold:Float):Action {
        if(!translate && !record)return Action.NONE
        if(translate && !record)return Action.TRANSLATE
        if(record && !translate)return Action.RECORD
        if(kotlin.math.abs(dx)<threshold || kotlin.math.abs(dx)<=kotlin.math.abs(dy))return Action.NONE
        return if(dx<0)Action.TRANSLATE else Action.RECORD
    }
    fun hint(translate:Boolean,record:Boolean,selected:Action=Action.NONE)=when(selected) {
        Action.TRANSLATE->"松手开始中译英"
        Action.RECORD->"松手开始本地录音"
        else->when {
            translate && record -> "← 中译英     本地录音 →"
            translate -> "松手开始中译英"
            record -> "松手开始本地录音"
            else -> "长按已关闭"
        }
    }
}

