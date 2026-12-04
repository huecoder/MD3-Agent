package dev.huecoder.md3agent.feature.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.rounded.Hub
import com.composables.icons.materialsymbols.rounded.Tune
import dev.huecoder.md3agent.R
import dev.huecoder.md3agent.data.settings.ProviderModelListMode
import dev.huecoder.md3agent.feature.models.label
import dev.huecoder.md3agent.llm.models.ModelInfo
import dev.huecoder.md3agent.llm.models.ModelOutput
import dev.huecoder.md3agent.llm.models.ReasoningEffort
import dev.huecoder.md3agent.ui.components.FormField
import dev.huecoder.md3agent.ui.text.asString

/** Everything the model-list editor can change; kept in one holder so the composable stays readable. */
@Immutable
internal class ProviderModelsActions(
    val edit: ((ProviderForm) -> ProviderForm) -> Unit,
    val addById: (String) -> Unit,
    val add: (ModelInfo) -> Unit,
    val remove: (String) -> Unit,
    val update: (ModelInfo) -> Unit,
    val loadAvailable: (Boolean) -> Unit,
)

@Composable
internal fun ProviderModelsEditor(form: ProviderForm, available: Loaded<ModelInfo>, actions: ProviderModelsActions) {
    var modelId by rememberSaveable { mutableStateOf("") }
    var availableDialog by rememberSaveable { mutableStateOf(false) }
    val custom = form.usesCustomModels

    CardGroup {
        card("model-list-mode") { shape ->
            SettingCard(
                icon = MaterialSymbols.Rounded.Hub,
                title = stringResource(R.string.provider_models_mode),
                summary = stringResource(
                    if (custom) R.string.provider_models_custom_summary else R.string.provider_models_automatic_summary,
                ),
                shape = shape,
                indentBelow = false,
                below = {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ModelListModeChip(
                            selected = !custom,
                            label = R.string.provider_models_automatic,
                            onClick = { actions.edit { it.copy(modelListMode = ProviderModelListMode.AUTOMATIC) } },
                        )
                        ModelListModeChip(
                            selected = custom,
                            label = R.string.provider_models_custom,
                            onClick = { actions.edit { it.copy(modelListMode = ProviderModelListMode.CUSTOM) } },
                        )
                    }
                },
            )
        }
        if (custom) {
            card("custom-models") { shape ->
                SettingCard(
                    icon = MaterialSymbols.Rounded.Tune,
                    title = stringResource(R.string.provider_models_custom_list),
                    summary = stringResource(R.string.provider_models_custom_list_summary),
                    shape = shape,
                    indentBelow = false,
                    below = {
                        CustomModelList(
                            form = form,
                            modelId = modelId,
                            onModelIdChange = { modelId = it },
                            actions = actions,
                            onOpenAvailable = {
                                actions.loadAvailable(true)
                                availableDialog = true
                            },
                        )
                    },
                )
            }
        }
    }

    if (availableDialog) {
        AvailableModelsDialog(
            available = available,
            selected = form.customModels.mapTo(mutableSetOf()) { it.id },
            onToggle = { model, checked -> if (checked) actions.add(model) else actions.remove(model.id) },
            onRefresh = { actions.loadAvailable(true) },
            onDismiss = { availableDialog = false },
        )
    }
}

@Composable
private fun ModelListModeChip(selected: Boolean, @StringRes label: Int, onClick: () -> Unit) {
    FilterChip(selected = selected, onClick = onClick, label = { Text(stringResource(label)) })
}

