package dev.huecoder.md3agent.feature.chat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.rounded.Close
import com.composables.icons.materialsymbols.rounded.Schedule
import dev.huecoder.md3agent.R
import dev.huecoder.md3agent.conversation.QueuedMessage
import dev.huecoder.md3agent.ui.text.QuoteMarks

class QueueControls(
    val items: List<QueuedMessage>,
    val onEdit: (QueuedMessage) -> Unit,
    val onCancel: (QueuedMessage) -> Unit,
)

@Composable
fun QueueStrip(controls: QueueControls, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Column(modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        controls.items.forEach { message ->
            key(message.id) {
                Surface(onClick = { controls.onEdit(message) }, shape = MaterialTheme.shapes.large, color = colors.surfaceContainerHighest) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(MaterialSymbols.Rounded.Schedule, contentDescription = null, tint = colors.onSurfaceVariant, modifier = Modifier.padding(start = 12.dp).size(ICON_SIZE))
                        Text(
                            QuoteMarks.plain(message.text).ifBlank { message.attachments.joinToString { it.name } },
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f).padding(horizontal = 8.dp, vertical = 8.dp),
                        )
                        IconButton(onClick = { controls.onCancel(message) }, modifier = Modifier.size(BUTTON_SIZE)) {
                            Icon(MaterialSymbols.Rounded.Close, contentDescription = stringResource(R.string.chat_queue_remove), modifier = Modifier.size(ICON_SIZE))
                        }
                    }
                }
            }
        }
    }
}

private val ICON_SIZE = 18.dp
private val BUTTON_SIZE = 36.dp
