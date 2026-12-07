package dev.huecoder.md3agent.feature.chat

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.rounded.Close
import com.composables.icons.materialsymbols.rounded.Compress
import dev.huecoder.md3agent.R
import java.util.Locale
import kotlin.math.roundToInt

internal object TokenText {
    fun short(count: Int, suffix: String = "k"): String = when {
        count < THOUSAND -> count.toString()
        count >= ROUND_FROM -> (count / THOUSAND.toDouble()).roundToInt().toString() + suffix
        else -> String.format(Locale.ROOT, "%.1f", count / THOUSAND.toDouble()).removeSuffix(".0") + suffix
    }

    private const val THOUSAND = 1_000
    private const val ROUND_FROM = 100_000
}

@Composable
fun CompactionDivider(item: ChatItem.Compaction, modifier: Modifier = Modifier) {
    val text = if (item.before != null && item.after != null) {
        stringResource(R.string.chat_compacted, TokenText.short(item.before, "K"), TokenText.short(item.after, "K"))
    } else {
        stringResource(R.string.chat_compacting)
    }
    LabeledDivider(text, MaterialSymbols.Rounded.Compress, modifier)
}

@Composable
fun LoadEarlierRow(onClick: () -> Unit, modifier: Modifier = Modifier) {
    LabeledDivider(stringResource(R.string.chat_load_earlier), icon = null, modifier = modifier.clickable(onClick = onClick))
}

@Composable
private fun LabeledDivider(text: String, icon: ImageVector?, modifier: Modifier) {
    val tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = DIM)
    val line = MaterialTheme.colorScheme.outlineVariant.copy(alpha = DIM)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier.fillMaxWidth().heightIn(min = 40.dp),
    ) {
        HorizontalDivider(Modifier.weight(1f), color = line)
        if (icon != null) Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(16.dp))
        Text(text, style = MaterialTheme.typography.labelLarge, color = tint, maxLines = 1)
        HorizontalDivider(Modifier.weight(1f), color = line)
    }
}

@Composable
fun CompactOffer(tokens: Int, onCompact: () -> Unit, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = modifier.fillMaxWidth().padding(bottom = 8.dp)) {
        Surface(onClick = onCompact, shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.heightIn(min = 40.dp).padding(start = 14.dp, end = 16.dp),
            ) {
                Icon(MaterialSymbols.Rounded.Compress, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(stringResource(R.string.chat_compact_chip), style = MaterialTheme.typography.labelLarge)
                Text(TokenText.short(tokens), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Surface(onClick = onDismiss, shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.size(40.dp)) {
            Icon(
                MaterialSymbols.Rounded.Close,
                contentDescription = stringResource(R.string.common_close),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(11.dp),
            )
        }
    }
}

private const val DIM = 0.7f
