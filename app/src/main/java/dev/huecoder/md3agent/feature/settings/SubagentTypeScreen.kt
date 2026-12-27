package dev.huecoder.md3agent.feature.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.huecoder.md3agent.App
import dev.huecoder.md3agent.R
import dev.huecoder.md3agent.data.settings.SubagentSettings
import dev.huecoder.md3agent.data.settings.SubagentType
import dev.huecoder.md3agent.data.settings.ToolFilter
import dev.huecoder.md3agent.data.settings.ToolListMode
import dev.huecoder.md3agent.feature.models.ModelPickerSheet
import dev.huecoder.md3agent.subagents.SubagentPermissions
import dev.huecoder.md3agent.subagents.SubagentRole
import dev.huecoder.md3agent.ui.components.SaveAction
import dev.huecoder.md3agent.ui.components.SectionHeader
import dev.huecoder.md3agent.ui.components.SettingsScaffold
import kotlinx.coroutines.launch
import java.util.UUID

@Composable
fun SubagentTypeScreen(typeId: String?, onDone: () -> Unit) {
    val container = (LocalContext.current.applicationContext as App).container
    val scope = rememberCoroutineScope()
    var saved by remember { mutableStateOf<SubagentType?>(null) }
    var draft by remember { mutableStateOf<SubagentType?>(null) }
    var otherTools by remember { mutableStateOf(emptySet<String>()) }
    var pickingModel by remember { mutableStateOf(false) }
    var taken by remember { mutableStateOf(emptySet<String>()) }
    val given = remember { container.tools.all.filter { SubagentPermissions.canGive(it.spec.name) } }

    LaunchedEffect(typeId) {
        val current = container.settings.current()
        val types = current.tools.subagents.types
        val initial = types.firstOrNull { it.id == typeId } ?: SubagentType(id = UUID.randomUUID().toString(), name = "")
        taken = (types.filter { it.id != initial.id }.map { it.name } + SubagentRole.entries.map { it.key } + current.agents.agents.map { it.name }).map { it.trim().lowercase() }.toSet()
        saved = initial
        draft = initial
    }

    fun store(change: (SubagentSettings) -> SubagentSettings) {
        scope.launch {
            container.settings.updateTools { it.copy(subagents = change(it.subagents)) }
            onDone()
        }
    }

    val nameTaken = draft?.name?.trim()?.lowercase() in taken
    val save = draft?.let { current ->
        SaveAction(isDirty = current != saved, canSave = current.name.isNotBlank() && !nameTaken) { store { it.withType(current.copy(name = current.name.trim())) } }
    }

    SettingsScaffold(stringResource(if (typeId == null) R.string.subagents_type_new else R.string.subagents_type_edit), onDone, save = save?.takeIf { it.isDirty }) { padding ->
        val current = draft ?: return@SettingsScaffold
        Column(Modifier.settingsPage(padding)) {
            CardGroup(Modifier.padding(top = 8.dp)) {
                card("about") { shape ->
                    FieldsCard(shape) {
                        OutlinedTextField(
                            value = current.name,
                            onValueChange = { draft = current.copy(name = it) },
                            label = { Text(stringResource(R.string.subagents_type_name)) },
                            supportingText = if (nameTaken) ({ Text(stringResource(R.string.subagents_type_name_taken)) }) else null,
                            isError = nameTaken,
                            singleLine = true,
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = current.purpose,
                            onValueChange = { draft = current.copy(purpose = it) },
                            label = { Text(stringResource(R.string.subagents_type_purpose)) },
                            maxLines = 3,
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = current.instructions,
                            onValueChange = { draft = current.copy(instructions = it) },
                            label = { Text(stringResource(R.string.subagents_type_instructions)) },
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp),
                        )
                    }
                }
                card("model") { shape ->
                    SubagentModelCard(current.model?.modelId, stringResource(R.string.subagents_model_common), shape, onPick = { pickingModel = true }, onReset = { draft = current.copy(model = null) })
                }
            }
            SectionHeader(stringResource(R.string.settings_tools))
            ChoicePill(
                FILTER_CHOICES,
                current.filter.mode,
                { mode ->
                    if (mode != current.filter.mode) {
                        draft = current.copy(filter = ToolFilter(mode, otherTools))
                        otherTools = current.filter.tools
                    }
                },
                Modifier.fillMaxWidth().padding(bottom = 12.dp),
                fillWidth = true,
                height = CHOICE_HEIGHT,
            )
            ToolChecklist(given, isAllowed = { current.filter.allows(it.spec.name) }) { tools, allowed ->
                val names = tools.map { it.spec.name }.toSet()
                val listed = allowed == (current.filter.mode == ToolListMode.ONLY)
                draft = current.copy(filter = current.filter.copy(tools = if (listed) current.filter.tools + names else current.filter.tools - names))
            }
            if (typeId != null) {
                TextButton(onClick = { store { it.withoutType(current.id) } }, modifier = Modifier.padding(top = 16.dp)) {
                    Text(stringResource(R.string.subagents_type_delete), color = MaterialTheme.colorScheme.error)
                }
            }
        }
        if (pickingModel) {
            ModelPickerSheet(
                model = current.model,
                agentId = null,
                onSelectModel = { draft = current.copy(model = it) },
                onSelectAgent = null,
                onDismiss = { pickingModel = false },
            )
        }
    }
}

private val FILTER_CHOICES = listOf(
    Choice(ToolListMode.EXCEPT, R.string.subagents_filter_except),
    Choice(ToolListMode.ONLY, R.string.subagents_filter_only),
)
