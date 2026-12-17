package dev.huecoder.md3agent.feature.settings

import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.rounded.Close
import com.composables.icons.materialsymbols.rounded.Delete
import com.composables.icons.materialsymbols.rounded.Translate
import dev.huecoder.md3agent.R
import dev.huecoder.md3agent.ui.components.SettingsScaffold
import dev.huecoder.md3agent.ui.components.ShapeBadge
import dev.huecoder.md3agent.ui.components.appViewModel
import dev.huecoder.md3agent.ui.components.groupedListColors
import dev.huecoder.md3agent.voice.local.LocalModelsState
import dev.huecoder.md3agent.voice.local.LocalSpeech
import dev.huecoder.md3agent.voice.local.ModelRow
import dev.huecoder.md3agent.voice.local.ModelTransfer
import dev.huecoder.md3agent.voice.local.baseLanguage
import kotlinx.coroutines.flow.StateFlow
import java.util.Locale

class LocalSpeechViewModel(private val local: LocalSpeech) : ViewModel() {
    val state: StateFlow<LocalModelsState> = local.models.state

    fun refresh(force: Boolean = false) = local.models.refresh(force)

    fun download(name: String) = local.models.download(name)

    fun cancel(name: String) = local.models.cancel(name)

    fun delete(name: String) = local.delete(name)
}

@Composable
fun LocalSpeechScreen(onBack: () -> Unit) {
    val viewModel = appViewModel { LocalSpeechViewModel(it.localSpeech) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    var deleting by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { viewModel.refresh() }
    val locale = Locale.getDefault()
    val rows = remember(state.rows, locale) {
        val device = baseLanguage(locale.language)
        state.rows.sortedWith(compareBy({ device !in it.model.codes }, { languageTitle(it.model.codes, locale) }))
    }

    SettingsScaffold(stringResource(R.string.local_speech_title), onBack) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = settingsPagePadding(padding),
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
        ) {
            if (state.listFailed) {
                item {
                    SettingCard(
                        icon = MaterialSymbols.Rounded.Translate,
                        title = stringResource(R.string.local_speech_list_failed),
                        summary = stringResource(R.string.local_speech_retry),
                        onClick = { viewModel.refresh(force = true) },
                    )
                }
            }
            itemsIndexed(rows, key = { _, row -> row.model.name }) { index, row ->
                ModelItem(
                    row = row,
                    index = index,
                    count = rows.size,
                    title = languageTitle(row.model.codes, locale),
                    onDownload = { viewModel.download(row.model.name) },
                    onCancel = { viewModel.cancel(row.model.name) },
                    onDelete = { deleting = row.model.name },
                )
            }
            if (state.loading && rows.isEmpty()) {
                item { CircularProgressIndicator(Modifier.fillMaxWidth().size(32.dp)) }
            }
        }
    }
    deleting?.let { name ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(stringResource(R.string.local_speech_delete_title)) },
            text = { Text(stringResource(R.string.local_speech_delete_message, languageTitle(name.split('-'), locale))) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.delete(name)
                    deleting = null
                }) { Text(stringResource(R.string.local_speech_delete)) }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text(stringResource(R.string.home_delete_chat_cancel)) } },
        )
    }
}

@Composable
private fun ModelItem(
    row: ModelRow,
    index: Int,
    count: Int,
    title: String,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
    onDelete: () -> Unit,
) {
    val context = LocalContext.current
    val transfer = row.transfer
    val summary = when {
        transfer is ModelTransfer.Running -> transfer.percent?.let { stringResource(R.string.local_speech_percent, it) } ?: ""
        transfer is ModelTransfer.Failed -> stringResource(R.string.local_speech_failed)
        transfer is ModelTransfer.Incompatible -> stringResource(R.string.local_speech_incompatible)
        row.installed -> stringResource(R.string.local_speech_downloaded)
        else -> Formatter.formatShortFileSize(context, row.model.downloadBytes)
    }
    SegmentedListItem(
        onClick = { if (transfer is ModelTransfer.Running) onCancel() else if (!row.installed || row.outdated) onDownload() },
        shapes = ListItemDefaults.segmentedShapes(index, count),
        colors = groupedListColors(),
        leadingContent = { ShapeBadge(MaterialSymbols.Rounded.Translate) },
        supportingContent = { Text(summary, maxLines = 1) },
        trailingContent = {
            ModelAction(transfer, row, onDownload, onCancel, onDelete)
        },
    ) { Text(title, style = MaterialTheme.typography.titleMediumEmphasized, maxLines = 1, overflow = TextOverflow.Ellipsis) }
}

@Composable
private fun ModelAction(transfer: ModelTransfer?, row: ModelRow, onDownload: () -> Unit, onCancel: () -> Unit, onDelete: () -> Unit) {
    when {
        transfer is ModelTransfer.Running -> IconButton(onClick = onCancel) {
            val percent = transfer.percent
            if (percent == null) {
                CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
            } else {
                CircularProgressIndicator(progress = { percent / PERCENT }, modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
            }
            Icon(MaterialSymbols.Rounded.Close, contentDescription = stringResource(R.string.local_speech_cancel), modifier = Modifier.size(12.dp))
        }
        row.installed && row.outdated -> FilledTonalButton(onClick = onDownload) { Text(stringResource(R.string.local_speech_update)) }
        row.installed -> IconButton(onClick = onDelete) {
            Icon(MaterialSymbols.Rounded.Delete, contentDescription = stringResource(R.string.local_speech_delete))
        }
        else -> FilledTonalButton(onClick = onDownload) { Text(stringResource(R.string.local_speech_download)) }
    }
}

private fun languageTitle(codes: List<String>, locale: Locale): String =
    codes.joinToString(", ") { code ->
        Locale.forLanguageTag(code).getDisplayLanguage(locale).replaceFirstChar { it.titlecase(locale) }.ifBlank { code }
    }

private const val PERCENT = 100f
