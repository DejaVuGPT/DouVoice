package app.douvoice.ime

import android.view.WindowManager.LayoutParams

object CapturePolicy {
    const val FLAGS = LayoutParams.FLAG_NOT_FOCUSABLE or LayoutParams.FLAG_NOT_TOUCH_MODAL
    const val SOFT_INPUT = LayoutParams.SOFT_INPUT_STATE_UNCHANGED or LayoutParams.SOFT_INPUT_ADJUST_NOTHING
    @JvmStatic fun canTransfer(overlay: Boolean, current: Boolean, visible: Boolean,
                               startedAudio: Boolean, stopping: Boolean) =
        overlay && current && visible && !startedAudio && !stopping
}
