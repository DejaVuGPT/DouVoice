package app.douvoice.ime

object VersionLabel {
    @JvmStatic fun format(version: String, flavor: String) =
        "版本 $version" + if (flavor == "ocr") " Plus" else ""
}
