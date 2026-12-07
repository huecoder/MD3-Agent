package dev.huecoder.md3agent.feature.settings

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.rounded.Badge
import dev.huecoder.md3agent.R
import dev.huecoder.md3agent.data.settings.HeaderEntry
import dev.huecoder.md3agent.ui.components.FormField

internal class UserAgentPreset(val name: String, val value: String)

internal val USER_AGENT_PRESETS = listOf(
    UserAgentPreset("opencode", "opencode/latest/1.19.6/cli"),
    UserAgentPreset("Kilo Code", "kilo/latest/7.8.40/cli"),
    UserAgentPreset("Codex", "codex_cli_rs/0.174.0 (Ubuntu 24.4.0; x86_64) xterm-256color"),
    UserAgentPreset("Claude Code", "claude-cli/2.1.337 (external, cli)"),
    UserAgentPreset("Cline", "Cline/3.0.76"),
    UserAgentPreset("Roo Code", "RooCode/3.54.0"),
    UserAgentPreset("Continue", "Continue-CLI/1.5.47"),
)

private const val USER_AGENT_HEADER = "User-Agent"

private fun HeaderEntry.isUserAgent() = name.trim().equals(USER_AGENT_HEADER, ignoreCase = true)

internal fun List<HeaderEntry>.userAgent(): String? = firstOrNull { it.isUserAgent() }?.value?.takeIf { it.isNotBlank() }

internal fun List<HeaderEntry>.withoutUserAgent(): List<HeaderEntry> = filterNot { it.isUserAgent() }

internal fun List<HeaderEntry>.withUserAgent(value: String?): List<HeaderEntry> =
    if (value.isNullOrBlank()) withoutUserAgent() else listOf(HeaderEntry(USER_AGENT_HEADER, value)) + withoutUserAgent()

internal fun CardGroupScope.userAgentCard(value: String?, onChange: (String?) -> Unit) {
    card("user-agent") { shape -> UserAgentCard(value, onChange, shape) }
}

@Composable
private fun UserAgentCard(value: String?, onChange: (String?) -> Unit, shape: Shape) {
    var custom by rememberSaveable { mutableStateOf(value != null && USER_AGENT_PRESETS.none { it.value == value }) }
    val preset = USER_AGENT_PRESETS.firstOrNull { it.value == value }
    SettingCard(
        icon = MaterialSymbols.Rounded.Badge,
        title = stringResource(R.string.provider_user_agent),
        summary = when {
            value == null -> stringResource(R.string.provider_user_agent_default)
            custom -> value
            else -> preset?.name
        },
        summaryMaxLines = 2,
        shape = shape,
        indentBelow = false,
        below = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    stringResource(R.string.provider_user_agent_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = !custom && value == null,
                        onClick = {
                            custom = false
                            onChange(null)
                        },
                        label = { Text(stringResource(R.string.provider_user_agent_default)) },
                    )
                    USER_AGENT_PRESETS.forEach { option ->
                        FilterChip(
                            selected = !custom && value == option.value,
                            onClick = {
                                custom = false
                                onChange(option.value)
                            },
                            label = { Text(option.name) },
                        )
                    }
                    FilterChip(
                        selected = custom,
                        onClick = { custom = true },
                        label = { Text(stringResource(R.string.provider_user_agent_custom)) },
                    )
                }
                if (custom) {
                    FormField(
                        value = value.orEmpty(),
                        onValueChange = { text -> onChange(text.filter { it in ' '..'~' }.ifBlank { null }) },
                        label = stringResource(R.string.provider_user_agent_custom_label),
                        placeholder = "MyClient/1.0",
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else if (value != null) {
                    Text(value, style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
    )
}
