package ir.behnamghafari.developerkeyboard

internal data class PersonalCodeSnippet(
    val title: String,
    val trigger: String,
    val template: String
) {
    val preview: String
        get() = template.replace("\n", " ").replace(Regex("\\s+"), " ").trim().take(36)
}
