package app.douvoice.ime

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import org.json.JSONArray

/** Public GitHub lookup, only on request. No user-specific values leave the app. */
object ReleaseUpdates {
    const val PAGE = "https://github.com/DejaVuGPT/DouVoice/releases"
    private const val API = "https://api.github.com/repos/DejaVuGPT/DouVoice/releases?per_page=20"
    private const val MAX_BYTES = 768 * 1024
    private val versionPattern = Regex("""^v?(0|[1-9][0-9]{0,5})\.(0|[1-9][0-9]{0,5})\.(0|[1-9][0-9]{0,5})$""")
    private fun numeric(tag: String): List<Int>? = versionPattern.matchEntire(tag)
        ?.groupValues?.drop(1)?.map { it.toInt() }
    private fun compare(a: List<Int>,b: List<Int>): Int {
        for (i in 0..2) if (a[i] != b[i]) return a[i].compareTo(b[i])
        return 0
    }

    @JvmStatic fun available(current: String, plus: Boolean, json: String): String? {
        var best = numeric(current) ?: throw IOException("Invalid local version")
        var found: String? = null
        val list = JSONArray(json)
        for (i in 0 until minOf(20,list.length())) {
            val release = list.optJSONObject(i) ?: continue
            if (release.optBoolean("draft",true)) continue
            val candidate = numeric(release.optString("tag_name")) ?: continue
            if (compare(candidate,best)<=0) continue
            val version = candidate.joinToString(".")
            val stem = "DouVoice-" + version
            val suffixes = if (plus) listOf("-Plus.apk","-Kotlin-Plus-community.apk","-Java-Plus-community.apk")
                else listOf(".apk","-Kotlin-Standard-community.apk","-Java-Standard-community.apk")
            val assets = release.optJSONArray("assets") ?: continue
            val hasMatchingApk = (0 until assets.length()).any { n ->
                val asset = assets.optJSONObject(n) ?: return@any false
                asset.optString("state","uploaded") == "uploaded" &&
                    suffixes.any { asset.optString("name") == stem + it }
            }
            if (!hasMatchingApk) continue
            best = candidate
            found = version
        }
        return found
    }

    @Throws(Exception::class)
    fun check(current: String, plus: Boolean): String? {
        val connection = URL(API).openConnection() as HttpsURLConnection
        try {
            connection.requestMethod = "GET"
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 6500
            connection.readTimeout = 6500
            connection.useCaches = false
            connection.setRequestProperty("Accept","application/vnd.github+json")
            connection.setRequestProperty("User-Agent","DouVoice-ReleaseCheck")
            if (connection.responseCode != 200) throw IOException("Release check failed")
            val bytes = ByteArrayOutputStream()
            connection.inputStream.use { source ->
                val buffer = ByteArray(8192)
                var count = source.read(buffer)
                val limit = android.os.SystemClock.elapsedRealtime() + 6500L
                while (count != -1) {
                    if (bytes.size()+count > MAX_BYTES || android.os.SystemClock.elapsedRealtime() > limit)
                        throw IOException("Release response exceeded limit")
                    bytes.write(buffer,0,count)
                    count=source.read(buffer)
                }
            }
            return available(current,plus,bytes.toString(Charsets.UTF_8.name()))
        } finally { connection.disconnect() }
    }
}
