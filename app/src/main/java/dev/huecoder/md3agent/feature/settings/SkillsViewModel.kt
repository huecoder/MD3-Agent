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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SkillsUiState(
    val installing: Boolean = false,
    val searching: Boolean = false,
    val hits: List<SkillHit>? = null,
    val message: UiText? = null,
)

class SkillsViewModel(
    private val store: SkillStore,
    private val installer: SkillInstaller,
    private val searchClient: SkillSearchClient,
) : ViewModel() {
    val skills: StateFlow<List<Skill>> = store.skills

    private val _state = MutableStateFlow(SkillsUiState())
    val state: StateFlow<SkillsUiState> = _state.asStateFlow()

    fun setEnabled(name: String, enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) { store.setEnabled(name, enabled) }
    }

    fun delete(name: String) {
        viewModelScope.launch(Dispatchers.IO) { store.delete(name) }
    }

    fun installFromLink(link: String) = install { installer.fromLink(link) }

    fun installFromFile(fileName: String, content: ByteArray) = install { installer.fromFile(fileName, content) }

    fun installHit(hit: SkillHit) = install { listOf(installer.fromHit(hit)) }

    fun showMessage(message: UiText) = _state.update { it.copy(message = message) }

    fun search(query: String) {
        if (query.isBlank()) return
        viewModelScope.launch {
            _state.update { it.copy(searching = true, message = null) }
            val failure = try {
                _state.update { it.copy(hits = searchClient.search(query)) }
                null
            } catch (e: ProviderException) {
                UiText.Resource(R.string.skills_error_search)
            }
            _state.update { it.copy(searching = false, message = failure) }
        }
    }

    private fun install(work: suspend () -> List<String>) {
        viewModelScope.launch {
            _state.update { it.copy(installing = true, message = null) }
            val message = try {
                UiText.Resource(R.string.skills_installed, listOf(work().joinToString()))
            } catch (e: SkillInstallException) {
                UiText.Resource(e.failure.messageRes)
            }
            _state.update { it.copy(installing = false, message = message) }
        }
    }

    private val SkillInstallFailure.messageRes: Int
        get() = when (this) {
            SkillInstallFailure.INVALID_LINK -> R.string.skills_error_link
            SkillInstallFailure.DOWNLOAD_FAILED -> R.string.skills_error_download
            SkillInstallFailure.TOO_LARGE -> R.string.skills_error_large
            SkillInstallFailure.NO_SKILLS -> R.string.skills_error_none
        }
}
