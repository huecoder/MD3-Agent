package dev.huecoder.md3agent.voice.local

import android.content.Context
import dev.huecoder.md3agent.net.HttpClientProvider
import kotlinx.coroutines.CoroutineScope
import java.util.Locale

class LocalSpeech(context: Context, http: HttpClientProvider, scope: CoroutineScope) {
    val models = LocalModelStore(context, http, scope)
    private val engine = LocalAsrEngine(models, scope)

    fun route(language: String): LocalRoute? =
        chooseRoute(models.installedNames(), language, Locale.getDefault().language)

    suspend fun begin(route: LocalRoute): LocalDictation = engine.begin(route)

    fun delete(name: String) {
        engine.unload(name)
        models.delete(name)
    }
}
