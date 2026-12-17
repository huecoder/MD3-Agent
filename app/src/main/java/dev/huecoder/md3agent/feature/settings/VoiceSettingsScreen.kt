package dev.huecoder.md3agent.feature.settings

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.rounded.Add
import com.composables.icons.materialsymbols.rounded.Assistant
import com.composables.icons.materialsymbols.rounded.Chevron_right
import com.composables.icons.materialsymbols.rounded.Graphic_eq
import com.composables.icons.materialsymbols.rounded.Mic
import com.composables.icons.materialsymbols.rounded.Record_voice_over
import com.composables.icons.materialsymbols.rounded.Smartphone
import com.composables.icons.materialsymbols.rounded.Translate
import com.composables.icons.materialsymbols.rounded.Volume_up
import dev.huecoder.md3agent.R
import dev.huecoder.md3agent.data.settings.InvokeInput
import dev.huecoder.md3agent.data.settings.LOCAL_RECOGNITION_ID
import dev.huecoder.md3agent.data.settings.SpeakReplies
import dev.huecoder.md3agent.data.settings.SpeechOutput
import dev.huecoder.md3agent.data.settings.VoicePurpose
import dev.huecoder.md3agent.data.settings.VoiceProvider
import dev.huecoder.md3agent.data.settings.VoiceSettings
import dev.huecoder.md3agent.ui.components.FormField
import dev.huecoder.md3agent.ui.components.SettingsScaffold
import dev.huecoder.md3agent.ui.components.ShapeBadge
import dev.huecoder.md3agent.ui.components.appViewModel
import dev.huecoder.md3agent.ui.components.groupedListColors
import dev.huecoder.md3agent.ui.haptics.clickHaptics

private enum class VoicePage(@StringRes val title: Int, val icon: ImageVector) {
    RECOGNITION(R.string.voice_page_recognition, MaterialSymbols.Rounded.Mic),
    SPEECH(R.string.voice_page_speech, MaterialSymbols.Rounded.Volume_up),
}

@Composable
fun VoiceSettingsScreen(onBack: () -> Unit, onOpenPage: (String) -> Unit) {
    val viewModel = appViewModel { SettingsViewModel(it.settings) }
    val settings by viewModel.settings.collectAsStateWithLifecycle()

    SettingsScaffold(stringResource(R.string.settings_voice), onBack) { padding ->
        val voice = settings?.voice ?: return@SettingsScaffold
        VoiceHome(voice, padding, onOpen = { onOpenPage(it.name) })
    }
}

@Composable
fun VoicePageScreen(
    page: String,
    onBack: () -> Unit,
    onEditProvider: (providerId: String?, purpose: VoicePurpose) -> Unit,
    onOpenLocalSpeech: () -> Unit,
) {
    val viewModel = appViewModel { SettingsViewModel(it.settings) }
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val voicePage = remember(page) { VoicePage.valueOf(page) }

    SettingsScaffold(stringResource(voicePage.title), onBack) { padding ->
        val voice = settings?.voice ?: return@SettingsScaffold
        when (voicePage) {
            VoicePage.RECOGNITION -> RecognitionPage(voice, onEditProvider, onOpenLocalSpeech, viewModel::updateVoice, padding)
            VoicePage.SPEECH -> SpeechPage(voice, onEditProvider, viewModel::updateVoice, padding)
        }
    }
}

@Composable
private fun VoiceHome(voice: VoiceSettings, padding: PaddingValues, onOpen: (VoicePage) -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(settingsPagePadding(padding)),
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
    ) {
        VoicePage.entries.forEachIndexed { index, entry ->
            val summary = when (entry) {
                VoicePage.RECOGNITION -> voice.transcriptionProvider?.name
                    ?: stringResource(if (voice.usesLocalRecognition) R.string.voice_local_title else R.string.settings_voice_no_provider)
                VoicePage.SPEECH -> when {
                    voice.speechOutput == SpeechOutput.SYSTEM -> stringResource(R.string.voice_output_system)
                    else -> voice.speechProvider?.name ?: stringResource(R.string.voice_output_system)
                }
            }
            SegmentedListItem(
                onClick = { onOpen(entry) },
                shapes = ListItemDefaults.segmentedShapes(index, VoicePage.entries.size),
                colors = groupedListColors(),
                leadingContent = { ShapeBadge(entry.icon) },
                supportingContent = { Text(summary) },
                trailingContent = { Icon(MaterialSymbols.Rounded.Chevron_right, contentDescription = null) },
            ) { Text(stringResource(entry.title), style = MaterialTheme.typography.titleMediumEmphasized) }
        }
    }
}

