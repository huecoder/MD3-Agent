package dev.huecoder.md3agent.feature.chat

import androidx.compose.animation.core.animateFloatAsState
import dev.huecoder.md3agent.ui.components.AnimatedIcon
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.rounded.Arrow_back
import com.composables.icons.materialsymbols.rounded.Expand_more
import com.composables.icons.materialsymbols.rounded.Redo
import com.composables.icons.materialsymbols.rounded.Undo
import dev.huecoder.md3agent.R
import dev.huecoder.md3agent.data.changes.ChangeDirection
import dev.huecoder.md3agent.data.changes.ChangePlan
import dev.huecoder.md3agent.data.changes.ChangeVerdict
import dev.huecoder.md3agent.data.changes.DiffKind
import dev.huecoder.md3agent.data.changes.DiffLine
import dev.huecoder.md3agent.data.changes.DiffRow
import dev.huecoder.md3agent.data.changes.FileChange
import dev.huecoder.md3agent.data.changes.LineDiff
import dev.huecoder.md3agent.data.changes.ReplyChanges
import kotlinx.coroutines.launch

private const val CONTEXT_LINES = 3
private const val MAX_ROWS = 500

@Composable
fun ChangesReview(
    changes: ReplyChanges?,
    loadDiff: suspend (FileChange) -> List<DiffLine>?,
    plan: suspend (List<FileChange>, ChangeDirection) -> List<ChangePlan>,
    apply: suspend (List<ChangePlan>, Set<String>, ChangeDirection) -> Unit,
    onClose: () -> Unit,
) {
    BackHandler(onBack = onClose)
    val scope = rememberCoroutineScope()
    var conflict by remember { mutableStateOf<Pair<List<ChangePlan>, ChangeDirection>?>(null) }
    val run = { files: List<FileChange>, direction: ChangeDirection ->
        scope.launch {
            val plans = plan(files, direction)
            if (plans.any { it.verdict == ChangeVerdict.CHANGED_SINCE }) conflict = plans to direction else apply(plans, emptySet(), direction)
        }
        Unit
    }
    val files = changes?.files.orEmpty()
    val live = files.filterNot { it.rolledBack }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.padding(start = 4.dp, end = 8.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) { Icon(MaterialSymbols.Rounded.Arrow_back, contentDescription = stringResource(R.string.common_back)) }
                Column(Modifier.weight(1f).padding(start = 4.dp)) {
                    Text(stringResource(R.string.changes_title), style = MaterialTheme.typography.titleLarge)
                    if (changes != null) DiffStat(changes.added, changes.removed)
                }
                if (files.isNotEmpty()) {
                    val undo = live.isNotEmpty()
                    TextButton(onClick = { if (undo) run(live, ChangeDirection.UNDO) else run(files, ChangeDirection.REDO) }) {
                        Text(stringResource(if (undo) R.string.changes_undo_all else R.string.changes_restore_all))
                    }
                }
            }
            LazyColumn(
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(files, key = { it.path }) { change ->
                    FileCard(change, loadDiff, onToggle = { run(listOf(change), if (change.rolledBack) ChangeDirection.REDO else ChangeDirection.UNDO) })
                }
            }
        }
    }
    conflict?.let { (plans, direction) ->
        val changed = plans.filter { it.verdict == ChangeVerdict.CHANGED_SINCE }.map { it.change.path }.toSet()
        AlertDialog(
            onDismissRequest = { conflict = null },
            title = { Text(stringResource(R.string.changes_conflict_title)) },
            text = { Text(stringResource(R.string.changes_conflict_body, changed.size)) },
            confirmButton = {
                TextButton(onClick = { conflict = null; scope.launch { apply(plans, changed, direction) } }) { Text(stringResource(R.string.changes_overwrite)) }
            },
            dismissButton = {
                TextButton(onClick = { conflict = null; scope.launch { apply(plans, emptySet(), direction) } }) { Text(stringResource(R.string.changes_skip)) }
            },
        )
    }
}

