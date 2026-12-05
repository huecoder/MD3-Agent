package dev.huecoder.md3agent.feature.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.rounded.Add
import com.composables.icons.materialsymbols.rounded.Attach_file
import com.composables.icons.materialsymbols.rounded.Auto_awesome
import com.composables.icons.materialsymbols.rounded.Autorenew
import com.composables.icons.materialsymbols.rounded.Delete
import com.composables.icons.materialsymbols.rounded.Visibility_off
import com.composables.icons.materialsymbols.rounded.Data_usage
import com.composables.icons.materialsymbols.rounded.Eco
import com.composables.icons.materialsymbols.rounded.Numbers
import com.composables.icons.materialsymbols.rounded.Pie_chart
import com.composables.icons.materialsymbols.rounded.Web_asset
import dev.huecoder.md3agent.R
import dev.huecoder.md3agent.data.settings.AttachMenuStyle
import dev.huecoder.md3agent.data.settings.ChatHeaderStyle
import dev.huecoder.md3agent.data.settings.ContextDisplay
import dev.huecoder.md3agent.data.settings.FailoverEntry
import dev.huecoder.md3agent.data.settings.HeaderDecoration
import dev.huecoder.md3agent.feature.models.ModelPickerSheet
import dev.huecoder.md3agent.ui.components.DropdownOption
import dev.huecoder.md3agent.ui.components.SectionHeader
import dev.huecoder.md3agent.ui.components.SettingsScaffold
import dev.huecoder.md3agent.ui.components.appViewModel

