package dev.huecoder.md3agent.feature.settings

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.rounded.Article
import com.composables.icons.materialsymbols.rounded.Chevron_right
import com.composables.icons.materialsymbols.rounded.Delete
import com.composables.icons.materialsymbols.rounded.Edit
import com.composables.icons.materialsymbols.rounded.Extension
import com.composables.icons.materialsymbols.rounded.Palette
import com.composables.icons.materialsymbols.rounded.Record_voice_over
import com.composables.icons.materialsymbols.rounded.Search
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewModelScope
import dev.huecoder.md3agent.data.settings.SettingsRepository
import dev.huecoder.md3agent.ui.components.appViewModel
import dev.huecoder.md3agent.ui.components.parentViewModel
import dev.huecoder.md3agent.App
import dev.huecoder.md3agent.AppContainer
import dev.huecoder.md3agent.R
import dev.huecoder.md3agent.data.settings.AgentProfile
import dev.huecoder.md3agent.data.settings.AgentShape
import dev.huecoder.md3agent.data.settings.ToolSettings
import dev.huecoder.md3agent.data.settings.VoiceSettings
import dev.huecoder.md3agent.ui.avatar.AgentLook
import dev.huecoder.md3agent.ui.components.AgentAvatar
import dev.huecoder.md3agent.ui.components.FormField
import dev.huecoder.md3agent.ui.components.SaveAction
import dev.huecoder.md3agent.ui.components.SearchOverlay
import dev.huecoder.md3agent.ui.components.SectionHeader
import dev.huecoder.md3agent.ui.components.SettingsScaffold
import dev.huecoder.md3agent.ui.components.ShapeBadge
import dev.huecoder.md3agent.ui.components.groupedListColors
import dev.huecoder.md3agent.ui.components.rememberSectionFolds
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.UUID

internal class AgentDraft(
    val saved: AgentProfile,
    val isNew: Boolean,
    val canDelete: Boolean,
    val nextNumber: Int,
    val baseTools: ToolSettings,
    val voice: VoiceSettings,
)

private enum class AgentPage(@StringRes val title: Int, val icon: ImageVector) {
    LOOK(R.string.agent_section_look, MaterialSymbols.Rounded.Palette),
    PROMPT(R.string.agent_system_prompt, MaterialSymbols.Rounded.Article),
    VOICE(R.string.agent_section_voice, MaterialSymbols.Rounded.Record_voice_over),
    MCP(R.string.agent_page_mcp, MaterialSymbols.Rounded.Extension),
}

private const val AGENT_VM_KEY = "agent-editor"

internal class AgentEditorViewModel(agentId: String?, private val settings: SettingsRepository) : ViewModel() {
    var loaded by mutableStateOf<AgentDraft?>(null)
        private set
    var agent by mutableStateOf(AgentProfile())
    var prompt by mutableStateOf(TextFieldValue())

    init {
        viewModelScope.launch {
            val current = settings.current()
            val existing = current.agents.find(agentId)
            val start = existing ?: AgentProfile(id = UUID.randomUUID().toString(), name = "")
            val count = current.agents.agents.size
            loaded = AgentDraft(
                start,
                isNew = existing == null,
                canDelete = existing != null && count > 1,
                nextNumber = count + 1,
                baseTools = current.tools,
                voice = current.voice,
            )
            agent = start
            prompt = TextFieldValue(start.systemPromptTemplate)
        }
    }

    fun draft(newName: String): AgentProfile = agent.copy(name = agent.name.trim().ifEmpty { newName }, systemPromptTemplate = prompt.text)

    fun save(newName: String, onDone: () -> Unit) {
        val draft = draft(newName)
        viewModelScope.launch {
            settings.updateAgents { it.upsert(draft) }
            onDone()
        }
    }

    fun delete(onDone: () -> Unit) {
        val id = loaded?.saved?.id ?: return
        viewModelScope.launch {
            settings.updateAgents { it.remove(id) }
            onDone()
        }
    }
}

@Composable
private fun agentNewName(vm: AgentEditorViewModel): String =
    vm.loaded?.let { if (it.isNew) stringResource(R.string.agents_new_name, it.nextNumber) else it.saved.name }.orEmpty()

@Composable
private fun agentSave(vm: AgentEditorViewModel, newName: String, onDone: () -> Unit): SaveAction? {
    val state = vm.loaded ?: return null
    val draft = vm.draft(newName)
    return SaveAction(isDirty = state.isNew || draft != state.saved, canSave = draft.workingShapes.size >= AgentProfile.MIN_WORKING_SHAPES) {
        vm.save(newName, onDone)
    }
}

