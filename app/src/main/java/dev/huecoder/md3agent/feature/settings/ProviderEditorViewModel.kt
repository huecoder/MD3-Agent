package dev.huecoder.md3agent.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.huecoder.md3agent.R
import dev.huecoder.md3agent.data.models.ModelCatalog
import dev.huecoder.md3agent.data.settings.ApiFormat
import dev.huecoder.md3agent.data.settings.ChatGptAuth
import dev.huecoder.md3agent.data.settings.HeaderEntry
import dev.huecoder.md3agent.data.settings.ProviderModelListMode
import dev.huecoder.md3agent.data.settings.ProviderProfile
import dev.huecoder.md3agent.data.settings.SettingsRepository
import dev.huecoder.md3agent.llm.ModelCatalogClient
import dev.huecoder.md3agent.llm.ProviderException
import dev.huecoder.md3agent.llm.auth.ChatGptAuthClient
import dev.huecoder.md3agent.llm.auth.DeviceCode
import dev.huecoder.md3agent.llm.models.ModelInfo
import dev.huecoder.md3agent.llm.models.ModelOutput
import dev.huecoder.md3agent.ui.text.UiText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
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
    val chatGptAuth: ChatGptAuth? = null,
    val authChanged: Boolean = false,
    val subscription: Boolean = false,
) {
    fun withFormat(next: ApiFormat): ProviderForm {
        val switched = copy(format = next, subscription = false, baseUrl = next.adoptBaseUrl(baseUrl.takeUnless { subscription }.orEmpty()))
        return if (chatGptAuth != null) switched.signedOut() else switched
    }

    fun withSubscription() = copy(
        format = ApiFormat.OPENAI_RESPONSES,
        subscription = true,
        baseUrl = ChatGptAuth.BASE_URL,
        name = name.ifBlank { CHATGPT_NAME },
        apiKey = "",
    )

    fun signedIn(auth: ChatGptAuth) = withSubscription().copy(chatGptAuth = auth, authChanged = true)

    fun signedOut() = copy(chatGptAuth = null, authChanged = true, baseUrl = if (subscription) ChatGptAuth.BASE_URL else format.defaultBaseUrl)

    val baseUrlError: UiText?
        get() = if (baseUrl.isBlank() || baseUrl.trim().toHttpUrlOrNull() != null) null else UiText.Resource(R.string.provider_base_url_invalid)

    val canSave: Boolean
        get() = name.isNotBlank() && baseUrl.isNotBlank() && baseUrlError == null && (!subscription || chatGptAuth != null)

    /** True when the model picker should list [customModels] instead of the provider's fetched catalog. */
    val usesCustomModels: Boolean get() = modelListMode == ProviderModelListMode.CUSTOM

    /** Builds the profile to persist, falling back to the already stored sign-in token when the form did not touch it. */
    fun toProfile(storedAuth: ChatGptAuth?) = ProviderProfile(
        id = id,
        name = name.trim(),
        baseUrl = baseUrl.trim(),
        apiKey = apiKey.trim(),
        extraHeaders = headers.filter { it.name.isNotBlank() },
        format = format,
        modelListMode = modelListMode,
        customModels = customModels,
        chatGptAuth = if (authChanged) chatGptAuth else storedAuth,
    )

    private companion object {
        const val CHATGPT_NAME = "ChatGPT"
    }
}

sealed interface SignInState {
    data object Idle : SignInState
    data object Requesting : SignInState
    data class Waiting(val code: DeviceCode) : SignInState
    data class Failed(val reason: String) : SignInState
}

class ProviderEditorViewModel(
    private val providerId: String?,
    private val settings: SettingsRepository,
    private val catalog: ModelCatalog,
    modelCatalogClient: ModelCatalogClient,
    private val appScope: CoroutineScope,
    private val chatGptAuth: ChatGptAuthClient,
) : ViewModel() {
    private val _signIn = MutableStateFlow<SignInState>(SignInState.Idle)
    val signIn: StateFlow<SignInState> = _signIn.asStateFlow()
    private var signInJob: Job? = null

    /** Sign-in token of the saved provider, used while the form itself carries no token change. */
    private var storedAuth: ChatGptAuth? = null

    private val draft = FormDraft<ProviderForm>(viewModelScope)
    val form: StateFlow<ProviderForm?> = draft.value

    val isDirty: StateFlow<Boolean> = draft.isDirty

    private val availableModelLoader = CatalogLoader(viewModelScope, R.string.provider_models_fetch_failed) { modelCatalogClient.listModelInfo(it) }
    val availableModels: StateFlow<Loaded<ModelInfo>> = availableModelLoader.state

    init {
        viewModelScope.launch {
            val existing = settings.current().provider(providerId)
            storedAuth = existing?.chatGptAuth
            draft.load(
                if (existing == null) {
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
                        chatGptAuth = existing.chatGptAuth,
                        subscription = existing.chatGptAuth != null,
                    )
                },
            )
        }
    }

    fun edit(transform: (ProviderForm) -> ProviderForm) = draft.edit(transform)

    /** Profile for the form as currently edited; unsaved token edits win, otherwise the stored token is carried over. */
    private fun profileOf(form: ProviderForm): ProviderProfile = form.toProfile(storedAuth)

    // --- Hand-maintained model list ---

    fun loadAvailableModels(force: Boolean = false) {
        val current = draft.current?.takeIf { it.baseUrl.isNotBlank() && it.baseUrlError == null } ?: return
        availableModelLoader.load(profileOf(current), force)
    }

    fun addCustomModel(modelId: String) {
        val id = modelId.trim()
        if (id.isEmpty() || draft.current?.customModels.orEmpty().any { it.id == id }) return
        edit { it.copy(customModels = it.customModels + ModelInfo(id).withExplicitTraits()) }
    }

    /** Adds a model fetched from the provider, keeping its name, limits and capabilities as defaults for later edits. */
    fun addCustomModel(info: ModelInfo) {
        if (draft.current?.customModels.orEmpty().any { it.id == info.id }) return
        edit { it.copy(customModels = it.customModels + info.withExplicitTraits()) }
    }

    fun removeCustomModel(modelId: String) =
        edit { form -> form.copy(customModels = form.customModels.filterNot { it.id == modelId }) }

    fun updateCustomModel(model: ModelInfo) =
        edit { form -> form.copy(customModels = form.customModels.map { if (it.id == model.id) model else it }) }

    // --- ChatGPT sign-in ---

    fun startSignIn() {
        signInJob?.cancel()
        signInJob = viewModelScope.launch {
            _signIn.value = SignInState.Requesting
            try {
                val code = chatGptAuth.requestDeviceCode()
                _signIn.value = SignInState.Waiting(code)
                val auth = chatGptAuth.awaitSignIn(code)
                draft.edit { it.signedIn(auth) }
                _signIn.value = SignInState.Idle
            } catch (e: ProviderException) {
                _signIn.value = SignInState.Failed(e.message.orEmpty())
            }
        }
    }

    fun cancelSignIn() {
        signInJob?.cancel()
        _signIn.value = SignInState.Idle
    }

    fun signOut() = draft.edit { it.signedOut() }

    fun save(onSaved: () -> Unit) {
        val current = draft.current?.takeIf { it.canSave } ?: return
        viewModelScope.launch {
            val profile = profileOf(current)
            settings.upsertProvider(profile)
            storedAuth = profile.chatGptAuth
            draft.markSaved()
            if (!profile.usesCustomModels) appScope.launch { catalog.refreshQuietly(profile) }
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
}