@Composable
fun ChatSettingsScreen(onBack: () -> Unit) {
    val viewModel = appViewModel { SettingsViewModel(it.settings) }
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val attachMenus = attachMenuOptions()
    val headerStyles = ChatHeaderStyle.entries.map { DropdownOption(it, stringResource(it.label)) }
    val contextDisplays = ContextDisplay.entries.map { DropdownOption(it, stringResource(it.label)) }
    val decorations = HeaderDecoration.entries.map { DropdownOption(it, stringResource(it.label)) }
    var showFailoverPicker by remember { mutableStateOf(false) }

    SettingsScaffold(stringResource(R.string.settings_chat), onBack) { padding ->
        val current = settings ?: return@SettingsScaffold
        Column(Modifier.settingsPage(padding)) {
            SectionHeader(stringResource(R.string.chat_settings_section_header), topPadding = 8.dp)
            ChatHeaderPreview(current.chat, Modifier.padding(bottom = 12.dp))
            CardGroup {
                card { shape ->
                    MenuCard(
                        icon = MaterialSymbols.Rounded.Web_asset,
                        title = stringResource(R.string.chat_settings_header_style),
                        options = headerStyles,
                        selected = current.chat.header,
                        onSelect = { style -> viewModel.updateChat { it.copy(header = style) } },
                        shape = shape,
                    )
                }
                if (current.chat.header == ChatHeaderStyle.COMPACT) {
                    card { shape ->
                        MenuCard(
                            icon = MaterialSymbols.Rounded.Eco,
                            title = stringResource(R.string.chat_settings_decoration),
                            options = decorations,
                            selected = current.chat.decoration,
                            onSelect = { decoration -> viewModel.updateChat { it.copy(decoration = decoration) } },
                            shape = shape,
                        )
                    }
                }
                card { shape ->
                    MenuCard(
                        icon = MaterialSymbols.Rounded.Pie_chart,
                        title = stringResource(R.string.chat_settings_context_display),
                        options = contextDisplays,
                        selected = current.chat.contextDisplay,
                        onSelect = { display -> viewModel.updateChat { it.copy(contextDisplay = display) } },
                        shape = shape,
                    )
                }
            }

            SectionHeader(stringResource(R.string.chat_settings_section_replies))
            CardGroup {
                card { shape ->
                    SwitchCard(
                        icon = MaterialSymbols.Rounded.Numbers,
                        title = stringResource(R.string.chat_settings_show_tokens),
                        summary = stringResource(R.string.chat_settings_show_tokens_summary),
                        checked = current.chat.showTokenUsage,
                        onCheckedChange = { value -> viewModel.updateChat { it.copy(showTokenUsage = value) } },
                        shape = shape,
                    )
                }
                card { shape ->
                    SwitchCard(
                        icon = MaterialSymbols.Rounded.Data_usage,
                        title = stringResource(R.string.chat_settings_show_context),
                        summary = stringResource(R.string.chat_settings_show_context_summary),
                        checked = current.chat.showContext,
                        onCheckedChange = { value -> viewModel.updateChat { it.copy(showContext = value) } },
                        shape = shape,
                    )
                }
                card { shape ->
                    SwitchCard(
                        icon = MaterialSymbols.Rounded.Auto_awesome,
                        title = stringResource(R.string.chat_settings_auto_title),
                        summary = stringResource(R.string.chat_settings_auto_title_summary),
                        checked = current.chat.autoTitle,
                        onCheckedChange = { value -> viewModel.updateChat { it.copy(autoTitle = value) } },
                        shape = shape,
                    )
                }
                card { shape ->
                    SwitchCard(
                        icon = MaterialSymbols.Rounded.Autorenew,
                        title = stringResource(R.string.chat_settings_auto_retry),
                        summary = stringResource(R.string.chat_settings_auto_retry_summary),
                        checked = current.chat.autoRetry,
                        onCheckedChange = { value -> viewModel.updateChat { it.copy(autoRetry = value) } },
                        shape = shape,
                    )
                }
                card { shape ->
                    SwitchCard(
                        icon = MaterialSymbols.Rounded.Visibility_off,
                        title = stringResource(R.string.chat_settings_block_screenshots),
                        summary = stringResource(R.string.chat_settings_block_screenshots_summary),
                        checked = current.chat.blockIncognitoScreenshots,
                        onCheckedChange = { value -> viewModel.updateChat { it.copy(blockIncognitoScreenshots = value) } },
                        shape = shape,
                    )
                }
            }

            SectionHeader(stringResource(R.string.failover_section))
            CardGroup {
                card { shape ->
                    SwitchCard(
                        icon = MaterialSymbols.Rounded.Autorenew,
                        title = stringResource(R.string.failover_enabled),
                        summary = stringResource(R.string.failover_enabled_summary),
                        checked = current.failover.enabled,
                        onCheckedChange = { value -> viewModel.updateFailover { it.copy(enabled = value) } },
                        shape = shape,
                    )
                }
                if (current.failover.chain.isEmpty()) {
                    card { shape ->
                        SettingCard(
                            icon = MaterialSymbols.Rounded.Autorenew,
                            title = stringResource(R.string.failover_empty),
                            shape = shape,
                        )
                    }
                } else {
                    current.failover.chain.forEach { entry ->
                        card { shape ->
                            SettingCard(
                                icon = MaterialSymbols.Rounded.Autorenew,
                                title = current.provider(entry.providerId)?.name ?: entry.providerId,
                                summary = entry.modelId,
                                shape = shape,
                                trailing = {
                                    IconButton(
                                        onClick = {
                                            viewModel.updateFailover { failover ->
                                                failover.copy(chain = failover.chain - entry)
                                            }
                                        },
                                    ) {
                                        Icon(MaterialSymbols.Rounded.Delete, contentDescription = stringResource(R.string.failover_remove))
                                    }
                                },
                            )
                        }
                    }
                }
                card { shape ->
                    SettingCard(
                        icon = MaterialSymbols.Rounded.Add,
                        title = stringResource(R.string.failover_add),
                        shape = shape,
                        onClick = { showFailoverPicker = true },
                    )
                }
            }

            SectionHeader(stringResource(R.string.chat_settings_section_input))
            CardGroup {
                card { shape ->
                    MenuCard(
                        icon = MaterialSymbols.Rounded.Attach_file,
                        title = stringResource(R.string.chat_settings_attach_menu),
                        options = attachMenus,
                        selected = current.chat.attachMenu,
                        onSelect = { style -> viewModel.updateChat { it.copy(attachMenu = style) } },
                        shape = shape,
                    )
                }
            }

            SectionHeader(stringResource(R.string.chat_settings_section_typing))
            CardGroup { typingCards(current.chat.typing) { style -> viewModel.updateChat { it.copy(typing = style) } } }
        }
        if (showFailoverPicker) {
            ModelPickerSheet(
                model = null,
                agentId = null,
                onSelectModel = { selection ->
                    viewModel.updateFailover { failover ->
                        val entry = FailoverEntry(selection.providerId, selection.modelId)
                        failover.copy(chain = (failover.chain + entry).distinctBy { it.providerId to it.modelId })
                    }
                    showFailoverPicker = false
                },
                onSelectAgent = {},
                onDismiss = { showFailoverPicker = false },
            )
        }
    }
}

@Composable
private fun attachMenuOptions(): List<DropdownOption<AttachMenuStyle>> =
    AttachMenuStyle.entries.map { DropdownOption(it, stringResource(it.label)) }

@get:StringRes
private val AttachMenuStyle.label: Int
    get() = when (this) {
        AttachMenuStyle.COMPACT -> R.string.chat_attach_menu_compact
        AttachMenuStyle.PANEL -> R.string.chat_attach_menu_panel
    }

@get:StringRes
private val ChatHeaderStyle.label: Int
    get() = when (this) {
        ChatHeaderStyle.COMPACT -> R.string.chat_header_compact
        ChatHeaderStyle.CLASSIC -> R.string.chat_header_classic
    }

@get:StringRes
private val HeaderDecoration.label: Int
    get() = when (this) {
        HeaderDecoration.OFF -> R.string.chat_decoration_off
        HeaderDecoration.AUTO -> R.string.chat_decoration_auto
        HeaderDecoration.SNOW -> R.string.chat_decoration_snow
        HeaderDecoration.LEAVES -> R.string.chat_decoration_leaves
        HeaderDecoration.PETALS -> R.string.chat_decoration_petals
    }

@get:StringRes
private val ContextDisplay.label: Int
    get() = when (this) {
        ContextDisplay.NUMBERS -> R.string.chat_context_display_numbers
        ContextDisplay.RING -> R.string.chat_context_display_ring
        ContextDisplay.MENU -> R.string.chat_context_display_menu
    }
