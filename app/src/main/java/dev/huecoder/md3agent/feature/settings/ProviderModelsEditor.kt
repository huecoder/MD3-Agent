package dev.huecoder.md3agent.feature.settings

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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.rounded.Tune
import com.composables.icons.materialsymbols.rounded.Hub
import dev.huecoder.md3agent.R
import dev.huecoder.md3agent.data.settings.ProviderModelListMode
import dev.huecoder.md3agent.feature.models.label
import dev.huecoder.md3agent.llm.models.ModelInfo
import dev.huecoder.md3agent.llm.models.ModelOutput
import dev.huecoder.md3agent.llm.models.ReasoningEffort
import dev.huecoder.md3agent.ui.components.FormField
import dev.huecoder.md3agent.ui.text.asString

@Composable
internal fun ProviderModelsEditor(
    form: ProviderForm,
    available: Loaded<ModelInfo>,
    onEdit: ((ProviderForm) -> ProviderForm) -> Unit,
    onAddModel: (String) -> Unit,
    onRemoveModel: (String) -> Unit,
    onUpdateModel: (ModelInfo) -> Unit,
    onGetAvailableModels: (Boolean) -> Unit,
    onSelectAvailableModels: (Set<String>) -> Unit,
) {
    var modelId by rememberSaveable { mutableStateOf("") }
    var availableDialog by rememberSaveable { mutableStateOf(false) }

    CardGroup {
        card("model-list-mode") { shape ->
            SettingCard(
                icon = MaterialSymbols.Rounded.Hub,
                title = stringResource(R.string.provider_models_mode),
                summary = stringResource(
                    if (form.modelListMode == ProviderModelListMode.AUTOMATIC) R.string.provider_models_automatic_summary
                    else R.string.provider_models_custom_summary,
                ),
                shape = shape,
                indentBelow = false,
                below = {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = form.modelListMode == ProviderModelListMode.AUTOMATIC,
                            onClick = { onEdit { it.copy(modelListMode = ProviderModelListMode.AUTOMATIC) } },
                            label = { Text(stringResource(R.string.provider_models_automatic)) },
                        )
                        FilterChip(
                            selected = form.modelListMode == ProviderModelListMode.CUSTOM,
                            onClick = { onEdit { it.copy(modelListMode = ProviderModelListMode.CUSTOM) } },
                            label = { Text(stringResource(R.string.provider_models_custom)) },
                        )
                    }
                },
            )
        }
        if (form.modelListMode == ProviderModelListMode.CUSTOM) {
            card("custom-models") { shape ->
                SettingCard(
                    icon = MaterialSymbols.Rounded.Tune,
                    title = stringResource(R.string.provider_models_custom_list),
                    summary = stringResource(R.string.provider_models_custom_list_summary),
                    shape = shape,
                    indentBelow = false,
                    below = {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                TextButton(
                                    onClick = {
                                        onGetAvailableModels(true)
                                        availableDialog = true
                                    },
                                    enabled = form.baseUrl.isNotBlank() && form.baseUrlError == null,
                                ) { Text(stringResource(R.string.provider_models_get_available)) }
                            }
                            OutlinedTextField(
                                value = modelId,
                                onValueChange = { modelId = it },
                                label = { Text(stringResource(R.string.provider_models_add_id)) },
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true,
                            )
                            TextButton(
                                onClick = { onAddModel(modelId); modelId = "" },
                                enabled = modelId.isNotBlank() && form.customModels.none { it.id == modelId.trim() },
                            ) { Text(stringResource(R.string.provider_models_add)) }
                            if (form.customModels.isEmpty()) {
                                Text(stringResource(R.string.provider_models_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
                            } else {
                                form.customModels.forEach { model ->
                                    CustomModelEditor(
                                        model = model,
                                        onRemove = { onRemoveModel(model.id) },
                                        onChange = onUpdateModel,
                                    )
                                }
                            }
                        }
                    },
                )
            }
        }
    }

    if (availableDialog) {
        AvailableModelsDialog(
            models = available.items,
            selected = form.customModels.mapTo(mutableSetOf()) { it.id },
            loading = available.loading,
            error = available.error?.asString(),
            onRefresh = { onGetAvailableModels(true) },
            onToggle = { model, checked ->
                val selection = form.customModels.mapTo(mutableSetOf()) { it.id }
                if (checked) selection.add(model.id) else selection.remove(model.id)
                onSelectAvailableModels(selection)
            },
            onDismiss = { availableDialog = false },
        )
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
                            onClick = {
                                val efforts = if (effort in model.reasoningEfforts) model.reasoningEfforts - effort
                                else model.reasoningEfforts + effort
                                onChange(model.copy(reasoningEfforts = ReasoningEffort.entries.filter { it in efforts }, reasoningEffortsConfigured = true))
                            },
                            label = { Text(stringResource(effort.label)) },
                        )
                    }
                }
            }
        }
    }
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
    models: List<ModelInfo>,
    selected: Set<String>,
    loading: Boolean,
    error: String?,
    onRefresh: () -> Unit,
    onToggle: (ModelInfo, Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val visible = models.filter { it.id.contains(query.trim(), ignoreCase = true) }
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
                if (loading) LoadingIndicator()
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                if (!loading && error == null && models.isEmpty()) {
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
                TextButton(onClick = onRefresh, enabled = !loading) { Text(stringResource(R.string.model_refresh)) }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.common_close))
            }
        },
    )
}
