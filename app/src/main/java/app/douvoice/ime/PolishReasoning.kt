package app.douvoice.ime

import java.net.URI
import java.util.Locale
import org.json.JSONException
import org.json.JSONObject

/** Exposes verified native levels only; never translates levels between providers. */
object PolishReasoning {
    const val PREF = "polishReasoningByModel"
    const val DEFAULT = "default"
    /** English translation keeps its own per-model choice (Echo: translate reasoning is separate from polish). */
    const val TRANSLATE_PREF = "translateReasoningByModel"

    private enum class Route {
        DEFAULT_ONLY, DS_TOGGLE, DS_V4, GO_DS_FLASH, GO_DS_FAST, GO_DS_PRO,
        GO_QWEN38, GO_QWEN4, ALI_TOGGLE, ALI_QWEN38, ALI_QWEN4
    }

    private val deepseekV4 = Regex("""deepseek-v4(?:\.1)?-(?:flash|pro)(?:-[0-9]+)?""")
    private val aliQwen38 = Regex("""qwen3\.8-(?:flash|max|27b|2\.4t-a95b)(?:-[0-9-]+)?""")
    private val aliQwenEarlier = Regex("""qwen3\.[5-7]-(flash|plus|max)(-[0-9-]+)?""")

    private fun route(host: String?, go: Boolean, model: String?): Route {
        val id = model.orEmpty().lowercase(Locale.ROOT).trim()
        if (host.equals("api.deepseek.com", ignoreCase = true)) {
            if (id == "deepseek-flash" || deepseekV4.matches(id)) return Route.DS_V4
            if (id == "deepseek-chat" || id == "deepseek-reasoner") return Route.DS_TOGGLE
        }
        if (go) when (id) {
            "deepseek-v4.1-flash" -> return Route.GO_DS_FLASH
            "deepseek-v4.1-flash-fast" -> return Route.GO_DS_FAST
            "deepseek-v4-pro" -> return Route.GO_DS_PRO
            "qwen3.8-flash", "qwen3.8-max" -> return Route.GO_QWEN38
            "qwen4-max" -> return Route.GO_QWEN4
        }
        if (host.equals("dashscope.aliyuncs.com", true) || host.equals("dashscope-intl.aliyuncs.com", true)) {
            if (id == "qwen4-max" || id == "qwen4-35b-a3b") return Route.ALI_QWEN4
            if (id == "qwen3.6-flash" || aliQwen38.matches(id)) return Route.ALI_QWEN38
            if (id == "qwen-flash" || aliQwenEarlier.matches(id)) return Route.ALI_TOGGLE
        }
        return Route.DEFAULT_ONLY
    }

    private fun levels(route: Route): List<String> = when (route) {
        Route.DS_TOGGLE, Route.ALI_TOGGLE -> listOf(DEFAULT, "disabled", "enabled")
        Route.DS_V4 -> listOf(DEFAULT, "disabled", "low", "high", "max")
        Route.GO_DS_FLASH -> listOf(DEFAULT, "low", "high", "max")
        Route.GO_DS_FAST -> listOf(DEFAULT, "none", "low", "high", "max")
        Route.GO_DS_PRO -> listOf(DEFAULT, "high", "max")
        Route.GO_QWEN38, Route.ALI_QWEN38 -> listOf(DEFAULT, "none", "low", "medium", "xhigh")
        Route.GO_QWEN4, Route.ALI_QWEN4 -> listOf(DEFAULT, "none", "low", "high", "xhigh")
        Route.DEFAULT_ONLY -> listOf(DEFAULT)
    }

    @JvmStatic fun options(endpoint: String?, model: String?): List<String> {
        if (endpoint == null) return listOf(DEFAULT)
        return try {
            levels(route(URI.create(endpoint).host, Net.isGo(endpoint), model))
        } catch (_: RuntimeException) { listOf(DEFAULT) }
    }

    @JvmStatic fun label(effort: String?): String? = if (effort == DEFAULT) "服务商默认" else effort

    private fun key(endpoint: String?, model: String?) = "$endpoint\n$model"
    private fun prefs(json: String?): JSONObject = try {
        if (json == null) JSONObject() else JSONObject(json)
    } catch (_: Exception) { JSONObject() }

    @JvmStatic fun saved(json: String?, endpoint: String?, model: String?): String {
        val effort = prefs(json).optString(key(endpoint, model), DEFAULT)
        return if (effort in options(endpoint, model)) effort else DEFAULT
    }

    @JvmStatic fun save(json: String?, endpoint: String?, model: String?, selected: String?): String {
        val map = prefs(json)
        val k = key(endpoint, model)
        if (selected == DEFAULT || selected !in options(endpoint, model)) map.remove(k)
        else try { map.put(k, selected) } catch (e: JSONException) { throw IllegalStateException(e) }
        return map.toString()
    }

    /** Echo defaults translation to "high"; here the model's highest verified native tier, else provider default. */
    @JvmStatic fun translateDefault(endpoint: String?, model: String?): String =
        options(endpoint, model).lastOrNull { it != DEFAULT && it != "none" && it != "disabled" } ?: DEFAULT

    @JvmStatic fun savedTranslate(json: String?, endpoint: String?, model: String?): String {
        val map = prefs(json)
        val k = key(endpoint, model)
        val effort = if (map.has(k)) map.optString(k, DEFAULT) else return translateDefault(endpoint, model)
        return if (effort in options(endpoint, model)) effort else translateDefault(endpoint, model)
    }

    /** Stores every explicit choice, including the provider default, unless it equals the translate default. */
    @JvmStatic fun saveTranslate(json: String?, endpoint: String?, model: String?, selected: String?): String {
        val map = prefs(json)
        val k = key(endpoint, model)
        if (selected == null || selected !in options(endpoint, model) || selected == translateDefault(endpoint, model)) map.remove(k)
        else try { map.put(k, selected) } catch (e: JSONException) { throw IllegalStateException(e) }
        return map.toString()
    }

    @JvmStatic @Throws(JSONException::class)
    fun apply(body: JSONObject, host: String?, go: Boolean, model: String?, effort: String?) {
        val route = route(host, go, model)
        if (effort == null || effort == DEFAULT || effort !in levels(route)) return
        when (route) {
            Route.DS_TOGGLE -> body.put("thinking", JSONObject().put("type", effort))
            Route.DS_V4 -> {
                val enabled = effort != "disabled"
                body.put("thinking", JSONObject().put("type", if (enabled) "enabled" else "disabled"))
                if (enabled) body.put("reasoning_effort", effort)
            }
            Route.ALI_TOGGLE -> body.put("enable_thinking", effort == "enabled")
            Route.ALI_QWEN38, Route.ALI_QWEN4 ->
                body.put("enable_thinking", effort != "none").put("reasoning_effort", effort)
            else -> body.put("reasoning_effort", effort)
        }
    }
}
