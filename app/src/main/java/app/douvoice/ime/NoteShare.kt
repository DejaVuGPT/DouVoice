package app.douvoice.ime

import android.app.AlertDialog
import android.content.*
import android.graphics.*
import android.text.*
import android.widget.*
import androidx.core.content.FileProvider
import java.io.File

internal object NoteShare {
    private enum class Target(val label:String, val pkg:String) {
        X("X","com.twitter.android"), WECHAT("微信","com.tencent.mm"),
        THREADS("Threads","com.instagram.barcelona"), INSTAGRAM("Instagram","com.instagram.android")
    }
    fun open(c:Setup, body:String,anchor:android.view.View,frost:Frost) {
        val options=linkedMapOf<String,()->Unit>()
        for(target in Target.values()){
            if(target==Target.INSTAGRAM) options["Instagram · 图卡"]={preview(c,body,target)}
            else options[target.label+" · 文字"]={text(c,body,target)}
        }
        options["更多应用 · 文字"]={text(c,body,null)}
        options["更多应用 · 图卡"]={preview(c,body,null)}
        frost.menu(anchor,options)
    }
    private fun text(c:Setup,body:String,target:Target?){
        send(c,Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,body),target)
    }
    private fun send(c:Setup,intent:Intent,target:Target?) {
        try {
            if(target!=null) c.startActivity(intent.setPackage(target.pkg))
            else c.startActivity(Intent.createChooser(intent,"分享"))
        } catch(_:RuntimeException) {
            if(target!=null) AlertDialog.Builder(c).setMessage("${target.label} 暂时无法接收，改用系统分享？")
                .setPositiveButton("选择应用"){_,_->send(c,intent.setPackage(null),null)}.setNegativeButton("取消",null).show()
            else Toast.makeText(c,"无法分享，请尝试复制正文",Toast.LENGTH_LONG).show()
        }
    }
    fun clean(c:Context) {
        val dir=File(c.cacheDir,"cards")
        Thread { dir.listFiles()?.filter { it.lastModified()<System.currentTimeMillis()-86400000L }?.forEach { it.delete() } }.start()
    }
    private fun preview(c:Setup,body:String,target:Target?) {
        val paint=TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color=Palette.INK }
        val layout=if(body.length>2000)null else listOf(64,52,42,34).firstNotNullOfOrNull { size ->
            paint.textSize=size.toFloat()
            StaticLayout.Builder.obtain(body,0,body.length,paint,860).setLineSpacing(8f,1.1f).build().takeIf { it.height<=1010 }
        }
        if(layout==null) {
            AlertDialog.Builder(c).setMessage("全文放不下一张图卡，改用文字分享？")
                .setPositiveButton("分享全文"){_,_->send(c,Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,body),null)}
                .setNegativeButton("取消",null).show()
            return
        }
        val bmp=Bitmap.createBitmap(1080,1350,Bitmap.Config.ARGB_8888)
        Canvas(bmp).apply {
            val p=Paint(Paint.ANTI_ALIAS_FLAG)
            p.shader=LinearGradient(0f,0f,1080f,1350f,0xff92edcf.toInt(),0xffb2cbff.toInt(),Shader.TileMode.CLAMP)
            drawPaint(p);p.shader=null;p.color=0xcaffffff.toInt()
            drawRoundRect(48f,48f,1032f,1302f,64f,64f,p)
            save();translate(110f,620f-layout.height/2);layout.draw(this);restore()
            p.color=Palette.PRIMARY;p.textSize=34f
            drawCircle(148f,1199f,39f,Paint().apply{color=Palette.INK;isAntiAlias=true})
            val canvas=this
            c.getDrawable(R.drawable.mark)?.apply { setBounds(90,1141,206,1257);draw(canvas) }
            drawText("豆豆语音",210f,1212f,p)
        }
        AlertDialog.Builder(c).setTitle("图卡预览").setView(ImageView(c).apply {
            setImageBitmap(bmp);adjustViewBounds=true;maxHeight=c.resources.displayMetrics.heightPixels*3/5
        }).setNegativeButton("取消",null).setPositiveButton(if(target!=null)"打开 ${target.label}" else "选择应用"){_,_->
            Thread {
                try {
                    val file=File.createTempFile("note-",".png",File(c.cacheDir,"cards").apply{mkdirs()})
                    file.outputStream().use { check(bmp.compress(Bitmap.CompressFormat.PNG,100,it)) }
                    val uri=FileProvider.getUriForFile(c,c.packageName+".cards",file)
                    c.runOnUiThread {
                        if(!c.isDestroyed && !c.isFinishing) send(c,Intent(Intent.ACTION_SEND).setType("image/png")
                            .putExtra(Intent.EXTRA_STREAM,uri).apply{clipData=ClipData.newRawUri("图卡",uri)}
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),target)
                    }
                } catch(_:Exception){c.runOnUiThread{Toast.makeText(c,"图卡保存失败",Toast.LENGTH_SHORT).show()}}
            }.start()
        }.show()
    }
}
