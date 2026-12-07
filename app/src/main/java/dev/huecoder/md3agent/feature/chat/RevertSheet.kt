package dev.huecoder.md3agent.feature.chat

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.rounded.Undo
import dev.huecoder.md3agent.R
import dev.huecoder.md3agent.data.changes.DiffLine
import dev.huecoder.md3agent.data.changes.FileChange
import dev.huecoder.md3agent.data.changes.ReplyChanges
import dev.huecoder.md3agent.ui.components.AppBottomSheet
import dev.huecoder.md3agent.ui.text.QuoteMarks

@Composable
fun RevertSheet(
    messages: List<ChatItem.User>,
    filesAfter: (String) -> Int,
    loadChanges: suspend (String) -> ReplyChanges?,
    loadDiff: suspend (FileChange) -> List<DiffLine>?,
    onRevert: (messageId: String) -> Unit,
    onDismiss: () -> Unit,
) {
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    AppBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxHeight(SHEET_HEIGHT)) {
            Text(stringResource(R.string.chat_revert_title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
            if (messages.isEmpty()) {
                Text(
                    stringResource(R.string.chat_revert_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 16.dp),
                )
            }
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(messages, key = { it.id }) { message ->
                    val open = message.id == selected
                    Column(Modifier.animateContentSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        MessageRow(message, filesAfter(message.id), open) { selected = if (open) null else message.id }
                        if (open) RevertDetail(message.id, loadChanges, loadDiff, onRevert)
                    }
                }
            }
        }
    }
}

@Composable
private fun MessageRow(message: ChatItem.User, files: Int, open: Boolean, onClick: () -> Unit) {
    val preview = QuoteMarks.plain(message.content).trim().ifEmpty { message.attachments.joinToString { it.name } }
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        color = if (open) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(preview, style = MaterialTheme.typography.bodyLarge, maxLines = if (open) 6 else 2, overflow = TextOverflow.Ellipsis)
            if (files > 0) {
                Text(stringResource(R.string.chat_revert_files, files), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@Composable
private fun RevertDetail(
    messageId: String,
    loadChanges: suspend (String) -> ReplyChanges?,
    loadDiff: suspend (FileChange) -> List<DiffLine>?,
    onRevert: (String) -> Unit,
) {
    val changes by produceState<ReplyChanges?>(null, messageId) { value = loadChanges(messageId) }
    val live = changes?.files.orEmpty().filterNot { it.rolledBack }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(start = 8.dp)) {
        live.forEach { change -> FileCard(change, loadDiff, onToggle = null) }
        Text(
            stringResource(R.string.chat_revert_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 8.dp),
        )
        Button(onClick = { onRevert(messageId) }, modifier = Modifier.fillMaxWidth()) {
            Icon(MaterialSymbols.Rounded.Undo, contentDescription = null, modifier = Modifier.size(18.dp))
            Text(stringResource(R.string.chat_revert_action), modifier = Modifier.padding(start = 8.dp))
        }
    }
}

private const val SHEET_HEIGHT = 0.85f
