package dev.huecoder.md3agent.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.huecoder.md3agent.R
import dev.huecoder.md3agent.llm.ProviderException
import dev.huecoder.md3agent.skills.Skill
import dev.huecoder.md3agent.skills.SkillHit
import dev.huecoder.md3agent.skills.SkillInstallException
import dev.huecoder.md3agent.skills.SkillInstallFailure
import dev.huecoder.md3agent.skills.SkillInstaller
import dev.huecoder.md3agent.skills.SkillSearchClient
import dev.huecoder.md3agent.skills.SkillStore
import dev.huecoder.md3agent.ui.text.UiText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface CatalogState {
    data object Idle : CatalogState

    data object Searching : CatalogState

    data object Failed : CatalogState

    data class Found(val hits: List<SkillHit>) : CatalogState
}

sealed interface InstallSource {
    data object Link : InstallSource

    data object File : InstallSource

    data class Catalog(val hit: SkillHit) : InstallSource
}

data class SkillsUiState(
    val query: String = "",
    val catalog: CatalogState = CatalogState.Idle,
    val installing: InstallSource? = null,
    val message: UiText? = null,
    val lastInstallSucceeded: Boolean = false,
)

class SkillsViewModel(
    private val store: SkillStore,
    private val installer: SkillInstaller,
    private val searchClient: SkillSearchClient,
) : ViewModel() {
    val skills: StateFlow<List<Skill>> = store.skills

    private val _state = MutableStateFlow(SkillsUiState())
    val state: StateFlow<SkillsUiState> = _state.asStateFlow()
    private var searchJob: Job? = null

    fun setQuery(query: String) {
        _state.update { it.copy(query = query) }
        searchJob?.cancel()
        val trimmed = query.trim()
        if (trimmed.length < MIN_CATALOG_QUERY) {
            _state.update { it.copy(catalog = CatalogState.Idle) }
            return
        }
        searchJob = viewModelScope.launch {
            delay(SEARCH_DEBOUNCE_MS)
            searchCatalog(trimmed)
        }
    }

    fun retrySearch() {
        val trimmed = _state.value.query.trim()
        if (trimmed.length < MIN_CATALOG_QUERY) return
        searchJob?.cancel()
        searchJob = viewModelScope.launch { searchCatalog(trimmed) }
    }

    private suspend fun searchCatalog(query: String) {
        _state.update { it.copy(catalog = CatalogState.Searching) }
        val result = try {
            CatalogState.Found(searchClient.search(query))
        } catch (e: ProviderException) {
            CatalogState.Failed
        }
        _state.update { it.copy(catalog = result) }
    }

    fun setEnabled(name: String, enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) { store.setEnabled(name, enabled) }
    }

    fun delete(name: String) {
        viewModelScope.launch(Dispatchers.IO) { store.delete(name) }
    }

    fun installFromLink(link: String) = install(InstallSource.Link) { installer.fromLink(link) }

    fun installFromFile(fileName: String, content: ByteArray) = install(InstallSource.File) { installer.fromFile(fileName, content) }

    fun installHit(hit: SkillHit) = install(InstallSource.Catalog(hit)) { listOf(installer.fromHit(hit)) }

    fun showMessage(message: UiText) = _state.update { it.copy(message = message, lastInstallSucceeded = false) }

    fun consumeMessage() = _state.update { it.copy(message = null) }

    private fun install(source: InstallSource, work: suspend () -> List<String>) {
        if (_state.value.installing != null) return
        viewModelScope.launch {
            _state.update { it.copy(installing = source, message = null, lastInstallSucceeded = false) }
            val outcome = try {
                UiText.Resource(R.string.skills_installed, listOf(work().joinToString())) to true
            } catch (e: SkillInstallException) {
                UiText.Resource(e.failure.messageRes) to false
            }
            _state.update { it.copy(installing = null, message = outcome.first, lastInstallSucceeded = outcome.second) }
        }
    }

    private val SkillInstallFailure.messageRes: Int
        get() = when (this) {
            SkillInstallFailure.INVALID_LINK -> R.string.skills_error_link
            SkillInstallFailure.DOWNLOAD_FAILED -> R.string.skills_error_download
            SkillInstallFailure.TOO_LARGE -> R.string.skills_error_large
            SkillInstallFailure.NO_SKILLS -> R.string.skills_error_none
        }

    private companion object {
        const val MIN_CATALOG_QUERY = 2
        const val SEARCH_DEBOUNCE_MS = 400L
    }
}
