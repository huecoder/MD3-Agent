package dev.huecoder.md3agent.feature.chat

import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.rounded.Chevron_right
import com.composables.icons.materialsymbols.rounded.Description
import dev.huecoder.md3agent.R
import dev.huecoder.md3agent.data.changes.ReplyChanges

@Composable
fun ChangesChip(changes: ReplyChanges, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(MaterialSymbols.Rounded.Description, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
            Text(
                stringResource(R.string.changes_chip, changes.files.size),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            if (changes.rolledBack) {
                Text(stringResource(R.string.changes_undone), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                DiffStat(changes.added, changes.removed)
            }
            Icon(MaterialSymbols.Rounded.Chevron_right, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
fun ChangesCorner(changes: ReplyChanges, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.clip(MaterialTheme.shapes.small).clickable(onClick = onClick).padding(horizontal = 6.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (changes.rolledBack) {
            Text(stringResource(R.string.changes_undone), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            DiffStat(changes.added, changes.removed)
        }
        Icon(MaterialSymbols.Rounded.Chevron_right, contentDescription = stringResource(R.string.changes_title), tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
    }
}

@Composable
fun DiffStat(added: Int, removed: Int, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("+$added", style = MaterialTheme.typography.labelLarge, fontFamily = FontFamily.Monospace, color = DiffColors.added())
        Text("−$removed", style = MaterialTheme.typography.labelLarge, fontFamily = FontFamily.Monospace, color = DiffColors.removed())
    }
}

object DiffColors {
    @Composable
    private fun dark() = MaterialTheme.colorScheme.surface.luminance() < 0.5f

    @Composable
    fun added(): Color = if (dark()) Color(0xFF56D364) else Color(0xFF1A7F37)

    @Composable
    fun removed(): Color = if (dark()) Color(0xFFFF7B72) else Color(0xFFCF222E)

    @Composable
    fun addedBackground(): Color = added().copy(alpha = 0.16f)

    @Composable
    fun removedBackground(): Color = removed().copy(alpha = 0.16f)
}
