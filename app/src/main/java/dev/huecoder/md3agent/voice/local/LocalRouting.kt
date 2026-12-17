package dev.huecoder.md3agent.voice.local

data class LocalRoute(val modelName: String, val langs: String?)

fun modelCodes(modelName: String): List<String> = modelName.split('-')

fun baseLanguage(tag: String): String = tag.trim().lowercase().substringBefore('-').substringBefore('_')

fun chooseRoute(installed: List<String>, language: String, deviceLanguage: String): LocalRoute? {
    if (installed.isEmpty()) return null
    val sorted = installed.sorted()
    val wanted = baseLanguage(language)
    if (wanted.isNotEmpty()) {
        sorted.firstOrNull { wanted in modelCodes(it) }?.let { return routeFor(it, wanted) }
    }
    val device = baseLanguage(deviceLanguage)
    val model = sorted.firstOrNull { device in modelCodes(it) } ?: sorted.first()
    return LocalRoute(model, null)
}

private fun routeFor(model: String, code: String) =
    LocalRoute(model, code.takeIf { modelCodes(model).size > 1 })
