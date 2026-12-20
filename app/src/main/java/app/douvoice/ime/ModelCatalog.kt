package app.douvoice.ime

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import org.json.*

class ModelCatalog(json: String, current: String, model: String, key: String) {
    companion object {
        const val GO = "https://opencode.ai/inference/go/openai/v1/chat/completions"
        const val DS = "https://api.deepseek.com/chat/completions"
        const val QWEN = "https://dashscope.aliyuncs.com/compatible-mode/v1/chat/completions"
        const val OPEN = "https://api.openai.com/v1/chat/completions"

        @JvmStatic fun endpoint(input: String): String {
            val s = Regex("/+$").replaceFirst(input.trim { it <= ' ' }, "")
            if (!Net.valid(s)) return ""
            if (URI.create(s).rawQuery != null) return s
            return when {
                s == "https://opencode.ai/inference/go" || s == "https://opencode.ai/inference/go/v1" -> GO
                s.endsWith("/chat/completions") -> s
                s == "https://api.openai.com" -> OPEN
                s == "https://dashscope.aliyuncs.com" -> QWEN
                else -> "$s/chat/completions"
            }
        }
        @JvmStatic fun name(endpoint: String): String = when (endpoint) {
            GO -> "OpenCode Go"
            DS -> "DeepSeek"
            QWEN -> "阿里云百炼"
            OPEN -> "OpenAI"
            else -> if (!Net.valid(endpoint)) "添加接口" else URI.create(endpoint).let {
                it.authority + Regex("/chat/completions$").replaceFirst(it.path, "")
            }
        }
        @JvmStatic fun modelsUrl(endpoint: String): String = when (endpoint) {
            GO -> "https://opencode.ai/inference/go/v1/models"
            DS -> "https://api.deepseek.com/models"
            else -> if (!Net.valid(endpoint) || URI.create(endpoint).rawQuery != null || !endpoint.endsWith("/chat/completions")) ""
                else endpoint.removeSuffix("chat/completions") + "models"
        }
        @JvmStatic fun acceptsText(types: JSONArray?): Boolean {
            if (types == null || types.length() == 0) return true
            for (i in 0 until types.length()) if (types.optString(i) in setOf("text", "text/plain")) return true
            return false
        }
        @JvmStatic fun goText(row: JSONObject, api: JSONObject?): Boolean {
            val modalities = row.optJSONObject("modalities")
            if (modalities != null && (!acceptsText(modalities.optJSONArray("input")) || !acceptsText(modalities.optJSONArray("output")))) return false
            return api == null || api.length() == 0 || api.has("chat-completions") || api.has("messages") ||
                api.has("responses") || api.has("generate-content") || api.has("interactions")
        }
        @JvmStatic @JvmOverloads @Throws(JSONException::class)
        fun parse(obj: JSONObject, go: Boolean = false): List<String> {
            val data = obj.getJSONArray("data")
            val names = LinkedHashSet<String>()
            for (i in 0 until data.length()) {
                if (names.size >= 500) break
                val row = data.optJSONObject(i) ?: continue
                val api = row.optJSONObject("api")
                if (if (go) !goText(row, api) else api != null && api.length() > 0 && !api.has("chat-completions")) continue
                val id = row.optString("id", "").trim { it <= ' ' }
                if (id.isNotEmpty() && id.length <= 160 && !id.matches(Regex("(?s).*\\p{Cntrl}.*"))) names.add(id)
            }
            return ArrayList(names)
        }
        @JvmStatic @Throws(Exception::class)
        fun fetch(endpoint: String, key: String): List<String> {
            val url = modelsUrl(endpoint)
            if (url.isEmpty()) throw IOException()
            val json = if (GO == endpoint) fetchGoDirectory() else Net.getJson(url, key)
            return parse(json, GO == endpoint)
        }
        private fun fetchGoDirectory(): JSONObject {
            // The Go inference catalog is public. Never attach the user's Key or follow redirects.
            val connection = URL(modelsUrl(GO)).openConnection() as HttpURLConnection
            try {
                connection.instanceFollowRedirects = false
                connection.connectTimeout = 5000
                connection.readTimeout = 7000
                connection.setRequestProperty("Accept", "application/json")
                val code = connection.responseCode
                if (code / 100 != 2) throw Net.HttpError(code)
                connection.inputStream.use { input ->
                    ByteArrayOutputStream().use { output ->
                        val buffer = ByteArray(4096)
                        while (true) {
                            val count = input.read(buffer)
                            if (count == -1) break
                            if (output.size() + count > 2097152) throw IOException("Large catalog")
                            output.write(buffer, 0, count)
                        }
                        return JSONObject(output.toString(Charsets.UTF_8.name()))
                    }
                }
            } finally {
                connection.disconnect()
            }
        }
    }

    class Profile(@JvmField val url: String) {
        @JvmField var key = ""
        @JvmField var model = ""
        @JvmField var onlineCatalog = false
        @JvmField val choices = LinkedHashSet<String>()
        init {
            if (GO == url) choices.addAll(GoCatalogSnapshot.IDS)
            if (DS == url) choices.add("deepseek-flash")
        }
        fun select(id: String) {
            model = id
            if (id.isNotEmpty()) choices.add(id)
        }
        fun replaceOnline(ids: List<String>) {
            choices.clear()
            choices.addAll(ids)
            select(model)
            onlineCatalog = true
        }
        fun clearUnverifiedChoices() {
            if (GO == url) return // Public Go catalog does not vary with the entered Key.
            choices.clear()
            select(model)
            onlineCatalog = false
        }
        fun listTitle(): String = when {
            GO != url -> "选择润色模型"
            onlineCatalog -> "选择润色模型 · Go 目录"
            else -> "选择润色模型 · Go 备用目录"
        }
    }

    @JvmField val all: MutableMap<String, Profile> = LinkedHashMap()
    @JvmField var active: Profile = Profile(GO)
    fun use(url: String): Profile = all.getOrPut(url) { Profile(url) }.also { active = it }

    init {
        for (url in arrayOf(GO, DS, QWEN, OPEN)) use(url)
        try {
            val list = JSONArray(json)
            for (i in 0 until list.length()) {
                val item = list.getJSONObject(i)
                val url = item.getString("url")
                if (!Net.valid(url)) continue
                val profile = use(url)
                profile.key = item.optString("key", "")
                profile.select(item.optString("model", ""))
                val choices = item.optJSONArray("choices")
                if (choices != null && choices.length() > 0 && item.optBoolean("onlineCatalog")) {
                    profile.choices.clear()
                    profile.onlineCatalog = true
                }
                if (choices != null) for (j in 0 until choices.length()) profile.choices.add(choices.getString(j))
                profile.select(profile.model)
            }
        } catch (ignored: JSONException) {
        }
        if (Net.valid(current)) {
            val profile = use(current)
            profile.key = key
            profile.select(model)
        } else use(GO)
    }

    fun save(): String {
        val array = JSONArray()
        try {
            for (profile in all.values) array.put(JSONObject().put("url", profile.url).put("key", profile.key)
                .put("model", profile.model).put("onlineCatalog", profile.onlineCatalog).put("choices", JSONArray(profile.choices)))
        } catch (ex: JSONException) {
            throw IllegalStateException(ex)
        }
        return array.toString()
    }
}
