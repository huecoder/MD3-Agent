package dev.huecoder.md3agent.feature.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.rounded.Add
import com.composables.icons.materialsymbols.rounded.Build
import com.composables.icons.materialsymbols.rounded.Chat_bubble
import com.composables.icons.materialsymbols.rounded.Checklist
import com.composables.icons.materialsymbols.rounded.Close
import com.composables.icons.materialsymbols.rounded.Menu_book
import com.composables.icons.materialsymbols.rounded.Neurology
import com.composables.icons.materialsymbols.rounded.Notifications_active
import com.composables.icons.materialsymbols.rounded.Phone_android
import com.composables.icons.materialsymbols.rounded.Smart_toy
import com.composables.icons.materialsymbols.rounded.Touch_app
import com.composables.icons.materialsymbols.rounded.Tune
import com.composables.icons.materialsymbols.rounded.Visibility
import com.composables.icons.materialsymbols.rounded.Workspaces
import dev.huecoder.md3agent.App
import dev.huecoder.md3agent.R
import dev.huecoder.md3agent.data.settings.SubagentCalls
import dev.huecoder.md3agent.data.settings.SubagentContext
import dev.huecoder.md3agent.data.settings.SubagentSettings
import dev.huecoder.md3agent.data.settings.SubagentType
import dev.huecoder.md3agent.data.settings.ToolListMode
import dev.huecoder.md3agent.data.settings.ToolSettings
import dev.huecoder.md3agent.feature.models.ModelPickerSheet
import dev.huecoder.md3agent.subagents.SubagentRole
import dev.huecoder.md3agent.ui.components.SectionHeader
import dev.huecoder.md3agent.ui.components.SettingsScaffold
import dev.huecoder.md3agent.ui.components.appViewModel
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
fun SubagentSettingsScreen(onBack: () -> Unit, onEditType: (typeId: String?) -> Unit, onOpenPhoneUse: () -> Unit) {
    val viewModel = appViewModel { SettingsViewModel(it.settings) }
    val repository = (LocalContext.current.applicationContext as App).container.settings
    val scope = rememberCoroutineScope()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    var pickingModel by rememberSaveable { mutableStateOf(false) }
    val edit: ((SubagentSettings) -> SubagentSettings) -> Unit = { change ->
        scope.launch { repository.updateTools { it.copy(subagents = change(it.subagents)) } }
    }

    SettingsScaffold(stringResource(R.string.subagents_title), onBack) { padding ->
        val tools = settings?.tools ?: return@SettingsScaffold
        val current = tools.subagents
        Column(Modifier.settingsPage(padding)) {
            CardGroup(Modifier.padding(top = 8.dp)) {
                card { shape ->
                    SwitchCard(
                        icon = MaterialSymbols.Rounded.Smart_toy,
                        title = stringResource(R.string.subagents_title),
                        summary = stringResource(R.string.subagents_enabled_summary),
                        checked = current.enabled,
                        onCheckedChange = { on -> edit { it.copy(enabled = on) } },
                        shape = shape,
                    )
                }
            }
            AnimatedVisibility(current.enabled) {
                Column {
                    WorkCards(tools, edit, onPickModel = { pickingModel = true }, onOpenPhoneUse = onOpenPhoneUse)
                    TypeCards(tools, onEditType)
                }
            }
        }
        if (pickingModel) {
            ModelPickerSheet(
                model = current.model,
                agentId = null,
                onSelectModel = { model -> edit { it.copy(model = model) } },
                onSelectAgent = null,
                onDismiss = { pickingModel = false },
            )
        }
    }
}

@Composable
private fun WorkCards(tools: ToolSettings, edit: ((SubagentSettings) -> SubagentSettings) -> Unit, onPickModel: () -> Unit, onOpenPhoneUse: () -> Unit) {
    val current = tools.subagents
    SectionHeader(stringResource(R.string.subagents_section_work))
    CardGroup {
        card("calls") { shape ->
            FormCard(MaterialSymbols.Rounded.Notifications_active, stringResource(R.string.subagents_calls_title), shape) {
                ChoicePill(CALL_CHOICES, current.calls, { calls -> edit { it.copy(calls = calls) } }, Modifier.fillMaxWidth(), fillWidth = true, height = CHOICE_HEIGHT)
            }
        }
        card("context") { shape ->
            FormCard(MaterialSymbols.Rounded.Chat_bubble, stringResource(R.string.subagents_context_title), shape) {
                ChoicePill(CONTEXT_CHOICES, current.context, { context -> edit { it.copy(context = context) } }, Modifier.fillMaxWidth(), fillWidth = true, height = CHOICE_HEIGHT)
            }
        }
        card("model") { shape ->
            SubagentModelCard(current.model?.modelId, stringResource(R.string.subagents_model_chat), shape, onPickModel, onReset = { edit { it.copy(model = null) } })
        }
        card("screens") { shape ->
            PickerCard(
                icon = MaterialSymbols.Rounded.Phone_android,
                title = stringResource(R.string.subagents_own_screens),
                value = stringResource(if (tools.phoneUse.hasBackground) R.string.subagents_own_screens_on else R.string.subagents_own_screens_off),
                shape = shape,
                onClick = onOpenPhoneUse,
            )
        }
    }
    SectionHeader(stringResource(R.string.subagents_section_limits))
    CardGroup {
        card("at-once") { shape ->
            CountCard(MaterialSymbols.Rounded.Workspaces, stringResource(R.string.subagents_at_once), current.atOnce, 1..SubagentSettings.MAX_AT_ONCE, 1, shape) { count ->
                edit { it.copy(atOnce = count) }
            }
        }
        card("steps") { shape ->
            CountCard(MaterialSymbols.Rounded.Checklist, stringResource(R.string.subagents_steps), current.steps, SubagentSettings.MIN_STEPS..SubagentSettings.MAX_STEPS, STEP_STRIDE, shape) { count ->
                edit { it.copy(steps = count) }
            }
        }
        card("minutes") { shape ->
            CountCard(MaterialSymbols.Rounded.Tune, stringResource(R.string.subagents_minutes), current.minutes, SubagentSettings.MIN_MINUTES..SubagentSettings.MAX_MINUTES, MINUTE_STRIDE, shape) { count ->
                edit { it.copy(minutes = count) }
            }
        }
    }
}

