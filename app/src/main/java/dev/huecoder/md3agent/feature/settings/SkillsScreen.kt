package dev.huecoder.md3agent.feature.settings

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.KeyboardOptions
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.rounded.Delete
import com.composables.icons.materialsymbols.rounded.Download
import com.composables.icons.materialsymbols.rounded.Menu_book
import com.composables.icons.materialsymbols.rounded.Search
import com.composables.icons.materialsymbols.rounded.Upload_file
import dev.huecoder.md3agent.R
import dev.huecoder.md3agent.skills.Skill
import dev.huecoder.md3agent.skills.SkillArchive
import dev.huecoder.md3agent.skills.SkillHit
import dev.huecoder.md3agent.skills.readUpTo
import dev.huecoder.md3agent.ui.components.CheckSwitch
import dev.huecoder.md3agent.ui.components.FormField
import dev.huecoder.md3agent.ui.components.SectionHeader
import dev.huecoder.md3agent.ui.components.SettingsScaffold
import dev.huecoder.md3agent.ui.components.appViewModel
import dev.huecoder.md3agent.ui.text.UiText
import dev.huecoder.md3agent.ui.text.asString
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.runtime.rememberCoroutineScope

@Composable
fun SkillsScreen(onBack: () -> Unit) {
    val viewModel = appViewModel { SkillsViewModel(it.skills, it.skillInstaller, it.skillSearch) }
    val skills by viewModel.skills.collectAsStateWithLifecycle()
    val state by viewModel.state.collectAsStateWithLifecycle()
    var link by rememberSaveable { mutableStateOf("") }
    var query by rememberSaveable { mutableStateOf("") }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val file = readPickedFile(context, uri)
            if (file == null) viewModel.showMessage(UiText.Resource(R.string.skills_error_large)) else viewModel.installFromFile(file.first, file.second)
        }
    }

    SettingsScaffold(title = stringResource(R.string.settings_skills), onBack = onBack) { padding ->
        Column(Modifier.settingsPage(padding), verticalArrangement = Arrangement.spacedBy(EDITOR_GROUP_GAP)) {
            Column {
                SectionHeader(stringResource(R.string.skills_installed_header), topPadding = 0.dp)
                if (skills.isEmpty()) SectionCaption(stringResource(R.string.skills_empty))
                CardGroup {
                    skills.forEach { skill ->
                        card(skill.name) { shape ->
                            SkillCard(skill, shape, { viewModel.setEnabled(skill.name, it) }, { viewModel.delete(skill.name) })
                        }
                    }
                }
            }
            Column {
                SectionHeader(stringResource(R.string.skills_install_header), topPadding = 0.dp)
                CardGroup {
                    card { shape ->
                        FieldsCard(shape) {
                            FormField(
                                value = link,
                                onValueChange = { link = it },
                                label = stringResource(R.string.skills_link_label),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            ActionRow(state.installing, stringResource(R.string.skills_install_button), link.isNotBlank()) { viewModel.installFromLink(link) }
                        }
                    }
                    card { shape ->
                        SettingCard(
                            icon = MaterialSymbols.Rounded.Upload_file,
                            title = stringResource(R.string.skills_from_file),
                            summary = stringResource(R.string.skills_from_file_summary),
                            shape = shape,
                            onClick = { picker.launch(arrayOf("*/*")) },
                        )
                    }
                }
            }
            Column {
                SectionHeader(stringResource(R.string.skills_search_header), topPadding = 0.dp)
                CardGroup {
                    card { shape ->
                        FieldsCard(shape) {
                            FormField(
                                value = query,
                                onValueChange = { query = it },
                                label = stringResource(R.string.skills_search_label),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            ActionRow(state.searching, stringResource(R.string.skills_search_button), query.isNotBlank()) { viewModel.search(query) }
                        }
                    }
                    state.hits?.forEach { hit ->
                        card("hit-${hit.source}/${hit.skillId}") { shape -> HitCard(hit, shape, state.installing) { viewModel.installHit(hit) } }
                    }
                }
                if (state.hits?.isEmpty() == true) SectionCaption(stringResource(R.string.skills_search_empty), Modifier.padding(top = 8.dp))
            }
            state.message?.let { Text(it.asString(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(horizontal = 12.dp)) }
        }
    }
}

@Composable
private fun ColumnScope.ActionRow(busy: Boolean, label: String, enabled: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.End) {
        if (busy) LoadingIndicator(Modifier.padding(end = 12.dp)) else FilledTonalButton(onClick = onClick, enabled = enabled) { Text(label) }
    }
}

@Composable
private fun SkillCard(skill: Skill, shape: Shape, onEnabled: (Boolean) -> Unit, onDelete: () -> Unit) {
    SettingCard(
        icon = MaterialSymbols.Rounded.Menu_book,
        title = skill.name,
        summary = skill.description,
        summaryMaxLines = SUMMARY_LINES,
        shape = shape,
        onClick = { onEnabled(!skill.enabled) },
        trailing = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onDelete, shapes = IconButtonDefaults.shapes()) {
                    Icon(MaterialSymbols.Rounded.Delete, contentDescription = stringResource(R.string.skills_delete))
                }
                CheckSwitch(checked = skill.enabled, onCheckedChange = null)
            }
        },
    )
}

@Composable
private fun HitCard(hit: SkillHit, shape: Shape, busy: Boolean, onInstall: () -> Unit) {
    SettingCard(
        icon = MaterialSymbols.Rounded.Search,
        title = hit.name,
        summary = stringResource(R.string.skills_hit_summary, hit.source, hit.installs),
        summaryMaxLines = 1,
        shape = shape,
        onClick = onInstall.takeUnless { busy },
        trailing = { Icon(MaterialSymbols.Rounded.Download, contentDescription = stringResource(R.string.skills_install_button)) },
    )
}

private suspend fun readPickedFile(context: Context, uri: Uri): Pair<String, ByteArray>? = withContext(Dispatchers.IO) {
    val name = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) cursor.getString(0) else null
    }.orEmpty()
    val bytes = context.contentResolver.openInputStream(uri)?.use { it.readUpTo(SkillArchive.MAX_ARCHIVE_BYTES) }
    bytes?.let { name to it }
}

private const val SUMMARY_LINES = 2
