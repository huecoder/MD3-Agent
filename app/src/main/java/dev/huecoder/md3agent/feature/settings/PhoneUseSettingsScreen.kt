package dev.huecoder.md3agent.feature.settings

import androidx.annotation.StringRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.rounded.Auto_awesome
import com.composables.icons.materialsymbols.rounded.Chat_bubble
import com.composables.icons.materialsymbols.rounded.Layers
import com.composables.icons.materialsymbols.rounded.Notifications_active
import com.composables.icons.materialsymbols.rounded.Pan_tool
import com.composables.icons.materialsymbols.rounded.Phone_android
import com.composables.icons.materialsymbols.rounded.Play_arrow
import com.composables.icons.materialsymbols.rounded.Terminal
import com.composables.icons.materialsymbols.rounded.Touch_app
import com.composables.icons.materialsymbols.rounded.Tune
import com.composables.icons.materialsymbols.rounded.Visibility
import com.composables.icons.materialsymbols.rounded.Visibility_off
import com.composables.icons.materialsymbols.rounded.Volume_up
import com.composables.icons.materialsymbols.rounded.Web_asset
import dev.huecoder.md3agent.App
import dev.huecoder.md3agent.R
import dev.huecoder.md3agent.data.settings.AgentPlacement
import dev.huecoder.md3agent.data.settings.CursorShape
import dev.huecoder.md3agent.data.settings.PhonePower
import dev.huecoder.md3agent.data.settings.PhoneUseSettings
import dev.huecoder.md3agent.data.settings.SettingsRepository
import dev.huecoder.md3agent.data.settings.TapSound
import dev.huecoder.md3agent.data.settings.TouchGuard
import dev.huecoder.md3agent.feature.phoneuse.CursorGlyph
import dev.huecoder.md3agent.feature.phoneuse.CursorMotion
import dev.huecoder.md3agent.feature.phoneuse.drawCursor
import dev.huecoder.md3agent.feature.phoneuse.drawRipple
import dev.huecoder.md3agent.ui.avatar.LocalAgentLook
import dev.huecoder.md3agent.ui.components.DropdownOption
import dev.huecoder.md3agent.ui.components.SaveAction
import dev.huecoder.md3agent.ui.components.SectionHeader
import dev.huecoder.md3agent.ui.components.SettingsScaffold
import dev.huecoder.md3agent.ui.components.appViewModel
import dev.huecoder.md3agent.ui.components.boldColors
import dev.huecoder.md3agent.ui.components.groupedListColors
import dev.huecoder.md3agent.ui.components.parentViewModel
import dev.huecoder.md3agent.ui.haptics.rememberHaptics
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private enum class PhoneUsePage(@StringRes val title: Int, val icon: ImageVector) {
    CURSOR(R.string.phone_use_section_cursor, MaterialSymbols.Rounded.Pan_tool),
    PANEL(R.string.phone_use_section_panel, MaterialSymbols.Rounded.Chat_bubble),
    SOUND(R.string.phone_use_section_sound, MaterialSymbols.Rounded.Volume_up),
}

private const val PHONE_USE_VM_KEY = "phone-use-settings"

internal class PhoneUseViewModel(private val settings: SettingsRepository, private val probe: PowerProbe) : ViewModel() {
    private val powerCheck = MutableStateFlow<PowerCheck?>(null)
    val power = powerCheck.asStateFlow()
    private val draft = FormDraft<PhoneUseSettings>(viewModelScope)
    val value = draft.value
    val isDirty = draft.isDirty

    init {
        viewModelScope.launch { draft.load(settings.current().tools.phoneUse) }
    }

    fun edit(change: (PhoneUseSettings) -> PhoneUseSettings) = draft.edit(change)

    fun choosePower(power: PhonePower) {
        edit { it.copy(power = power) }
        powerCheck.value = PowerCheck.Running.takeIf { power != PhonePower.OFF }
        viewModelScope.launch {
            val outcome = probe.check(power)
            if (draft.current?.power == power) powerCheck.value = outcome
        }
    }

