package dev.huecoder.md3agent.feature.chat

import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.huecoder.md3agent.App
import dev.huecoder.md3agent.skills.Skill

object SlashCommands {
    private const val PREFIX = "/"
    private const val MAX_SUGGESTIONS = 4

    fun matches(text: String, skills: List<Skill>): List<Skill> {
        if (!text.startsWith(PREFIX) || text.any(Char::isWhitespace)) return emptyList()
        val typed = text.drop(1).lowercase()
        return skills.filter { it.name.startsWith(typed) }.take(MAX_SUGGESTIONS)
    }

    fun insertion(skill: Skill): String = "$PREFIX${skill.name} "
}

@Composable
fun rememberSlashSkills(): List<Skill> {
    val container = (LocalContext.current.applicationContext as App).container
    val skills by container.skills.skills.collectAsStateWithLifecycle()
    return skills.filter(Skill::enabled)
}

@Composable
internal fun SlashSuggestions(matches: List<Skill>, onPick: (Skill) -> Unit, modifier: Modifier = Modifier) {
    Surface(shape = PanelShape, color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = modifier.fillMaxWidth()) {
        Column(Modifier.padding(vertical = PANEL_VERTICAL_INSET)) {
            matches.forEach { skill ->
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = ROW_OUTER_INSET)
                        .clip(MaterialTheme.shapes.large)
                        .clickable { onPick(skill) }
                        .padding(horizontal = ROW_HORIZONTAL_INSET, vertical = ROW_VERTICAL_INSET),
                ) {
                    Text("/${skill.name}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                    Text(
                        skill.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

internal class AboveAnchorPositioner(private val gap: Int) : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset =
        IntOffset(anchorBounds.left, (anchorBounds.top - popupContentSize.height - gap).coerceAtLeast(0))
}

private val PanelShape = RoundedCornerShape(28.dp)
private val PANEL_VERTICAL_INSET = 8.dp
private val ROW_OUTER_INSET = 8.dp
private val ROW_HORIZONTAL_INSET = 12.dp
private val ROW_VERTICAL_INSET = 10.dp
