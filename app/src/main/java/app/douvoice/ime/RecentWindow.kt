package app.douvoice.ime

class RecentWindow {
    private val batch=10
    var limit=batch
        private set
    data class More(val shown:Int)
    fun footer(fetched:Int)=if(fetched>limit) More(limit) else null
    fun append(more:More):Boolean {
        if(more.shown!=limit)return false
        limit+=batch
        return true
    }
    fun reset(){limit=batch}
}