@Composable
private fun RecognitionPage(
    voice: VoiceSettings,
    onEditProvider: (String?, VoicePurpose) -> Unit,
    onOpenLocalSpeech: () -> Unit,
    onUpdate: ((VoiceSettings) -> VoiceSettings) -> Unit,
    padding: PaddingValues,
) {
    val localModels = appViewModel { LocalSpeechViewModel(it.localSpeech) }
    val localState by localModels.state.collectAsStateWithLifecycle()
    var editingLanguage by rememberSaveable { mutableStateOf(false) }
    val localSummary = stringResource(if (localState.rows.any { it.installed }) R.string.voice_local_summary_ready else R.string.voice_local_summary_empty)
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = settingsPagePadding(padding),
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
    ) {
        providerItems(
            purpose = VoicePurpose.RECOGNITION,
            providers = voice.recognitionProviders,
            selectedId = voice.transcriptionProvider?.id,
            addTitle = R.string.voice_add_recognition_provider,
            onSelect = { id -> onUpdate { it.copy(activeProviderId = id) } },
            onEdit = onEditProvider,
            local = LocalEntry(
                summary = localSummary,
                selected = voice.usesLocalRecognition,
                onSelect = { onUpdate { it.copy(activeProviderId = LOCAL_RECOGNITION_ID) } },
                onOpen = onOpenLocalSpeech,
            ),
        )
        item { Spacer(Modifier.height(SECTION_GAP)) }
        item {
            SettingCard(
                icon = MaterialSymbols.Rounded.Translate,
                title = stringResource(R.string.dictation_settings_language),
                summary = voice.language.ifBlank { stringResource(R.string.dictation_settings_language_auto) },
                shape = ListItemDefaults.segmentedShapes(0, 2).shape,
                onClick = { editingLanguage = true },
            )
        }
        item {
            ChoiceCard(
                icon = MaterialSymbols.Rounded.Assistant,
                title = R.string.voice_settings_invoke,
                summary = R.string.voice_settings_invoke_hint,
                choices = INVOKE_CHOICES,
                selected = voice.invokeInput,
                shape = ListItemDefaults.segmentedShapes(1, 2).shape,
            ) { value -> onUpdate { it.copy(invokeInput = value) } }
        }
    }
    if (editingLanguage) {
        LanguageDialog(
            saved = voice.language,
            onConfirm = { language ->
                onUpdate { it.copy(language = language) }
                editingLanguage = false
            },
            onDismiss = { editingLanguage = false },
        )
    }
}

@Composable
private fun SpeechPage(
    voice: VoiceSettings,
    onEditProvider: (String?, VoicePurpose) -> Unit,
    onUpdate: ((VoiceSettings) -> VoiceSettings) -> Unit,
    padding: PaddingValues,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = settingsPagePadding(padding),
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
    ) {
        item {
            ChoiceCard(
                icon = MaterialSymbols.Rounded.Volume_up,
                title = R.string.voice_settings_speak,
                summary = null,
                choices = SPEAK_CHOICES,
                selected = voice.speakReplies,
                shape = ListItemDefaults.segmentedShapes(0, 2).shape,
            ) { value -> onUpdate { it.copy(speakReplies = value) } }
        }
        item {
            ChoiceCard(
                icon = MaterialSymbols.Rounded.Record_voice_over,
                title = R.string.voice_settings_engine,
                summary = outputHint(voice),
                choices = OUTPUT_CHOICES,
                selected = voice.speechOutput,
                shape = ListItemDefaults.segmentedShapes(1, 2).shape,
            ) { value -> onUpdate { it.copy(speechOutput = value) } }
        }
        item { Spacer(Modifier.height(SECTION_GAP)) }
        providerItems(
            purpose = VoicePurpose.SPEECH,
            providers = voice.speechProviders,
            selectedId = voice.speechProvider?.id,
            addTitle = R.string.voice_add_speech_provider,
            onSelect = { id -> onUpdate { it.copy(speechProviderId = id) } },
            onEdit = onEditProvider,
        )
    }
}

@Composable
private fun <T> ChoiceCard(
    icon: ImageVector,
    @StringRes title: Int,
    @StringRes summary: Int?,
    choices: List<Choice<T>>,
    selected: T,
    shape: Shape,
    onSelect: (T) -> Unit,
) {
    SettingCard(
        icon = icon,
        title = stringResource(title),
        summary = summary?.let { stringResource(it) },
        shape = shape,
        below = { ChoicePill(choices, selected, onSelect, Modifier.fillMaxWidth(), fillWidth = true, height = CHOICE_HEIGHT) },
    )
}

