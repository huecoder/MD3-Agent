package dev.huecoder.md3agent.feature.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.triStateToggleable
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TriStateCheckbox
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.rounded.Checklist
import dev.huecoder.md3agent.R
import dev.huecoder.md3agent.mcp.McpTool
import dev.huecoder.md3agent.tools.Tool
import dev.huecoder.md3agent.ui.components.FoldableHeader
import dev.huecoder.md3agent.ui.components.ToolCatalog
import dev.huecoder.md3agent.ui.components.ToolCategory
import dev.huecoder.md3agent.ui.components.rememberSectionFolds
import dev.huecoder.md3agent.ui.text.asString
import dev.huecoder.md3agent.ui.theme.LayoutMotion

@Composable
internal fun ToolChecklist(tools: List<Tool>, isAllowed: (Tool) -> Boolean, onChange: (List<Tool>, Boolean) -> Unit) {
    val folds = rememberSectionFolds()
    val groups = tools.groupBy { tool -> (tool as? McpTool)?.serverName to ToolCatalog.of(tool).category }
        .entries.sortedWith(compareBy({ it.key.second.ordinal }, { it.key.first }))
    Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
        groups.forEach { (key, members) ->
            val (server, category) = key
            val foldKey = server?.let { "$MCP_FOLD$it" } ?: category.name
            val allowed = members.count(isAllowed)
            val state = when (allowed) {
                0 -> ToggleableState.Off
                members.size -> ToggleableState.On
                else -> ToggleableState.Indeterminate
            }
            FoldableHeader(
                title = server ?: stringResource(category.title),
                expanded = folds.isOpen(foldKey),
                onToggle = { folds.toggle(foldKey) },
                summary = stringResource(R.string.tools_category_enabled, allowed, members.size),
            )
            AnimatedVisibility(
                visible = folds.isOpen(foldKey),
                enter = expandVertically(LayoutMotion.settle()) + fadeIn(),
                exit = shrinkVertically(LayoutMotion.settle()) + fadeOut(),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                    CheckRow(MaterialSymbols.Rounded.Checklist, stringResource(R.string.subagents_tools_whole), state, 0, members.size + 1) { onChange(members, state != ToggleableState.On) }
                    members.forEachIndexed { index, tool ->
                        val info = ToolCatalog.of(tool)
                        val title = if (tool is McpTool && category == ToolCategory.MCP) tool.displayName else info.title.asString()
                        CheckRow(info.icon, title, ToggleableState(isAllowed(tool)), index + 1, members.size + 1) { onChange(listOf(tool), !isAllowed(tool)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun CheckRow(icon: ImageVector, title: String, state: ToggleableState, index: Int, count: Int, onClick: () -> Unit) {
    Surface(shape = segmentShape(index, count), color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier
                .triStateToggleable(state, role = Role.Checkbox, onClick = onClick)
                .heightIn(min = 56.dp)
                .padding(horizontal = 16.dp),
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            TriStateCheckbox(state, onClick = null)
        }
    }
}

private const val MCP_FOLD = "mcp:"
