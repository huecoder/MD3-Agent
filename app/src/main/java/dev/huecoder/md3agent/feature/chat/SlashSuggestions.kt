package dev.huecoder.md3agent.feature.chat

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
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
    Column(modifier.fillMaxWidth()) {
        matches.forEach { skill ->
            Column(Modifier.fillMaxWidth().clickable { onPick(skill) }.padding(horizontal = 16.dp, vertical = 8.dp)) {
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