@Composable
fun AgentEditorScreen(agentId: String?, onOpenPage: (String) -> Unit, onDone: () -> Unit) {
    val vm = appViewModel(key = AGENT_VM_KEY) { AgentEditorViewModel(agentId, it.settings) }
    var renaming by rememberSaveable { mutableStateOf(false) }
    var deleteStep by rememberSaveable { mutableStateOf(0) }
    val loaded = vm.loaded
    val newName = agentNewName(vm)
    val draft = vm.draft(newName)
    val save = agentSave(vm, newName, onDone)

    if (loaded != null) {
        if (renaming) {
            AlertDialog(
                onDismissRequest = { renaming = false },
                title = { Text(stringResource(R.string.agent_edit_name)) },
                text = {
                    FormField(
                        value = vm.agent.name,
                        onValueChange = { vm.agent = vm.agent.copy(name = it) },
                        label = stringResource(R.string.agent_name),
                        placeholder = newName,
                        modifier = Modifier.fillMaxWidth(),
                    )
                },
                confirmButton = { TextButton(onClick = { renaming = false }) { Text(stringResource(R.string.chip_done)) } },
            )
        }
        if (deleteStep == 1) {
            AlertDialog(
                onDismissRequest = { deleteStep = 0 },
                title = { Text(stringResource(R.string.agent_delete_confirm)) },
                confirmButton = {
                    TextButton(onClick = { deleteStep = 2 }) {
                        Text(stringResource(R.string.agent_delete), color = MaterialTheme.colorScheme.error)
                    }
                },
                dismissButton = { TextButton(onClick = { deleteStep = 0 }) { Text(stringResource(R.string.home_delete_chat_cancel)) } },
            )
        }
        if (deleteStep == 2) {
            AlertDialog(
                onDismissRequest = { deleteStep = 0 },
                title = { Text(stringResource(R.string.agent_delete_sure)) },
                text = { Text(stringResource(R.string.agent_delete_sure_body)) },
                confirmButton = {
                    TextButton(onClick = { vm.delete(onDone) }) { Text(stringResource(R.string.agent_delete_yes), color = MaterialTheme.colorScheme.error) }
                },
                dismissButton = { TextButton(onClick = { deleteStep = 0 }) { Text(stringResource(R.string.home_delete_chat_cancel)) } },
            )
        }
    }

    SettingsScaffold(
        title = draft.name,
        onBack = onDone,
        save = save,
        actions = {
            if (loaded != null) {
                IconButton(onClick = { renaming = true }, shapes = IconButtonDefaults.shapes()) {
                    Icon(MaterialSymbols.Rounded.Edit, contentDescription = stringResource(R.string.agent_edit_name))
                }
                if (loaded.canDelete) {
                    IconButton(onClick = { deleteStep = 1 }, shapes = IconButtonDefaults.shapes()) {
                        Icon(MaterialSymbols.Rounded.Delete, contentDescription = stringResource(R.string.agent_delete))
                    }
                }
            }
        },
    ) { padding ->
        if (loaded == null) return@SettingsScaffold
        Column(Modifier.settingsPage(padding), verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
            AgentPreview(AgentLook.of(draft), HOME_PREVIEW_SIZE)
            Text(
                draft.name,
                style = MaterialTheme.typography.headlineSmall,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(bottom = 20.dp),
            )
            AgentPage.entries.forEachIndexed { index, entry ->
                SegmentedListItem(
                    onClick = { onOpenPage(entry.name) },
                    shapes = ListItemDefaults.segmentedShapes(index, AgentPage.entries.size),
                    colors = groupedListColors(),
                    leadingContent = { ShapeBadge(entry.icon) },
                    trailingContent = { Icon(MaterialSymbols.Rounded.Chevron_right, contentDescription = null) },
                ) { Text(stringResource(entry.title), style = MaterialTheme.typography.titleMediumEmphasized) }
            }
        }
    }
}

