package dev.huecoder.md3agent.feature.recap

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import dev.huecoder.md3agent.data.chat.ChatTint
import dev.huecoder.md3agent.data.recap.RecapAgent
import dev.huecoder.md3agent.ui.components.boldColors

@Immutable
data class RecapTone(val container: Color, val ink: Color, val text: Color, val face: Color)

@Immutable
data class RecapPalette(
    val background: Color,
    val track: Color,
    val chip: Color,
    val paper: RecapTone,
    val main: RecapTone,
    val green: RecapTone,
    val pink: RecapTone,
    val amber: RecapTone,
) {
    val ranked: List<RecapTone> get() = listOf(main, green, pink)
}

val LocalRecapPalette = compositionLocalOf<RecapPalette> { error("No recap palette") }

@Composable
fun rememberRecapPalette(): RecapPalette {
    val scheme = MaterialTheme.colorScheme
    return remember(scheme) {
        val dark = scheme.background.luminance() < DARK_LUMINANCE
        fun tone(container: Color, ink: Color) = RecapTone(container, ink, text = if (dark) container else ink, face = if (dark) ink else container)
        val main = if (dark) tone(scheme.primary, scheme.onPrimary) else tone(scheme.primaryContainer, scheme.onPrimaryContainer).copy(text = scheme.primary, face = scheme.onPrimary)
        RecapPalette(
            background = scheme.background,
            track = scheme.surfaceContainerHigh,
            chip = scheme.secondaryContainer,
            paper = tone(lerp(main.container, Color.White, PAPER_WHITE), main.ink),
            main = main,
            green = tone(Color(0xFFC9F7D5), Color(0xFF0F3D26)),
            pink = tone(Color(0xFFFFCFE0), Color(0xFF5B1A38)),
            amber = tone(Color(0xFFFFE08A), Color(0xFF4D3800)),
        )
    }
}

@Composable
fun agentTones(agents: List<RecapAgent>): List<RecapTone> {
    val palette = LocalRecapPalette.current
    val dark = palette.background.luminance() < DARK_LUMINANCE
    val own = agents.map { agent ->
        if (agent.profile.tint == ChatTint.THEME) null
        else agent.profile.tint.boldColors().let { RecapTone(it.container, it.content, text = it.container, face = it.content) }
    }
    return remember(agents, palette, dark) {
        val spare = ArrayDeque(palette.ranked + palette.amber)
        val used = HashSet<Color>()
        own.map { tone ->
            val chosen = tone?.takeIf { it.container !in used } ?: spare.removeFirstOrNull() ?: palette.main
            used += chosen.container
            chosen
        }
    }
}

private const val DARK_LUMINANCE = 0.5f
private const val PAPER_WHITE = 0.72f
