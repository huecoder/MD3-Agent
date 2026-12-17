package dev.huecoder.md3agent.feature.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.rounded.Chat
import com.composables.icons.materialsymbols.rounded.Folder_zip
import com.composables.icons.materialsymbols.rounded.Menu_book
import com.composables.icons.materialsymbols.rounded.Neurology
import com.composables.icons.materialsymbols.rounded.Shield_person
import com.composables.icons.materialsymbols.rounded.Tune
import dev.huecoder.md3agent.App
import dev.huecoder.md3agent.R
import dev.huecoder.md3agent.data.backup.BackupPlan
import dev.huecoder.md3agent.data.backup.Change
import dev.huecoder.md3agent.data.backup.ExportOptions
import dev.huecoder.md3agent.ui.components.SettingsScaffold
import dev.huecoder.md3agent.ui.haptics.clickHaptics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun BackupScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val container = (context.applicationContext as App).container
    val backup = container.backup
    val exporter = rememberExporter()
    var chats by rememberSaveable { mutableStateOf(true) }
    var settings by rememberSaveable { mutableStateOf(true) }
    var memory by rememberSaveable { mutableStateOf(true) }
    var skills by rememberSaveable { mutableStateOf(true) }
    var attachments by rememberSaveable { mutableStateOf(false) }
    var secrets by rememberSaveable { mutableStateOf(false) }
    var plan by remember { mutableStateOf<BackupPlan?>(null) }

    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) exporter.run({ plan = backup.inspect(uris) }, null)
    }

    val chatImporter = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            exporter.run(
                {
                    withContext(Dispatchers.IO) {
                        val input = context.contentResolver.openInputStream(uri) ?: error("Could not open the file")
                        input.use { container.chats.importFrom(it) }
                    }
                },
                context.getString(R.string.backup_imported),
            )
        }
    }

    plan?.let { current ->
        ImportDialog(
            plan = current,
            onConfirm = {
                plan = null
                exporter.run({ backup.apply(current) }, context.getString(R.string.backup_imported))
            },
            onDismiss = { plan = null },
        )
    }

    val picked = listOf("chats" to chats, "settings" to settings, "memory" to memory, "skills" to skills).filter { it.second }

    SettingsScaffold(stringResource(R.string.settings_backup), onBack) { padding ->
        Column(Modifier.settingsPage(padding)) {
            if (exporter.busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(bottom = 8.dp))
            CardGroup {
                card { shape -> CheckCard(MaterialSymbols.Rounded.Chat, R.string.backup_export_chats, chats, { chats = it }, shape) }
                card { shape -> CheckCard(MaterialSymbols.Rounded.Tune, R.string.backup_export_settings, settings, { settings = it }, shape) }
                card { shape -> CheckCard(MaterialSymbols.Rounded.Neurology, R.string.backup_export_memory, memory, { memory = it }, shape) }
                card { shape -> CheckCard(MaterialSymbols.Rounded.Menu_book, R.string.backup_export_skills, skills, { skills = it }, shape) }
                card { shape -> CheckCard(MaterialSymbols.Rounded.Folder_zip, R.string.backup_attachments, attachments, { attachments = it }, shape) }
                card { shape -> CheckCard(MaterialSymbols.Rounded.Shield_person, R.string.backup_secrets, secrets, { secrets = it }, shape) }
            }
            Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(
                    onClick = {
                        val name = picked.singleOrNull()?.first ?: "export"
                        exporter.start(
                            name,
                            ExportOptions(chats = chats, memory = memory, settings = settings, skills = skills, attachments = attachments, secrets = secrets),
                        )
                    },
                    enabled = !exporter.busy && picked.isNotEmpty(),
                    modifier = Modifier.weight(1f),
                ) { Text(stringResource(R.string.backup_export)) }
                FilledTonalButton(
                    onClick = { importer.launch(arrayOf("*/*")) },
                    enabled = !exporter.busy,
                    modifier = Modifier.weight(1f),
                ) { Text(stringResource(R.string.backup_import)) }
            }
            OutlinedButton(
                onClick = { chatImporter.launch(arrayOf("*/*")) },
                enabled = !exporter.busy,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            ) { Text(stringResource(R.string.home_import)) }
        }
    }
}

@Composable
private fun CheckCard(icon: ImageVector, title: Int, checked: Boolean, onChange: (Boolean) -> Unit, shape: Shape) {
    SettingCard(
        icon = icon,
        title = stringResource(title),
        shape = shape,
        onClick = { onChange(!checked) },
        trailing = { Checkbox(checked = checked, onCheckedChange = null) },
    )
}

@Composable
private fun ImportDialog(plan: BackupPlan, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        modifier = Modifier.clickHaptics(),
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.backup_import_title)) },
        text = {
            Column {
                if (plan.isEmpty) Text(stringResource(R.string.backup_import_nothing))
                ChangeLine(R.string.backup_import_chats, plan.chats)
                ChangeLine(R.string.backup_import_memory, plan.memories)
                if (plan.settings) Text(stringResource(R.string.backup_import_settings))
                if (plan.attachments > 0) Text(stringResource(R.string.backup_import_attachments, plan.attachments))
                if (plan.skills > 0) Text(stringResource(R.string.backup_import_skills, plan.skills))
                if (plan.unreadable > 0) Text(stringResource(R.string.backup_import_unreadable, plan.unreadable))
                if (!plan.isEmpty) {
                    Text(
                        stringResource(R.string.backup_import_note),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 12.dp),
                    )
                }
            }
        },
        confirmButton = {
            if (!plan.isEmpty) TextButton(onClick = onConfirm) { Text(stringResource(R.string.backup_import_confirm)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(if (plan.isEmpty) R.string.backup_import_close else R.string.backup_import_cancel)) } },
    )
}

@Composable
private fun ChangeLine(template: Int, change: Change) {
    if (change.total + change.same > 0) Text(stringResource(template, change.added, change.replaced, change.same))
}
