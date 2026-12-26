package dev.huecoder.md3agent.feature.settings

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.rounded.Add
import com.composables.icons.materialsymbols.rounded.Check
import com.composables.icons.materialsymbols.rounded.Delete
import com.composables.icons.materialsymbols.rounded.Download
import com.composables.icons.materialsymbols.rounded.Link
import com.composables.icons.materialsymbols.rounded.Menu_book
import com.composables.icons.materialsymbols.rounded.Public
import com.composables.icons.materialsymbols.rounded.Upload_file
import dev.huecoder.md3agent.R
import dev.huecoder.md3agent.skills.Skill
import dev.huecoder.md3agent.skills.SkillArchive
import dev.huecoder.md3agent.skills.SkillHit
import dev.huecoder.md3agent.skills.readUpTo
import dev.huecoder.md3agent.ui.components.AppBottomSheet
import dev.huecoder.md3agent.ui.components.CheckSwitch
import dev.huecoder.md3agent.ui.components.SearchField
import dev.huecoder.md3agent.ui.components.SectionHeader
import dev.huecoder.md3agent.data.backup.ExportOptions
import dev.huecoder.md3agent.ui.components.SettingsScaffold
import dev.huecoder.md3agent.ui.components.ShapeBadge
import dev.huecoder.md3agent.ui.components.appViewModel
import dev.huecoder.md3agent.ui.components.groupedListColors
import dev.huecoder.md3agent.ui.haptics.clickHaptics
import dev.huecoder.md3agent.ui.text.UiText
import dev.huecoder.md3agent.ui.text.asString
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun SkillsScreen(onBack: () -> Unit) {
    val viewModel = appViewModel { SkillsViewModel(it.skills, it.skillInstaller, it.skillSearch) }
    val skills by viewModel.skills.collectAsStateWithLifecycle()
    val state by viewModel.state.collectAsStateWithLifecycle()
    var openedSkill by rememberSaveable { mutableStateOf<String?>(null) }
    var adding by rememberSaveable { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val opened = skills.firstOrNull { it.name == openedSkill }
    val message = state.message?.asString()

    LaunchedEffect(message) {
        if (message == null) return@LaunchedEffect
        if (state.lastInstallSucceeded) adding = false
        snackbar.showSnackbar(message)
        viewModel.consumeMessage()
    }

    SettingsScaffold(
        title = stringResource(R.string.settings_skills),
        onBack = onBack,
        actions = { ExportButton("skills", ExportOptions(skills = true)) },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { adding = true },
                icon = { Icon(MaterialSymbols.Rounded.Add, contentDescription = null) },
                text = { Text(stringResource(R.string.skills_add)) },
                modifier = Modifier.navigationBarsPadding(),
            )
        },
        snackbarHost = { SkillsSnackbarHost(snackbar) },
    ) { padding ->
        val query = state.query.trim()
        val shown = remember(skills, query) { skills.filter { it.matches(query) } }
        val installedNames = remember(skills) { skills.map { it.name.lowercase() }.toSet() }
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = padding.calculateTopPadding(), bottom = FAB_CLEARANCE),
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
        ) {
            item(key = "search") {
                SearchField(state.query, viewModel::setQuery, stringResource(R.string.skills_search_hint), Modifier.padding(vertical = 8.dp))
            }
            installedSection(skills, shown, query, onOpen = { openedSkill = it.name }, onEnabled = viewModel::setEnabled)
            if (state.catalog != CatalogState.Idle) {
                catalogSection(state.catalog, state.installing, installedNames, onInstall = viewModel::installHit, onRetry = viewModel::retrySearch)
            }
        }
    }

    opened?.let { skill ->
        SkillDetailsSheet(
            skill = skill,
            snackbar = if (adding) null else snackbar,
            onEnabled = { viewModel.setEnabled(skill.name, it) },
            onDelete = {
                openedSkill = null
                viewModel.delete(skill.name)
            },
            onDismiss = { openedSkill = null },
        )
    }
    if (adding) {
        AddSkillSheet(
            installing = state.installing,
            snackbar = snackbar,
            onInstallLink = viewModel::installFromLink,
            onInstallFile = viewModel::installFromFile,
            onTooLarge = { viewModel.showMessage(UiText.Resource(R.string.skills_error_large)) },
            onDismiss = { adding = false },
        )
    }
}