@Composable
private fun TypeCards(tools: ToolSettings, onEditType: (String?) -> Unit) {
    SectionHeader(stringResource(R.string.subagents_section_types))
    CardGroup {
        SubagentRole.entries.filter { it != SubagentRole.OPERATOR || tools.phoneUse.hasBackground }.forEach { role ->
            card(role.key) { shape ->
                SettingCard(icon = role.icon, title = stringResource(role.label), summary = stringResource(role.toolsLabel), summaryMaxLines = 1, shape = shape)
            }
        }
        tools.subagents.types.forEach { type ->
            card(type.id) { shape ->
                PickerCard(
                    icon = MaterialSymbols.Rounded.Build,
                    title = type.name,
                    value = typeSummary(type),
                    shape = shape,
                    onClick = { onEditType(type.id) },
                )
            }
        }
        card("add") { shape ->
            SettingCard(icon = MaterialSymbols.Rounded.Add, title = stringResource(R.string.subagents_type_add), shape = shape, onClick = { onEditType(null) })
        }
    }
}

@Composable
private fun typeSummary(type: SubagentType): String = when {
    type.filter.mode == ToolListMode.ONLY -> stringResource(R.string.subagents_type_only, type.filter.tools.size)
    type.filter.tools.isEmpty() -> stringResource(R.string.subagents_tools_all)
    else -> stringResource(R.string.subagents_type_except, type.filter.tools.size)
}

@Composable
internal fun SubagentModelCard(modelId: String?, fallback: String, shape: androidx.compose.ui.graphics.Shape, onPick: () -> Unit, onReset: () -> Unit) {
    SettingCard(
        icon = MaterialSymbols.Rounded.Neurology,
        title = stringResource(R.string.subagents_model_title),
        summary = modelId?.substringAfterLast('/') ?: fallback,
        shape = shape,
        onClick = onPick,
        trailing = modelId?.let {
            { IconButton(onClick = onReset) { Icon(MaterialSymbols.Rounded.Close, contentDescription = stringResource(R.string.subagents_model_reset)) } }
        },
    )
}

@Composable
private fun CountCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    value: Int,
    range: IntRange,
    stride: Int,
    shape: androidx.compose.ui.graphics.Shape,
    onChange: (Int) -> Unit,
) {
    fun rounded(raw: Float): Int = (((raw - range.first) / stride).roundToInt() * stride + range.first).coerceIn(range)
    SliderCard(
        icon = icon,
        title = title,
        value = value.toFloat(),
        range = range.first.toFloat()..range.last.toFloat(),
        valueLabel = { "${rounded(it)}" },
        onCommit = { onChange(rounded(it)) },
        shape = shape,
        steps = (range.last - range.first) / stride - 1,
    )
}

private val SubagentRole.icon
    get() = when (this) {
        SubagentRole.GENERAL -> MaterialSymbols.Rounded.Smart_toy
        SubagentRole.RESEARCHER -> MaterialSymbols.Rounded.Menu_book
        SubagentRole.REVIEWER -> MaterialSymbols.Rounded.Visibility
        SubagentRole.OPERATOR -> MaterialSymbols.Rounded.Touch_app
    }

private val SubagentRole.label: Int
    get() = when (this) {
        SubagentRole.GENERAL -> R.string.subagents_role_general
        SubagentRole.RESEARCHER -> R.string.subagents_role_researcher
        SubagentRole.REVIEWER -> R.string.subagents_role_reviewer
        SubagentRole.OPERATOR -> R.string.subagents_role_operator
    }

private val SubagentRole.toolsLabel: Int
    get() = when (this) {
        SubagentRole.OPERATOR -> R.string.subagents_tools_operator
        else -> if (readOnly) R.string.subagents_tools_reading else R.string.subagents_tools_all
    }

private val CALL_CHOICES = listOf(
    Choice(SubagentCalls.ON_REQUEST, R.string.subagents_calls_request),
    Choice(SubagentCalls.PROACTIVE, R.string.subagents_calls_auto),
)
private val CONTEXT_CHOICES = listOf(
    Choice(SubagentContext.TASK, R.string.subagents_context_task),
    Choice(SubagentContext.CHAT, R.string.subagents_context_chat),
)
private const val STEP_STRIDE = 10
private const val MINUTE_STRIDE = 5