private fun LazyListScope.providerItems(
    purpose: VoicePurpose,
    providers: List<VoiceProvider>,
    selectedId: String?,
    @StringRes addTitle: Int,
    onSelect: (String) -> Unit,
    onEdit: (String?, VoicePurpose) -> Unit,
    local: LocalEntry? = null,
) {
    val offset = if (local != null) 1 else 0
    val count = providers.size + 1 + offset
    if (local != null) {
        item(key = "local-$purpose") {
            SegmentedListItem(
                onClick = local.onOpen,
                shapes = ListItemDefaults.segmentedShapes(0, count),
                colors = groupedListColors(),
                leadingContent = { ShapeBadge(MaterialSymbols.Rounded.Smartphone) },
                supportingContent = { Text(local.summary, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                trailingContent = {
                    val title = stringResource(R.string.voice_local_title)
                    RadioButton(selected = local.selected, onClick = local.onSelect, modifier = Modifier.semantics { contentDescription = title })
                },
            ) { Text(stringResource(R.string.voice_local_title), style = MaterialTheme.typography.titleMediumEmphasized, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
    }
    itemsIndexed(providers, key = { _, provider -> "$purpose-${provider.id}" }) { index, provider ->
        SegmentedListItem(
            onClick = { onEdit(provider.id, purpose) },
            shapes = ListItemDefaults.segmentedShapes(index + offset, count),
            colors = groupedListColors(),
            leadingContent = { ShapeBadge(MaterialSymbols.Rounded.Graphic_eq) },
            supportingContent = { Text(provider.baseUrl, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            trailingContent = {
                RadioButton(
                    selected = provider.id == selectedId,
                    onClick = { onSelect(provider.id) },
                    modifier = Modifier.semantics { contentDescription = provider.name },
                )
            },
        ) { Text(provider.name, style = MaterialTheme.typography.titleMediumEmphasized, maxLines = 1, overflow = TextOverflow.Ellipsis) }
    }
    item(key = "add-$purpose") {
        SettingCard(
            icon = MaterialSymbols.Rounded.Add,
            title = stringResource(addTitle),
            summary = stringResource(R.string.voice_settings_add_provider_summary),
            shape = ListItemDefaults.segmentedShapes(count - 1, count).shape,
            badgeContainer = MaterialTheme.colorScheme.surfaceContainerHighest,
            badgeContent = MaterialTheme.colorScheme.onSurface,
            onClick = { onEdit(null, purpose) },
        )
    }
}

private class LocalEntry(val summary: String, val selected: Boolean, val onSelect: () -> Unit, val onOpen: () -> Unit)

private val SECTION_GAP = 16.dp

@Composable
private fun LanguageDialog(saved: String, onConfirm: (String) -> Unit, onDismiss: () -> Unit) {
    var text by rememberSaveable { mutableStateOf(saved) }
    AlertDialog(
        modifier = Modifier.clickHaptics(),
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.dictation_settings_language)) },
        text = {
            FormField(
                value = text,
                onValueChange = { text = it },
                label = stringResource(R.string.dictation_settings_language),
                placeholder = stringResource(R.string.dictation_settings_language_placeholder),
                supportingText = stringResource(R.string.dictation_settings_language_hint),
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = { TextButton(onClick = { onConfirm(text.trim()) }) { Text(stringResource(R.string.settings_save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.home_delete_chat_cancel)) } },
    )
}

private fun outputHint(voice: VoiceSettings): Int = when {
    voice.speechOutput == SpeechOutput.SYSTEM -> R.string.voice_settings_engine_hint_system
    voice.speechProvider == null -> R.string.voice_settings_engine_needs_provider
    else -> R.string.voice_settings_engine_hint_provider
}

private val INVOKE_CHOICES = listOf(
    Choice(InvokeInput.TEXT, R.string.voice_settings_invoke_text),
    Choice(InvokeInput.VOICE, R.string.voice_settings_invoke_voice),
)

private val SPEAK_CHOICES = listOf(
    Choice(SpeakReplies.NEVER, R.string.voice_speak_never),
    Choice(SpeakReplies.AFTER_VOICE_INPUT, R.string.voice_speak_after_voice),
    Choice(SpeakReplies.ALWAYS, R.string.voice_speak_always),
)

private val OUTPUT_CHOICES = listOf(
    Choice(SpeechOutput.SYSTEM, R.string.voice_output_system),
    Choice(SpeechOutput.PROVIDER, R.string.voice_output_provider),
)
