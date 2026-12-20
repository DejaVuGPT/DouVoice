package app.douvoice.ime

object VersionLabel {
    @JvmStatic fun format(version: String, flavor: String, id: String): String {
        val plus = if (flavor == "ocr") " Plus" else ""
        val channel = when (id) {
            "app.douvoice.ime.lab" -> " · 私测"
            "app.douvoice.ime.community" -> " · 社区"
            else -> ""
        }
        return "版本 $version$plus$channel"
    }
}
