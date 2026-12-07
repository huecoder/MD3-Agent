package dev.huecoder.md3agent.feature.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.padding
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.rounded.Bolt
import com.composables.icons.materialsymbols.rounded.Chevron_right
import com.composables.icons.materialsymbols.rounded.Manage_search
import com.composables.icons.materialsymbols.rounded.Neurology
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.huecoder.md3agent.AppContainer
import dev.huecoder.md3agent.R
import dev.huecoder.md3agent.data.db.MemoryTier
import dev.huecoder.md3agent.data.memory.MemoryStore
import dev.huecoder.md3agent.data.settings.EmbeddingKind
import dev.huecoder.md3agent.ui.components.parentViewModel
import dev.huecoder.md3agent.ui.components.SaveAction
import dev.huecoder.md3agent.ui.components.SettingsScaffold
import dev.huecoder.md3agent.ui.components.ShapeBadge
import dev.huecoder.md3agent.ui.components.appViewModel
import dev.huecoder.md3agent.ui.components.groupedListColors

private enum class MemoryPage(@StringRes val title: Int, val icon: ImageVector) {
    INSTANT(R.string.memory_section_instant, MaterialSymbols.Rounded.Bolt),
    LONG_TERM(R.string.memory_section_long_term, MaterialSymbols.Rounded.Neurology),
    SEARCH(R.string.memory_section_search, MaterialSymbols.Rounded.Manage_search),
}

private const val MEMORY_VM_KEY = "memory-settings"

private fun createMemoryViewModel(container: AppContainer) = MemoryViewModel(container.settings, container.memories, container.modelCatalogClient)

@Composable
fun MemorySettingsScreen(onBack: () -> Unit, onOpenPage: (String) -> Unit) {
    val viewModel = appViewModel(key = MEMORY_VM_KEY) { createMemoryViewModel(it) }
    val embedding by viewModel.embedding.collectAsStateWithLifecycle()
    val isDirty by viewModel.isDirty.collectAsStateWithLifecycle()
    val lists by viewModel.lists.collectAsStateWithLifecycle()

    val save = embedding?.let { current ->
        SaveAction(isDirty, canSave = current.embeddingKind == EmbeddingKind.OFF || current.embeddingsReady) { viewModel.save(onBack) }
    }

    SettingsScaffold(
        title = stringResource(R.string.settings_memory),
        onBack = onBack,
        save = save?.takeIf { it.isDirty },
    ) { padding ->
        val current = embedding ?: return@SettingsScaffold
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(settingsPagePadding(padding)),
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
        ) {
            MemoryPage.entries.forEachIndexed { index, entry ->
                val count = when (entry) {
                    MemoryPage.INSTANT -> lists.instant.size.toString()
                    MemoryPage.LONG_TERM -> lists.longTerm.size.toString()
                    MemoryPage.SEARCH -> null
                }
                SegmentedListItem(
                    onClick = { onOpenPage(entry.name) },
                    shapes = ListItemDefaults.segmentedShapes(index, MemoryPage.entries.size),
                    colors = groupedListColors(),
                    leadingContent = { ShapeBadge(entry.icon) },
                    supportingContent = if (entry == MemoryPage.SEARCH) {
                        { Text(stringResource(current.embeddingKind.label)) }
                    } else {
                        null
                    },
                    trailingContent = {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                            count?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                            Icon(MaterialSymbols.Rounded.Chevron_right, contentDescription = null)
                        }
                    },
                ) { Text(stringResource(entry.title), style = MaterialTheme.typography.titleMediumEmphasized) }
            }
        }
    }
}

@Composable
fun MemoryPageScreen(page: String, owner: ViewModelStoreOwner, onBack: () -> Unit, onDone: () -> Unit) {
    val memoryPage = remember(page) { MemoryPage.valueOf(page) }
    val viewModel = parentViewModel(owner, MEMORY_VM_KEY) { createMemoryViewModel(it) }
    val embedding by viewModel.embedding.collectAsStateWithLifecycle()
    val isDirty by viewModel.isDirty.collectAsStateWithLifecycle()
    val probe by viewModel.probe.collectAsStateWithLifecycle()
    val models by viewModel.models.collectAsStateWithLifecycle()
    val lists by viewModel.lists.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<MemoryDraft?>(null) }
    var pickingModel by rememberSaveable { mutableStateOf(false) }

    val save = embedding?.let { current ->
        SaveAction(isDirty, canSave = current.embeddingKind == EmbeddingKind.OFF || current.embeddingsReady) { viewModel.save(onDone) }
    }

    SettingsScaffold(
        title = stringResource(memoryPage.title),
        onBack = onBack,
        save = save.takeIf { memoryPage == MemoryPage.SEARCH },
        guardLeave = false,
    ) { padding ->
        val current = embedding ?: return@SettingsScaffold
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = settingsPagePadding(padding),
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
        ) {
            when (memoryPage) {
                MemoryPage.INSTANT -> memorySection(
                    tier = MemoryTier.INSTANT,
                    hint = { stringResource(R.string.memory_instant_hint, lists.instant.size, MemoryStore.MAX_INSTANT) },
                    memories = lists.instant,
                    onOpen = { editing = it },
                )
                MemoryPage.LONG_TERM -> memorySection(
                    tier = MemoryTier.LONG_TERM,
                    hint = { stringResource(R.string.memory_long_term_hint) },
                    memories = lists.longTerm,
                    onOpen = { editing = it },
                )
                MemoryPage.SEARCH -> {
                    item { SectionCaption(stringResource(R.string.memory_search_hint)) }
                    item {
                        CardGroup {
                            embeddingCards(
                                settings = current,
                                probe = probe,
                                onKind = viewModel::selectKind,
                                onEdit = viewModel::edit,
                                onPickModel = { pickingModel = true },
                                onProbe = viewModel::probeEmbeddings,
                            )
                        }
                    }
                }
            }
        }
        if (pickingModel) {
            LaunchedEffect(Unit) { viewModel.loadModels() }
            EmbeddingModelSheet(
                selectedId = current.model,
                models = models,
                onPick = { id -> viewModel.edit { it.copy(embeddingModel = id) } },
                onRefresh = { viewModel.loadModels(force = true) },
                onDismiss = { pickingModel = false },
            )
        }
    }

    editing?.let { draft ->
        MemoryEditorDialog(
            initial = draft,
            onSubmit = viewModel::submit,
            onDelete = draft.id?.let { id -> { viewModel.delete(id); editing = null } },
            onDismiss = { editing = null },
        )
    }
}

private val EmbeddingKind.label: Int
    get() = when (this) {
        EmbeddingKind.OFF -> R.string.memory_kind_off
        EmbeddingKind.GEMINI -> R.string.memory_kind_gemini
        EmbeddingKind.OPENAI -> R.string.memory_kind_openai
    }