@Composable
internal fun FileCard(change: FileChange, loadDiff: suspend (FileChange) -> List<DiffLine>?, onToggle: (() -> Unit)?) {
    var expanded by remember { mutableStateOf(false) }
    val chevronTurn by animateFloatAsState(if (expanded) 180f else 0f, label = "file-chevron")
    Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth().animateContentSize()) {
        Column {
            Row(
                Modifier.clickable { expanded = !expanded }.padding(start = 16.dp, top = 6.dp, end = 4.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f).alpha(if (change.rolledBack) 0.55f else 1f)) {
                    Text(fileName(change.path), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(folderOf(change.path), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.width(8.dp))
                when {
                    change.rolledBack -> Text(stringResource(R.string.changes_undone), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    change.created -> Text(stringResource(R.string.changes_new_file), style = MaterialTheme.typography.labelMedium, color = DiffColors.added())
                }
                if (change.diffable && !change.counts.isEmpty) DiffStat(change.counts.added, change.counts.removed, Modifier.padding(start = 8.dp))
                if (onToggle != null) {
                    IconButton(onClick = onToggle) {
                        AnimatedIcon(
                            if (change.rolledBack) MaterialSymbols.Rounded.Redo else MaterialSymbols.Rounded.Undo,
                            contentDescription = stringResource(if (change.rolledBack) R.string.changes_restore_file else R.string.changes_undo_file),
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                Icon(
                    MaterialSymbols.Rounded.Expand_more,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(end = 12.dp).size(20.dp).rotate(chevronTurn),
                )
            }
            if (expanded) DiffBody(change, loadDiff)
        }
    }
}

@Composable
private fun DiffBody(change: FileChange, loadDiff: suspend (FileChange) -> List<DiffLine>?) {
    val loaded by produceState<Loaded>(Loaded.Loading, change.firstId, change.lastId) {
        value = loadDiff(change)?.let { Loaded.Lines(it) } ?: Loaded.Missing
    }
    var expandedStarts by remember { mutableStateOf(setOf<Int>()) }
    when (val state = loaded) {
        Loaded.Loading -> Unit
        Loaded.Missing -> Text(
            stringResource(R.string.changes_no_preview),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
        )
        is Loaded.Lines -> {
            val rows = remember(state, expandedStarts) { LineDiff.rows(state.lines, if (change.created) null else CONTEXT_LINES, expandedStarts) }
            BoxWithConstraints(Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
                val minWidth = this.maxWidth
                Column(Modifier.horizontalScroll(rememberScrollState())) {
                    Column(Modifier.widthIn(min = minWidth).width(IntrinsicSize.Max)) {
                        rows.take(MAX_ROWS).forEach { row ->
                            when (row) {
                                is DiffRow.Line -> LineRow(row.line)
                                is DiffRow.Collapsed -> CollapsedRow(row.count) { expandedStarts = expandedStarts + row.from }
                            }
                        }
                        if (rows.size > MAX_ROWS) {
                            Text(
                                stringResource(R.string.changes_more_lines, rows.size - MAX_ROWS),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

private sealed interface Loaded {
    data object Loading : Loaded

    data object Missing : Loaded

    data class Lines(val lines: List<DiffLine>) : Loaded
}

@Composable
private fun LineRow(line: DiffLine) {
    val background = when (line.kind) {
        DiffKind.ADDED -> DiffColors.addedBackground()
        DiffKind.REMOVED -> DiffColors.removedBackground()
        DiffKind.SAME -> MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val marker = when (line.kind) {
        DiffKind.ADDED -> "+"
        DiffKind.REMOVED -> "−"
        DiffKind.SAME -> " "
    }
    Row(Modifier.fillMaxWidth().background(background)) {
        Text(
            (line.newNumber ?: line.oldNumber)?.toString().orEmpty(),
            style = CODE_STYLE,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
            textAlign = TextAlign.End,
            modifier = Modifier.width(44.dp).padding(end = 8.dp),
        )
        Text(marker, style = CODE_STYLE, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(14.dp))
        Text(line.text, style = CODE_STYLE, softWrap = false, modifier = Modifier.padding(end = 16.dp))
    }
}

@Composable
private fun CollapsedRow(count: Int, onExpand: () -> Unit) {
    Text(
        stringResource(R.string.changes_unchanged_lines, count),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.6f))
            .clickable(onClick = onExpand)
            .padding(horizontal = 16.dp, vertical = 6.dp),
    )
}

private val CODE_STYLE
    @Composable get() = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = 12.sp, lineHeight = 16.sp, color = MaterialTheme.colorScheme.onSurface)

private fun fileName(path: String) = path.substringAfterLast('/')

private fun folderOf(path: String): String {
    val parts = path.substringBeforeLast('/', "").split('/').filter { it.isNotEmpty() }
    return parts.takeLast(2).joinToString("/").let { if (parts.size > 2) "…/$it" else it }.ifEmpty { "/" }
}