@Composable
fun AgentPageScreen(page: String, owner: ViewModelStoreOwner, onBack: () -> Unit, onDone: () -> Unit) {
    val agentPage = remember(page) { AgentPage.valueOf(page) }
    val container = (LocalContext.current.applicationContext as App).container
    val vm = parentViewModel(owner, AGENT_VM_KEY) { AgentEditorViewModel(null, it.settings) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    val newName = agentNewName(vm)
    val draft = vm.draft(newName)
    val save = agentSave(vm, newName, onDone)

    Box(Modifier.fillMaxSize()) {
        SettingsScaffold(
            title = stringResource(agentPage.title),
            onBack = onBack,
            save = save,
            guardLeave = false,
            actions = {
                if (agentPage == AgentPage.MCP) {
                    IconButton(onClick = { searching = true }, shapes = IconButtonDefaults.shapes()) {
                        Icon(MaterialSymbols.Rounded.Search, contentDescription = stringResource(R.string.tools_search_hint))
                    }
                }
            },
        ) { padding ->
            val state = vm.loaded ?: return@SettingsScaffold
            when (agentPage) {
                AgentPage.LOOK -> Column(Modifier.fillMaxSize().padding(padding)) {
                    AgentPreview(AgentLook.of(draft), LOOK_PREVIEW_SIZE)
                    Column(
                        modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        SectionHeader(stringResource(R.string.agent_shape), topPadding = 0.dp)
                        AgentShapePicker(selected = { it == vm.agent.shape }, tint = vm.agent.tint, onToggle = { vm.agent = vm.agent.copy(shape = it) })
                        SectionHeader(stringResource(R.string.agent_color))
                        AgentTintPicker(selected = vm.agent.tint, onSelect = { vm.agent = vm.agent.copy(tint = it) })
                        SectionHeader(stringResource(R.string.agent_working_shapes))
                        HintText(stringResource(R.string.agent_working_hint))
                        AgentShapePicker(
                            selected = { it in vm.agent.workingShapes },
                            tint = vm.agent.tint,
                            onToggle = { vm.agent = vm.agent.toggleWorking(it) },
                        )
                        Box(Modifier.padding(bottom = 24.dp))
                    }
                }
                AgentPage.PROMPT -> Column(Modifier.settingsPage(padding), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    PromptEditor(container, draft, vm.prompt, onPromptChange = { vm.prompt = it })
                }
                AgentPage.VOICE -> Column(Modifier.settingsPage(padding), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    AgentVoiceSection(state.voice, vm.agent.voice, container.voiceList, onChange = { vm.agent = vm.agent.copy(voice = it) })
                }
                AgentPage.MCP -> Column(Modifier.settingsPage(padding), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    HintText(stringResource(R.string.agent_tools_hint))
                    AgentTools(container, vm.agent, state.baseTools, query = "", onChange = { vm.agent = it })
                }
            }
        }
        SearchOverlay(
            visible = searching && agentPage == AgentPage.MCP,
            query = query,
            onQueryChange = { query = it },
            placeholder = stringResource(R.string.tools_search_hint),
            onClose = {
                searching = false
                query = ""
            },
        ) {
            val state = vm.loaded ?: return@SearchOverlay
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) { AgentTools(container, vm.agent, state.baseTools, query = query, onChange = { vm.agent = it }) }
        }
    }
}

@Composable
private fun AgentPreview(look: AgentLook, size: Dp) {
    var working by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(PREVIEW_PHASE_MS)
            working = !working
        }
    }
    Box(Modifier.fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
        AgentAvatar(isWorking = working, size = size, look = look, interactive = true)
    }
}

@Composable
private fun PromptEditor(container: AppContainer, draft: AgentProfile, prompt: TextFieldValue, onPromptChange: (TextFieldValue) -> Unit) {
    var preview by remember { mutableStateOf<String?>(null) }
    OutlinedTextField(
        value = prompt,
        onValueChange = onPromptChange,
        label = { Text(stringResource(R.string.agent_system_prompt)) },
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth().heightIn(min = 200.dp),
    )
    HintText(stringResource(R.string.agent_variables_hint))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        container.systemPrompt.supportedVariables.forEach { variable ->
            SuggestionChip(onClick = { onPromptChange(prompt.insertAtCursor("{$variable}")) }, label = { Text("{$variable}") })
        }
    }
    TextButton(onClick = { preview = container.systemPrompt.render(draft) }) { Text(stringResource(R.string.agent_preview_prompt)) }
    preview?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    TextButton(onClick = { onPromptChange(TextFieldValue(AgentProfile.DEFAULT_SYSTEM_PROMPT)) }) { Text(stringResource(R.string.agent_reset_prompt)) }
}

@Composable
private fun AgentTools(container: AppContainer, agent: AgentProfile, baseTools: ToolSettings, query: String, onChange: (AgentProfile) -> Unit) {
    val effective = agent.tools(baseTools)
    val folds = rememberSectionFolds()
    Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
        ToolPermissionGroups(
            tools = container.tools.all,
            permissionOf = { container.tools.permission(it, effective) },
            onChange = { tool, permission -> onChange(agent.copy(toolPermissions = agent.toolPermissions + (tool.spec.name to permission))) },
            folds = folds,
            query = query,
        )
    }
    if (query.isBlank()) {
        TextButton(onClick = { onChange(agent.copy(toolPermissions = emptyMap())) }, enabled = agent.toolPermissions.isNotEmpty()) {
            Text(stringResource(R.string.agent_tools_follow))
        }
    }
}

@Composable
internal fun HintText(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

private fun AgentProfile.toggleWorking(shape: AgentShape): AgentProfile {
    if (shape !in workingShapes) return copy(workingShapes = workingShapes + shape)
    if (workingShapes.size <= AgentProfile.MIN_WORKING_SHAPES) return this
    return copy(workingShapes = workingShapes - shape)
}

private fun TextFieldValue.insertAtCursor(snippet: String): TextFieldValue {
    val start = selection.min
    val end = selection.max
    val updated = text.replaceRange(start, end, snippet)
    return copy(text = updated, selection = TextRange(start + snippet.length))
}

private const val PREVIEW_PHASE_MS = 3_500L
private val HOME_PREVIEW_SIZE = 140.dp
private val LOOK_PREVIEW_SIZE = 88.dp