private fun Skill.matches(query: String): Boolean =
    query.isEmpty() || name.contains(query, ignoreCase = true) || description.contains(query, ignoreCase = true)

private fun LazyListScope.installedSection(
    all: List<Skill>,
    shown: List<Skill>,
    query: String,
    onOpen: (Skill) -> Unit,
    onEnabled: (String, Boolean) -> Unit,
) {
    item(key = "installed-header") {
        SectionHeader(stringResource(R.string.skills_installed_count, all.size), topPadding = 8.dp)
    }
    when {
        all.isEmpty() -> item(key = "installed-empty") { EmptySkills() }
        shown.isEmpty() -> item(key = "installed-none") { Caption(stringResource(R.string.skills_no_match, query)) }
        else -> itemsIndexed(shown, key = { _, skill -> "skill/${skill.name}" }) { index, skill ->
            SegmentedListItem(
                onClick = { onOpen(skill) },
                shapes = ListItemDefaults.segmentedShapes(index, shown.size),
                colors = groupedListColors(),
                leadingContent = {
                    ShapeBadge(
                        MaterialSymbols.Rounded.Menu_book,
                        containerColor = if (skill.enabled) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
                        contentColor = if (skill.enabled) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
                supportingContent = skill.description.takeIf { it.isNotBlank() }?.let { { Text(it, maxLines = 2, overflow = TextOverflow.Ellipsis) } },
                trailingContent = { CheckSwitch(checked = skill.enabled, onCheckedChange = { onEnabled(skill.name, it) }) },
                modifier = Modifier.animateItem(),
            ) { Text(skill.name, style = MaterialTheme.typography.titleMediumEmphasized, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
    }
}

private fun LazyListScope.catalogSection(
    catalog: CatalogState,
    installing: InstallSource?,
    installedNames: Set<String>,
    onInstall: (SkillHit) -> Unit,
    onRetry: () -> Unit,
) {
    item(key = "catalog-header") {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            SectionHeader(stringResource(R.string.skills_catalog_header), Modifier.weight(1f))
            if (catalog == CatalogState.Searching) LoadingIndicator(Modifier.padding(top = 16.dp, end = 4.dp).size(CATALOG_LOADER_SIZE))
        }
    }
    when (catalog) {
        CatalogState.Idle, CatalogState.Searching -> Unit
        CatalogState.Failed -> item(key = "catalog-failed") {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Caption(stringResource(R.string.skills_error_search), Modifier.weight(1f))
                TextButton(onClick = onRetry) { Text(stringResource(R.string.skills_retry)) }
            }
        }
        is CatalogState.Found -> if (catalog.hits.isEmpty()) {
            item(key = "catalog-empty") { Caption(stringResource(R.string.skills_search_empty)) }
        } else {
            itemsIndexed(catalog.hits, key = { _, hit -> "hit/${hit.source}/${hit.skillId}" }) { index, hit ->
                val installed = hit.skillId.lowercase() in installedNames || hit.name.lowercase() in installedNames
                val busy = (installing as? InstallSource.Catalog)?.hit == hit
                SegmentedListItem(
                    onClick = { if (!installed && installing == null) onInstall(hit) },
                    shapes = ListItemDefaults.segmentedShapes(index, catalog.hits.size),
                    colors = groupedListColors(),
                    leadingContent = { ShapeBadge(MaterialSymbols.Rounded.Public, containerColor = MaterialTheme.colorScheme.secondaryContainer, contentColor = MaterialTheme.colorScheme.onSecondaryContainer) },
                    supportingContent = { Text(stringResource(R.string.skills_hit_summary, hit.source, hit.installs), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    trailingContent = { HitAction(installed, busy, enabled = installing == null) { onInstall(hit) } },
                    modifier = Modifier.animateItem(),
                ) { Text(hit.name, style = MaterialTheme.typography.titleMediumEmphasized, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
        }
    }
}

@Composable
private fun HitAction(installed: Boolean, busy: Boolean, enabled: Boolean, onInstall: () -> Unit) {
    Box(Modifier.size(HIT_ACTION_SIZE), contentAlignment = Alignment.Center) {
        when {
            busy -> LoadingIndicator(Modifier.size(CATALOG_LOADER_SIZE))
            installed -> Icon(MaterialSymbols.Rounded.Check, contentDescription = stringResource(R.string.skills_installed_mark), tint = MaterialTheme.colorScheme.primary)
            else -> FilledTonalIconButton(onClick = onInstall, enabled = enabled, shapes = IconButtonDefaults.shapes()) {
                Icon(MaterialSymbols.Rounded.Download, contentDescription = stringResource(R.string.skills_install_button))
            }
        }
    }
}

@Composable
private fun EmptySkills() {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp, horizontal = 24.dp),
    ) {
        ShapeBadge(MaterialSymbols.Rounded.Menu_book, size = EMPTY_BADGE_SIZE)
        Text(stringResource(R.string.skills_empty), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Text(
            stringResource(R.string.skills_empty_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun Caption(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(horizontal = 12.dp, vertical = 8.dp),
    )
}

@Composable
private fun DeleteSkillDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        modifier = Modifier.clickHaptics(),
        onDismissRequest = onDismiss,
        icon = { Icon(MaterialSymbols.Rounded.Delete, contentDescription = null) },
        title = { Text(stringResource(R.string.skills_delete)) },
        text = { Text(stringResource(R.string.skills_delete_confirm)) },
        confirmButton = {
            TextButton(onClick = onConfirm) { Text(stringResource(R.string.skills_delete), color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.skills_cancel)) } },
    )
}

@Composable
private fun SkillDetailsSheet(
    skill: Skill,
    snackbar: SnackbarHostState?,
    onEnabled: (Boolean) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    var confirmingDelete by remember(skill.name) { mutableStateOf(false) }
    if (confirmingDelete) {
        DeleteSkillDialog(onConfirm = onDelete, onDismiss = { confirmingDelete = false })
    }
    AppBottomSheet(onDismissRequest = onDismiss, modifier = Modifier.clickHaptics()) {
        Box(Modifier.fillMaxWidth()) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = SHEET_PADDING)
                    .navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    ShapeBadge(MaterialSymbols.Rounded.Menu_book)
                    Text(skill.name, style = MaterialTheme.typography.titleLargeEmphasized, modifier = Modifier.weight(1f))
                    if (skill.builtIn) Text(stringResource(R.string.skills_built_in), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (skill.description.isNotBlank()) {
                    Text(skill.description, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                SegmentedListItem(
                    onClick = { onEnabled(!skill.enabled) },
                    shapes = ListItemDefaults.segmentedShapes(0, 1),
                    colors = groupedListColors(),
                    supportingContent = { Text(stringResource(R.string.skills_enabled_summary)) },
                    trailingContent = { CheckSwitch(checked = skill.enabled, onCheckedChange = onEnabled) },
                ) { Text(stringResource(R.string.skills_enabled), style = MaterialTheme.typography.titleMediumEmphasized) }
                if (!skill.builtIn) OutlinedButton(
                    onClick = { confirmingDelete = true },
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.fillMaxWidth().heightIn(min = BUTTON_HEIGHT),
                ) {
                    Icon(MaterialSymbols.Rounded.Delete, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                    Text(stringResource(R.string.skills_delete), modifier = Modifier.padding(start = ButtonDefaults.IconSpacing))
                }
                Box(Modifier.padding(bottom = 8.dp))
            }
            snackbar?.let { SkillsSnackbarHost(it, Modifier.align(Alignment.BottomCenter)) }
        }
    }
}

@Composable
private fun AddSkillSheet(
    installing: InstallSource?,
    snackbar: SnackbarHostState,
    onInstallLink: (String) -> Unit,
    onInstallFile: (String, ByteArray) -> Unit,
    onTooLarge: () -> Unit,
    onDismiss: () -> Unit,
) {
    var link by rememberSaveable { mutableStateOf("") }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val file = readPickedFile(context, uri)
            if (file == null) onTooLarge() else onInstallFile(file.first, file.second)
        }
    }
    val canInstall = link.isNotBlank() && installing == null
    AppBottomSheet(onDismissRequest = onDismiss, modifier = Modifier.clickHaptics()) {
        Box(Modifier.fillMaxWidth()) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = SHEET_PADDING)
                    .navigationBarsPadding()
                    .imePadding(),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
            Text(stringResource(R.string.skills_add_title), style = MaterialTheme.typography.titleLargeEmphasized)
            OutlinedTextField(
                value = link,
                onValueChange = { link = it },
                label = { Text(stringResource(R.string.skills_link_label)) },
                leadingIcon = { Icon(MaterialSymbols.Rounded.Link, contentDescription = null) },
                supportingText = { Text(stringResource(R.string.skills_link_hint)) },
                singleLine = true,
                shape = MaterialTheme.shapes.medium,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { if (canInstall) onInstallLink(link.trim()) }),
                modifier = Modifier.fillMaxWidth(),
            )
            Button(
                onClick = { onInstallLink(link.trim()) },
                enabled = canInstall,
                shape = MaterialTheme.shapes.extraLarge,
                contentPadding = PaddingValues(vertical = 16.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (installing == InstallSource.Link) LoadingIndicator(Modifier.size(ButtonDefaults.IconSize * 2)) else Text(stringResource(R.string.skills_install_button))
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                HorizontalDivider(Modifier.weight(1f))
                Text(stringResource(R.string.skills_or), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                HorizontalDivider(Modifier.weight(1f))
            }
            OutlinedButton(
                onClick = { picker.launch(arrayOf(ANY_FILE)) },
                enabled = installing == null,
                shape = MaterialTheme.shapes.extraLarge,
                contentPadding = PaddingValues(vertical = 16.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (installing == InstallSource.File) {
                    LoadingIndicator(Modifier.size(ButtonDefaults.IconSize * 2))
                } else {
                    Icon(MaterialSymbols.Rounded.Upload_file, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                    Text(stringResource(R.string.skills_choose_file), modifier = Modifier.padding(start = ButtonDefaults.IconSpacing))
                }
            }
                Text(
                    stringResource(R.string.skills_from_file_summary),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
                )
            }
            SkillsSnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
        }
    }
}

@Composable
private fun SkillsSnackbarHost(hostState: SnackbarHostState, modifier: Modifier = Modifier) {
    SnackbarHost(
        hostState,
        modifier.windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime)),
    )
}

private suspend fun readPickedFile(context: Context, uri: Uri): Pair<String, ByteArray>? = withContext(Dispatchers.IO) {
    val name = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) cursor.getString(0) else null
    }.orEmpty()
    val bytes = context.contentResolver.openInputStream(uri)?.use { it.readUpTo(SkillArchive.MAX_ARCHIVE_BYTES) }
    bytes?.let { name to it }
}

private const val ANY_FILE = "*/*"
private val FAB_CLEARANCE = 112.dp
private val CATALOG_LOADER_SIZE = 28.dp
private val HIT_ACTION_SIZE = 48.dp
private val EMPTY_BADGE_SIZE = 72.dp
private val SHEET_PADDING = 24.dp
private val BUTTON_HEIGHT = 48.dp
