package app.douvoice.ime
import java.io.*
import java.net.*
import javax.net.ssl.SSLException
import org.json.JSONObject

/** Retry only transient failures; discard incomplete responses; cancellation always wins. */
internal object PolishRetry {
    @JvmStatic fun retryable(e:Exception):Boolean = when(e) {
        is Net.HttpError -> e.code in setOf(408,425,500,502,503,504) || (e.code==429 && e.deferred)
        is Net.InterruptedStream -> true
        is SocketTimeoutException, is SocketException, is UnknownHostException, is EOFException -> true
        is SSLException, is InterruptedIOException -> false
        else -> false
    }
    fun run(body:JSONObject,call:PolishCall,transport:EchoPolisher.Transport):String {
        var delay=1000L
        val original=body.toString()
        while(true) {
            call.checkOpen()
            try { return transport.send(JSONObject(original),call) }
            catch(e:Exception) {
                call.checkOpen()
                if(!retryable(e)) throw e
                call.retryCause(e)
                val pause=maxOf(delay,if(e is Net.HttpError) e.retryAfterMs else 0)
                val started=Net.monotonicMs()
                var remaining=pause
                while(remaining>0) {
                    call.checkOpen()
                    try { Thread.sleep(minOf(remaining,250L)) } catch(_:InterruptedException) {
                        Thread.currentThread().interrupt(); throw InterruptedIOException()
                    }
                    remaining=pause-(Net.monotonicMs()-started)
                }
                call.retry(Net.monotonicMs()-started)
                delay=minOf(30_000L,delay*2)
            }
        }
    }
}
