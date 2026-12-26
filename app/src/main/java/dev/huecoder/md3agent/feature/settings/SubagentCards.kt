package dev.huecoder.md3agent.feature.settings

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.rounded.Close
import com.composables.icons.materialsymbols.rounded.Neurology
import com.composables.icons.materialsymbols.rounded.Smart_toy
import dev.huecoder.md3agent.R
import dev.huecoder.md3agent.data.settings.SubagentCalls
import dev.huecoder.md3agent.data.settings.SubagentSettings

internal fun CardGroupScope.subagentCards(subagents: SubagentSettings, onPickModel: () -> Unit, onChange: (SubagentSettings) -> Unit) {
    card("subagent-calls") { shape ->
        SettingCard(
            icon = MaterialSymbols.Rounded.Smart_toy,
            title = stringResource(R.string.subagents_calls_title),
            shape = shape,
            indentBelow = false,
            below = { ChoicePill(CALL_CHOICES, subagents.calls, { onChange(subagents.copy(calls = it)) }, Modifier.fillMaxWidth(), fillWidth = true, height = CHOICE_HEIGHT) },
        )
    }
    card("subagent-model") { shape ->
        SettingCard(
            icon = MaterialSymbols.Rounded.Neurology,
            title = stringResource(R.string.subagents_model_title),
            summary = subagents.model?.modelId?.substringAfterLast('/') ?: stringResource(R.string.subagents_model_chat),
            shape = shape,
            onClick = onPickModel,
            trailing = subagents.model?.let {
                {
                    IconButton(onClick = { onChange(subagents.copy(model = null)) }) {
                        Icon(MaterialSymbols.Rounded.Close, contentDescription = stringResource(R.string.subagents_model_reset))
                    }
                }
            },
        )
    }
}

private val CALL_CHOICES = listOf(
    Choice(SubagentCalls.ON_REQUEST, R.string.subagents_calls_request),
    Choice(SubagentCalls.PROACTIVE, R.string.subagents_calls_auto),
)
