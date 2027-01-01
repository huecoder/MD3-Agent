package dev.huecoder.md3agent.feature.recap

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.huecoder.md3agent.data.recap.RecapKind
import dev.huecoder.md3agent.data.recap.RecapRepository
import dev.huecoder.md3agent.data.recap.RecapStats
import dev.huecoder.md3agent.data.recap.RecapStory
import dev.huecoder.md3agent.data.recap.RecapWriter
import dev.huecoder.md3agent.data.settings.AgentProfile
import dev.huecoder.md3agent.data.settings.SettingsRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class RecapPage(val lasts: Int?, val showsBackdrop: Boolean = false) {
    COVER(null, showsBackdrop = true),
    TOKENS(9_000),
    AGENTS(8_000),
    MESSAGES(7_500),
    TOGETHER(7_500),
    WORDS(8_500),
    MODEL(7_500),
    DEEDS(8_000),
    TYPE(9_000),
    SURPRISE(null),
    LETTER(null),
    THANKS(6_500, showsBackdrop = true),
    CARD(null),
}

data class RecapState(
    val stats: RecapStats? = null,
    val agent: AgentProfile = AgentProfile(),
    val story: RecapStory? = null,
    val isMissing: Boolean = false,
) {
    fun shows(page: RecapPage): Boolean {
        val stats = stats ?: return page == RecapPage.COVER
        return when (page) {
            RecapPage.TOKENS -> stats.tokens > 0 && stats.agents.isNotEmpty()
            RecapPage.AGENTS -> stats.agents.size >= PODIUM
            RecapPage.WORDS -> stats.userWords.isNotEmpty() && stats.agentWords.isNotEmpty()
            RecapPage.MODEL -> stats.models.isNotEmpty()
            RecapPage.DEEDS -> !stats.deeds.isEmpty
            RecapPage.SURPRISE, RecapPage.LETTER -> !story?.letter.isNullOrBlank()
            else -> true
        }
    }

    val pages: List<RecapPage> get() = RecapPage.entries.filter(::shows)

    val kind: RecapKind get() = stats?.kind ?: RecapKind.THINKER

    private companion object {
        const val PODIUM = 3
    }
}

class RecapViewModel(private val recap: RecapRepository, private val writer: RecapWriter, private val settings: SettingsRepository) : ViewModel() {
    private val current = MutableStateFlow(RecapState())
    val state: StateFlow<RecapState> = current.asStateFlow()

    init {
        viewModelScope.launch {
            val season = recap.seasonToShow()
            val stats = season?.let { recap.stats(it) }
            if (stats == null) {
                current.update { it.copy(isMissing = true) }
                return@launch
            }
            val app = settings.current()
            val agent = stats.agents.firstOrNull()?.profile ?: app.agents.active
            current.update { it.copy(stats = stats, agent = agent) }
            settings.updateInterface { it.copy(recapSeenYear = season.year) }
            val story = writer.write(stats, agent.name) ?: return@launch
            current.update { it.copy(story = story) }
        }
    }
}