@Composable
private fun CustomModelList(
    form: ProviderForm,
    modelId: String,
    onModelIdChange: (String) -> Unit,
    actions: ProviderModelsActions,
    onOpenAvailable: () -> Unit,
) {
    val keyboard = LocalSoftwareKeyboardController.current
    val trimmedId = modelId.trim()
    val canAddById = trimmedId.isNotEmpty() && form.customModels.none { it.id == trimmedId }
    fun addTypedModel() {
        if (!canAddById) return
        actions.addById(trimmedId)
        onModelIdChange("")
        keyboard?.hide()
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        TextButton(
            onClick = onOpenAvailable,
            enabled = form.baseUrl.isNotBlank() && form.baseUrlError == null,
        ) { Text(stringResource(R.string.provider_models_get_available)) }
        OutlinedTextField(
            value = modelId,
            onValueChange = onModelIdChange,
            label = { Text(stringResource(R.string.provider_models_add_id)) },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { addTypedModel() }),
        )
        TextButton(onClick = { addTypedModel() }, enabled = canAddById) { Text(stringResource(R.string.provider_models_add)) }
        if (form.customModels.isEmpty()) {
            Text(stringResource(R.string.provider_models_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            form.customModels.forEach { model ->
                key(model.id) {
                    CustomModelEditor(model = model, onRemove = { actions.remove(model.id) }, onChange = actions.update)
                }
            }
        }
    }
}

@Composable
private fun CustomModelEditor(model: ModelInfo, onRemove: () -> Unit, onChange: (ModelInfo) -> Unit) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(model.displayName, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                TextButton(onClick = onRemove) { Text(stringResource(R.string.provider_models_remove)) }
            }
            Text(model.id, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FormField(
                value = model.customName.orEmpty(),
                onValueChange = { value -> onChange(model.copy(customName = value.takeIf { it.isNotBlank() })) },
                label = stringResource(R.string.provider_models_name),
                placeholder = model.displayName,
                modifier = Modifier.fillMaxWidth(),
            )
            CapabilitySwitch(
                label = stringResource(R.string.model_filter_vision),
                checked = model.vision == true,
                onCheckedChange = { onChange(model.copy(vision = it)) },
            )
            CapabilitySwitch(
                label = stringResource(R.string.model_filter_reasoning),
                checked = model.reasoning == true,
                onCheckedChange = { onChange(model.copy(reasoning = it)) },
            )
            CapabilitySwitch(
                label = stringResource(R.string.model_filter_images),
                checked = model.output != null && model.output != ModelOutput.TEXT,
                onCheckedChange = { onChange(model.copy(output = if (it) ModelOutput.TEXT_AND_IMAGE else ModelOutput.TEXT)) },
            )
            if (model.reasoning == true) {
                Text(stringResource(R.string.model_reasoning), style = MaterialTheme.typography.labelLarge)
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    ReasoningEffort.entries.forEach { effort ->
                        FilterChip(
                            selected = effort in model.reasoningEfforts,
                            onClick = { onChange(model.withEffortToggled(effort)) },
                            label = { Text(stringResource(effort.label)) },
                        )
                    }
                }
            }
        }
    }
}

/** Toggles one reasoning effort while keeping the declared order, and records that the list is no longer inferred. */
private fun ModelInfo.withEffortToggled(effort: ReasoningEffort): ModelInfo {
    val toggled = if (effort in reasoningEfforts) reasoningEfforts - effort else reasoningEfforts + effort
    return copy(
        reasoningEfforts = ReasoningEffort.entries.filter { it in toggled },
        reasoningEffortsConfigured = true,
    )
}

@Composable
private fun CapabilitySwitch(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable { onCheckedChange(!checked) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun AvailableModelsDialog(
    available: Loaded<ModelInfo>,
    selected: Set<String>,
    onToggle: (ModelInfo, Boolean) -> Unit,
    onRefresh: () -> Unit,
    onDismiss: () -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val needle = query.trim()
    val visible = available.items.filter {
        needle.isEmpty() || it.id.contains(needle, ignoreCase = true) || it.displayName.contains(needle, ignoreCase = true)
    }
    val error = available.error?.asString()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.provider_models_get_available)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FormField(
                    value = query,
                    onValueChange = { query = it },
                    label = stringResource(R.string.model_search),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (available.loading) LoadingIndicator()
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                if (!available.loading && error == null && available.items.isEmpty()) {
                    Text(stringResource(R.string.picker_models_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    items(visible, key = { it.id }) { model ->
                        val checked = model.id in selected
                        Row(
                            modifier = Modifier.fillMaxWidth().clickable { onToggle(model, !checked) }.padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(checked = checked, onCheckedChange = { onToggle(model, it) })
                            Column {
                                Text(model.displayName, maxLines = 1)
                                Text(model.id, maxLines = 1, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
                TextButton(onClick = onRefresh, enabled = !available.loading) { Text(stringResource(R.string.model_refresh)) }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_close)) }
        },
    )
}
