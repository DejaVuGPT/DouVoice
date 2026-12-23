package app.douvoice.ime

object HomePages {
    const val SIZE=10
    @JvmStatic fun count(total:Int)=((total.coerceAtLeast(0)+SIZE-1)/SIZE).coerceAtLeast(1)
    @JvmStatic fun clamp(page:Int,total:Int)=page.coerceIn(0,count(total)-1)
}