    fun save(onDone: () -> Unit) {
        val current = draft.current ?: return
        viewModelScope.launch {
            settings.updateTools { it.copy(phoneUse = current) }
            draft.markSaved()
            onDone()
        }
    }
}

@Composable
fun PhoneUseSettingsScreen(onBack: () -> Unit, onOpenPage: (String) -> Unit) {
    val viewModel = appViewModel(key = PHONE_USE_VM_KEY) { PhoneUseViewModel(it.settings, PowerProbe(it.phoneServer, it.shellAccess.shizuku)) }
    val value by viewModel.value.collectAsStateWithLifecycle()
    val isDirty by viewModel.isDirty.collectAsStateWithLifecycle()
    val power by viewModel.power.collectAsStateWithLifecycle()
    val save = value?.let { SaveAction(isDirty, canSave = true) { viewModel.save(onBack) } }

    SettingsScaffold(stringResource(R.string.settings_phone_use), onBack, save = save?.takeIf { it.isDirty }) { padding ->
        val current = value ?: return@SettingsScaffold
        Column(Modifier.settingsPage(padding)) {
            PhonePowerCards(current, power, viewModel::choosePower, Modifier.padding(top = 8.dp))

            CardGroup(Modifier.padding(top = 24.dp)) {
                card { shape ->
                    SwitchCard(
                        icon = MaterialSymbols.Rounded.Layers,
                        title = stringResource(R.string.phone_use_overlay),
                        summary = stringResource(R.string.phone_use_overlay_summary),
                        checked = current.overlay,
                        onCheckedChange = { value -> viewModel.edit { it.copy(overlay = value) } },
                        shape = shape,
                    )
                }
                card { shape ->
                    SwitchCard(
                        icon = MaterialSymbols.Rounded.Auto_awesome,
                        title = stringResource(R.string.phone_use_start_glow),
                        summary = stringResource(R.string.phone_use_start_glow_summary),
                        checked = current.startGlow,
                        onCheckedChange = { value -> viewModel.edit { it.copy(startGlow = value) } },
                        shape = shape,
                    )
                }
                card { shape ->
                    SwitchCard(
                        icon = MaterialSymbols.Rounded.Notifications_active,
                        title = stringResource(R.string.phone_use_help_sound),
                        summary = stringResource(R.string.phone_use_help_sound_summary),
                        checked = current.helpSound,
                        onCheckedChange = { value -> viewModel.edit { it.copy(helpSound = value) } },
                        shape = shape,
                    )
                }
                card { shape ->
                    SwitchCard(
                        icon = MaterialSymbols.Rounded.Terminal,
                        title = stringResource(R.string.phone_use_python),
                        summary = stringResource(R.string.phone_use_python_summary),
                        checked = current.pythonControl,
                        onCheckedChange = { value -> viewModel.edit { it.copy(pythonControl = value) } },
                        shape = shape,
                    )
                }
            }

            SectionHeader(stringResource(R.string.phone_use_section_screen))
            CardGroup {
                card { shape ->
                    FormCard(
                        icon = MaterialSymbols.Rounded.Touch_app,
                        title = stringResource(R.string.phone_use_guard),
                        summary = stringResource(if (current.touchGuard == TouchGuard.BLOCK) R.string.phone_use_guard_block_hint else R.string.phone_use_guard_observe_hint),
                        shape = shape,
                    ) {
                        SegmentedChoices(GUARD_CHOICES, current.touchGuard, onSelect = { value -> viewModel.edit { it.copy(touchGuard = value) } })
                    }
                }
                card { shape ->
                    SwitchCard(
                        icon = MaterialSymbols.Rounded.Visibility,
                        title = stringResource(R.string.phone_use_keep_awake),
                        summary = stringResource(R.string.phone_use_keep_awake_summary),
                        checked = current.keepAwake,
                        onCheckedChange = { value -> viewModel.edit { it.copy(keepAwake = value) } },
                        shape = shape,
                    )
                }
                card { shape ->
                    SwitchCard(
                        icon = MaterialSymbols.Rounded.Visibility_off,
                        title = stringResource(R.string.phone_use_dim),
                        summary = stringResource(R.string.phone_use_dim_summary),
                        checked = current.dimScreen,
                        onCheckedChange = { value -> viewModel.edit { it.copy(dimScreen = value) } },
                        shape = shape,
                    )
                }
            }

            CardGroup(Modifier.padding(top = 24.dp)) {
                PhoneUsePage.entries.forEach { page ->
                    card { shape ->
                        PickerCard(
                            icon = page.icon,
                            title = stringResource(page.title),
                            value = pageSummary(page, current),
                            shape = shape,
                            onClick = { onOpenPage(page.name) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun pageSummary(page: PhoneUsePage, settings: PhoneUseSettings): String = when (page) {
    PhoneUsePage.CURSOR -> "${stringResource(settings.cursorShape.title)}, ${stringResource(R.string.phone_use_percent, percentOf(settings.cursorSize))}"
    PhoneUsePage.PANEL -> stringResource(R.string.phone_use_percent, percentOf(settings.panelOpacity))
    PhoneUsePage.SOUND -> stringResource(settings.tapSound.title)
}

@Composable
fun PhoneUsePageScreen(page: String, owner: ViewModelStoreOwner, onBack: () -> Unit, onDone: () -> Unit) {
    val phonePage = remember(page) { PhoneUsePage.valueOf(page) }
    val viewModel = parentViewModel(owner, PHONE_USE_VM_KEY) { PhoneUseViewModel(it.settings, PowerProbe(it.phoneServer, it.shellAccess.shizuku)) }
    val value by viewModel.value.collectAsStateWithLifecycle()
    val isDirty by viewModel.isDirty.collectAsStateWithLifecycle()
    val save = value?.let { SaveAction(isDirty, canSave = true) { viewModel.save(onDone) } }

    SettingsScaffold(stringResource(phonePage.title), onBack, save = save?.takeIf { it.isDirty }, guardLeave = false) { padding ->
        val current = value ?: return@SettingsScaffold
        Column(Modifier.settingsPage(padding)) {
            when (phonePage) {
                PhoneUsePage.CURSOR -> CursorPage(current, viewModel::edit)
                PhoneUsePage.PANEL -> PanelPage(current, viewModel::edit)
                PhoneUsePage.SOUND -> SoundPage(current, viewModel::edit)
            }
        }
    }
}

@Composable
private fun CursorPage(current: PhoneUseSettings, edit: ((PhoneUseSettings) -> PhoneUseSettings) -> Unit) {
    val placements = PLACEMENT_CHOICES.map { DropdownOption(it.value, stringResource(it.label)) }
    CardGroup(Modifier.padding(top = 8.dp)) {
        card { shape ->
            PercentSliderCard(
                icon = MaterialSymbols.Rounded.Tune,
                title = R.string.phone_use_cursor_size,
                value = current.cursorSize,
                range = PhoneUseSettings.MIN_CURSOR_SIZE..PhoneUseSettings.MAX_CURSOR_SIZE,
                shape = shape,
                onChange = { value -> edit { it.copy(cursorSize = value) } },
            )
        }
        card { shape ->
            FieldsCard(shape) {
                CursorShapePicker(
                    selected = current.cursorShape,
                    sizeScale = current.cursorSize,
                    sound = current.tapSound,
                    volume = current.soundVolume,
                    onSelect = { value -> edit { it.copy(cursorShape = value) } },
                )
            }
        }
        card { shape ->
            MenuCard(
                icon = MaterialSymbols.Rounded.Phone_android,
                title = stringResource(R.string.phone_use_agent_placement),
                options = placements,
                selected = current.agentPlacement,
                onSelect = { value -> edit { it.copy(agentPlacement = value) } },
                shape = shape,
            )
        }
        card { shape ->
            SwitchCard(
                icon = MaterialSymbols.Rounded.Chat_bubble,
                title = stringResource(R.string.phone_use_caption),
                summary = stringResource(R.string.phone_use_caption_summary),
                checked = current.cursorCaption,
                onCheckedChange = { value -> edit { it.copy(cursorCaption = value) } },
                shape = shape,
            )
        }
        card { shape ->
            SwitchCard(
                icon = MaterialSymbols.Rounded.Auto_awesome,
                title = stringResource(R.string.phone_use_trail),
                summary = stringResource(R.string.phone_use_trail_summary),
                checked = current.cursorTrail,
                onCheckedChange = { value -> edit { it.copy(cursorTrail = value) } },
                shape = shape,
            )
        }
    }
}

@Composable
private fun PanelPage(current: PhoneUseSettings, edit: ((PhoneUseSettings) -> PhoneUseSettings) -> Unit) {
    CardGroup(Modifier.padding(top = 8.dp)) {
        card { shape ->
            PercentSliderCard(
                icon = MaterialSymbols.Rounded.Visibility,
                title = R.string.phone_use_panel_opacity,
                value = current.panelOpacity,
                range = PhoneUseSettings.MIN_PANEL_OPACITY..1f,
                shape = shape,
                onChange = { value -> edit { it.copy(panelOpacity = value) } },
            )
        }
        card { shape ->
            PercentSliderCard(
                icon = MaterialSymbols.Rounded.Web_asset,
                title = R.string.phone_use_panel_width,
                value = current.panelWidth,
                range = PhoneUseSettings.MIN_PANEL_WIDTH..1f,
                shape = shape,
                onChange = { value -> edit { it.copy(panelWidth = value) } },
            )
        }
        card { shape ->
            PercentSliderCard(
                icon = MaterialSymbols.Rounded.Phone_android,
                title = R.string.phone_use_panel_height,
                value = current.panelHeight,
                range = PhoneUseSettings.MIN_PANEL_HEIGHT..PhoneUseSettings.MAX_PANEL_HEIGHT,
                shape = shape,
                onChange = { value -> edit { it.copy(panelHeight = value) } },
            )
        }
    }
}

@Composable
private fun SoundPage(current: PhoneUseSettings, edit: ((PhoneUseSettings) -> PhoneUseSettings) -> Unit) {
    val container = (LocalContext.current.applicationContext as App).container
    val sounds = TapSound.entries
    Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
        sounds.forEachIndexed { index, sound ->
            SegmentedListItem(
                onClick = {
                    edit { it.copy(tapSound = sound) }
                    container.phoneSounds.play(sound, current.soundVolume)
                },
                selected = sound == current.tapSound,
                shapes = ListItemDefaults.segmentedShapes(index, sounds.size + 1),
                colors = ListItemDefaults.segmentedColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer,
                    selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                ),
                leadingContent = { RadioButton(selected = sound == current.tapSound, onClick = null) },
                trailingContent = if (sound == TapSound.OFF) null else {
                    {
                        IconButton(onClick = { container.phoneSounds.play(sound, current.soundVolume) }, shapes = IconButtonDefaults.shapes()) {
                            Icon(MaterialSymbols.Rounded.Play_arrow, contentDescription = stringResource(R.string.phone_use_sound_preview))
                        }
                    }
                },
            ) { Text(stringResource(sound.title), style = MaterialTheme.typography.titleMedium) }
        }
        PercentSliderCard(
            icon = MaterialSymbols.Rounded.Volume_up,
            title = R.string.phone_use_sound_volume,
            value = current.soundVolume,
            range = VOLUME_RANGE,
            shape = segmentShape(sounds.size, sounds.size + 1),
            onChange = { value -> edit { it.copy(soundVolume = value) } },
        )
    }
}

@Composable
private fun PercentSliderCard(
    icon: ImageVector,
    @StringRes title: Int,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    shape: androidx.compose.ui.graphics.Shape,
    onChange: (Float) -> Unit,
) {
    val haptics = rememberHaptics()
    SliderCard(
        icon = icon,
        title = stringResource(title),
        value = value,
        range = range,
        valueLabel = { stringResource(R.string.phone_use_percent, percentOf(it)) },
        onCommit = onChange,
        shape = shape,
        onDrag = { haptics.preview(it) },
    )
}

private fun percentOf(value: Float) = (value * PERCENT).roundToInt()

@Composable
private fun CursorShapePicker(selected: CursorShape, sizeScale: Float, sound: TapSound, volume: Float, onSelect: (CursorShape) -> Unit) {
    val container = (LocalContext.current.applicationContext as App).container
    val scope = rememberCoroutineScope()
    val press = remember { Animatable(1f) }
    val ripple = remember { Animatable(1f) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.phone_use_cursor_shape), style = MaterialTheme.typography.titleMediumEmphasized)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            CursorShape.entries.forEach { shape ->
                CursorShapeCard(
                    shape = shape,
                    isSelected = shape == selected,
                    sizeScale = sizeScale,
                    pressScale = if (shape == selected) press.value else 1f,
                    ripple = if (shape == selected) ripple.value else 1f,
                    onClick = { onSelect(shape) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
        FilledTonalButton(
            onClick = {
                scope.launch {
                    ripple.snapTo(1f)
                    press.animateTo(CursorMotion.PRESSED_SCALE, tween(CursorMotion.PRESS_MS, easing = FastOutSlowInEasing))
                    container.phoneSounds.play(sound, volume)
                    launch {
                        ripple.snapTo(0f)
                        ripple.animateTo(1f, tween(CursorMotion.RIPPLE_MS))
                    }
                    press.animateTo(1f, spring(dampingRatio = CursorMotion.RELEASE_DAMPING, stiffness = CursorMotion.RELEASE_STIFFNESS))
                }
            },
            shapes = ButtonDefaults.shapes(),
            modifier = Modifier.align(Alignment.CenterHorizontally),
        ) { Text(stringResource(R.string.phone_use_test_click)) }
    }
}

@Composable
private fun CursorShapeCard(
    shape: CursorShape,
    isSelected: Boolean,
    sizeScale: Float,
    pressScale: Float,
    ripple: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val tint = LocalAgentLook.current.tint.boldColors().container
    val density = LocalDensity.current
    val sizePx = with(density) { PREVIEW_BASE_SIZE.toPx() } * sizeScale
    val glyph = remember(shape, sizePx) { CursorGlyph.of(shape, sizePx) }
    val bounds = remember(glyph) { glyph.path.getBounds() }
    Surface(
        selected = isSelected,
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        color = if (isSelected) scheme.secondaryContainer else scheme.surfaceContainerHighest,
        border = if (isSelected) BorderStroke(SELECTED_BORDER, scheme.primary) else null,
        modifier = modifier,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(vertical = 12.dp, horizontal = 4.dp)) {
            Canvas(Modifier.fillMaxWidth().height(PREVIEW_HEIGHT)) {
                val tip = Offset(center.x, center.y) - (bounds.center - glyph.tip)
                drawRipple(tip, ripple, tint, sizePx)
                drawCursor(tip, glyph, pressScale, tint)
            }
            Text(
                stringResource(shape.title),
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private val CursorShape.title: Int
    get() = when (this) {
        CursorShape.BIBATA_MODERN -> R.string.phone_use_shape_modern
        CursorShape.BIBATA_ORIGINAL -> R.string.phone_use_shape_original
        CursorShape.ROUNDED -> R.string.phone_use_shape_rounded
    }

private val PREVIEW_BASE_SIZE = 28.dp
private val PREVIEW_HEIGHT = 96.dp
private val SELECTED_BORDER = 2.dp

private val TapSound.title: Int
    get() = when (this) {
        TapSound.OFF -> R.string.phone_use_sound_off
        TapSound.SOFT_A -> R.string.phone_use_sound_soft_a
        TapSound.SOFT_B -> R.string.phone_use_sound_soft_b
        TapSound.MOUSE -> R.string.phone_use_sound_mouse
    }

private val GUARD_CHOICES = listOf(
    Choice(TouchGuard.BLOCK, R.string.phone_use_guard_block),
    Choice(TouchGuard.OBSERVE, R.string.phone_use_guard_observe),
)

private val PLACEMENT_CHOICES = listOf(
    Choice(AgentPlacement.BESIDE_CURSOR, R.string.phone_use_placement_beside),
    Choice(AgentPlacement.ON_CURSOR, R.string.phone_use_placement_on),
    Choice(AgentPlacement.HIDDEN, R.string.phone_use_placement_hidden),
)

private val VOLUME_RANGE = 0.1f..1f
private const val PERCENT = 100
