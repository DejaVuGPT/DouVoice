package app.douvoice.ime

import android.app.AlertDialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.*
import android.view.*
import android.widget.*

internal class Frost(val c:Context){
    fun dp(n:Int)=(n*c.resources.displayMetrics.density+.5f).toInt()
    val danger=0xffac3542.toInt()
    fun surface(radius:Int=22,opaque:Boolean=false)=GradientDrawable(
        GradientDrawable.Orientation.TL_BR,
        if(opaque)intArrayOf(0xfaffffff.toInt(),0xf2e9f9f7.toInt(),0xf5e8f0ff.toInt())
        else intArrayOf(0xf1ffffff.toInt(),0xbfffffff.toInt(),0xd9ffffff.toInt())
    ).apply{cornerRadius=dp(radius).toFloat();setStroke(dp(1),0xeeffffff.toInt())}
    fun tint(color:Int,radius:Int=16)=GradientDrawable().apply{cornerRadius=dp(radius).toFloat();setColor(color)}
    fun press(background:Drawable?=null,radius:Int=16):RippleDrawable {
        val mask=tint(Color.WHITE,radius)
        if(background is GradientDrawable)mask.cornerRadius=background.cornerRadius
        return RippleDrawable(ColorStateList.valueOf(Palette.RIPPLE),background,mask)
    }
    fun cardList(list:ListView){
        // Each row supplies its own shaped feedback. A ListView selector paints behind the corners.
        list.selector=ColorDrawable(Color.TRANSPARENT)
        list.scrollBarStyle=View.SCROLLBARS_OUTSIDE_OVERLAY
        list.scrollBarSize=dp(2)
        list.isScrollbarFadingEnabled=true
    }
    fun style(v:TextView,primary:Boolean=false,negative:Boolean=false){
        v.apply{
            minHeight=dp(48);minimumHeight=dp(48);gravity=Gravity.CENTER
            setTypeface(null,Typeface.BOLD);textSize=15f
            setTextColor(if(negative)danger else if(primary)Color.WHITE else Palette.PRIMARY)
            stateListAnimator=null;elevation=0f;isAllCaps=false;clipToOutline=true
            background=press(if(primary)GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(0xff11695e.toInt(),0xff147769.toInt())).apply{cornerRadius=dp(18).toFloat()}
                else tint(if(negative)0x10b22e41 else 0x15116a5d,18),18)
            setPadding(dp(10),dp(5),dp(10),dp(5))
        }
    }
    fun dialog(d:AlertDialog):AlertDialog {
        d.window?.apply{
            setBackgroundDrawable(surface(28,true))
            setDimAmount(.22f)
        }
        d.show()
        d.window?.setLayout(minOf(dp(440),c.resources.displayMetrics.widthPixels-dp(32)),-2)
        for(i in listOf(-1,-2,-3)) d.getButton(i)?.apply{
            if(visibility==View.VISIBLE){
                style(this,i==-1)
                (parent as? LinearLayout)?.apply {
                    isBaselineAligned=false
                    layoutParams=layoutParams.apply{height=ViewGroup.LayoutParams.WRAP_CONTENT}
                    setPadding(dp(8),dp(10),dp(8),dp(12))
                }
                layoutParams=layoutParams.apply{
                    height=ViewGroup.LayoutParams.WRAP_CONTENT
                    if(this is ViewGroup.MarginLayoutParams)setMargins(dp(3),0,dp(3),0)
                }
            }
        }
        return d
    }
    private var popup:PopupWindow?=null
    fun close(){popup?.dismiss();popup=null}
    fun menu(anchor:View,actions:Map<String,()->Unit>){
        if(!anchor.isAttachedToWindow || actions.isEmpty())return
        close()
        val frame=Rect()
        anchor.getWindowVisibleDisplayFrame(frame)
        val pos=IntArray(2);anchor.getLocationOnScreen(pos)
        val margin=dp(10)
        val width=minOf(dp(196),frame.width()-margin*2)
        if(width<=0)return
        val panel=LinearLayout(c).apply{
            orientation=LinearLayout.VERTICAL
            setPadding(dp(6),dp(6),dp(6),dp(6))
        }
        val scroll=ScrollView(c).apply{addView(panel);isVerticalScrollBarEnabled=true;scrollBarSize=dp(2);overScrollMode=View.OVER_SCROLL_NEVER}
        val win=PopupWindow(scroll,width,-2,true).apply{
            setBackgroundDrawable(surface(22,true));elevation=dp(12).toFloat()
            isOutsideTouchable=true;inputMethodMode=PopupWindow.INPUT_METHOD_NOT_NEEDED
            setOnDismissListener{popup=null}
        }
        actions.entries.forEachIndexed{i,(title,action)->
            if(i>0)panel.addView(View(c).apply{setBackgroundColor(0x19102f37)},LinearLayout.LayoutParams(-1,1).apply{setMargins(dp(12),0,dp(12),0)})
            panel.addView(TextView(c).apply{
                text=title;textSize=15f;minHeight=dp(48);gravity=Gravity.CENTER_VERTICAL
                setPadding(dp(14),dp(6),dp(10),dp(6))
                setTextColor(if(title.startsWith("删除"))danger else Palette.INK)
                background=press()
                setOnClickListener{win.dismiss();action()}
            },LinearLayout.LayoutParams(-1,-2))
        }
        panel.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.UNSPECIFIED)
        val below=frame.bottom-margin-pos[1]-anchor.height
        val above=pos[1]-frame.top-margin
        val down=below>=panel.measuredHeight || below>=above
        win.height=minOf(panel.measuredHeight,maxOf(below,above).coerceAtLeast(dp(54)),(frame.height()*.62f).toInt())
        val x=(pos[0]+anchor.width-width).coerceIn(frame.left+margin,frame.right-margin-width)
        val y=if(down)pos[1]+anchor.height else pos[1]-win.height
        popup=win
        win.showAtLocation(anchor.rootView,Gravity.TOP or Gravity.LEFT,x,y)
    }
    // Soft colour fields behind translucent surfaces. Keep text outside the effect.
    fun backdrop(): android.graphics.drawable.Drawable {
        fun glow(x: Float, y: Float, tint: Int) =
            GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(tint, tint and 0xffffff)).apply {
                gradientType = GradientDrawable.RADIAL_GRADIENT
                setGradientCenter(x, y)
                gradientRadius = dp(325).toFloat()
            }
        return android.graphics.drawable.LayerDrawable(arrayOf(
            android.graphics.drawable.ColorDrawable(0xffeaf4f8.toInt()),
            glow(.03f, .1f, 0xff84e6cf.toInt()),
            glow(.98f, .46f, 0xffaecafa.toInt()),
            glow(.16f, .94f, 0xff99e5df.toInt())))
    }

}
