package dev.huecoder.md3agent.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.huecoder.md3agent.R
import dev.huecoder.md3agent.data.settings.ApiFormat
import dev.huecoder.md3agent.data.settings.HeaderEntry
import dev.huecoder.md3agent.data.settings.ProviderProfile
import dev.huecoder.md3agent.data.settings.ProviderModelListMode
import dev.huecoder.md3agent.data.settings.SettingsRepository
import dev.huecoder.md3agent.data.models.ModelCatalog
import dev.huecoder.md3agent.llm.ModelCatalogClient
import dev.huecoder.md3agent.llm.models.ModelInfo
import dev.huecoder.md3agent.llm.models.ModelOutput
import dev.huecoder.md3agent.ui.text.UiText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

data class ProviderForm(
    val id: String,
    val isNew: Boolean,
    val name: String = "",
    val baseUrl: String = "",
    val apiKey: String = "",
    val headers: List<HeaderEntry> = emptyList(),
    val format: ApiFormat = ApiFormat.OPENAI,
    val modelListMode: ProviderModelListMode = ProviderModelListMode.AUTOMATIC,
    val customModels: List<ModelInfo> = emptyList(),
) {
    fun withFormat(next: ApiFormat) = copy(format = next, baseUrl = next.adoptBaseUrl(baseUrl))

    val baseUrlError: UiText?
        get() = if (baseUrl.isBlank() || baseUrl.trim().toHttpUrlOrNull() != null) null else UiText.Resource(R.string.provider_base_url_invalid)

    val canSave: Boolean
        get() = name.isNotBlank() && baseUrl.isNotBlank() && baseUrlError == null

    fun toProfile() = ProviderProfile(
        id = id,
        name = name.trim(),
        baseUrl = baseUrl.trim(),
        apiKey = apiKey.trim(),
        extraHeaders = headers.filter { it.name.isNotBlank() },
        format = format,
        modelListMode = modelListMode,
        customModels = customModels,
    )
}

class ProviderEditorViewModel(
    private val providerId: String?,
    private val settings: SettingsRepository,
    private val catalog: ModelCatalog,
    modelCatalogClient: ModelCatalogClient,
    private val appScope: CoroutineScope,
) : ViewModel() {
    private val draft = FormDraft<ProviderForm>(viewModelScope)
    val form: StateFlow<ProviderForm?> = draft.value

    val isDirty: StateFlow<Boolean> = draft.isDirty
    private val availableModelLoader = CatalogLoader(viewModelScope, R.string.provider_models_fetch_failed) { modelCatalogClient.listModelInfo(it) }
    val availableModels: StateFlow<Loaded<ModelInfo>> = availableModelLoader.state

    init {
        viewModelScope.launch {
            val existing = settings.current().provider(providerId)
            draft.load(if (existing == null) {
                ProviderForm(id = settings.newProviderId(), isNew = true)
            } else {
                ProviderForm(
                    id = existing.id,
                    isNew = false,
                    name = existing.name,
                    baseUrl = existing.baseUrl,
                    apiKey = existing.apiKey,
                    headers = existing.extraHeaders,
                    format = existing.format,
                    modelListMode = existing.modelListMode,
                    customModels = existing.customModels,
                )
            })
        }
    }

    fun edit(transform: (ProviderForm) -> ProviderForm) = draft.edit(transform)

    fun loadAvailableModels(force: Boolean = false) {
        val current = draft.current?.takeIf { it.baseUrl.isNotBlank() && it.baseUrlError == null } ?: return
        availableModelLoader.load(current.toProfile(), force)
    }

    fun addCustomModel(modelId: String) {
        val id = modelId.trim()
        if (id.isEmpty() || draft.current?.customModels.orEmpty().any { it.id == id }) return
        val info = configuredModel(ModelInfo(id))
        edit { it.copy(customModels = it.customModels + info) }
    }

    fun removeCustomModel(modelId: String) =
        edit { form -> form.copy(customModels = form.customModels.filterNot { it.id == modelId }) }

    fun updateCustomModel(model: ModelInfo) =
        edit { form -> form.copy(customModels = form.customModels.map { if (it.id == model.id) model else it }) }

    fun selectAvailableModels(selectedIds: Set<String>) {
        val available = availableModels.value.items
        val current = draft.current?.customModels.orEmpty().associateBy { it.id }
        val selected = available.filter { it.id in selectedIds }.map { info ->
            current[info.id] ?: configuredModel(info)
        }
        edit { it.copy(customModels = selected) }
    }

    fun save(onSaved: () -> Unit) {
        val current = draft.current?.takeIf { it.canSave } ?: return
        viewModelScope.launch {
            val profile = current.toProfile()
            settings.upsertProvider(profile)
            draft.markSaved()
            appScope.launch { catalog.refreshQuietly(profile) }
            onSaved()
        }
    }

    fun delete(onDeleted: () -> Unit) {
        val id = providerId ?: return onDeleted()
        viewModelScope.launch {
            settings.deleteProvider(id)
            catalog.forget(id)
            onDeleted()
        }
    }

    private fun configuredModel(info: ModelInfo): ModelInfo {
        val traits = info.traits
        return info.copy(
            vision = traits.vision,
            reasoning = traits.reasoning,
            output = if (traits.generatesImages) traits.output else ModelOutput.TEXT,
            reasoningEfforts = traits.reasoningEfforts,
            reasoningEffortsConfigured = true,
            reasoningControl = traits.reasoningControl,
        )
    }
}
