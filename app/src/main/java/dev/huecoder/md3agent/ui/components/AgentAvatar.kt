package dev.huecoder.md3agent.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.huecoder.md3agent.ui.avatar.AgentLook
import dev.huecoder.md3agent.ui.avatar.BotAvatar
import dev.huecoder.md3agent.ui.avatar.KnockoutStage
import dev.huecoder.md3agent.ui.avatar.LocalAgentLook
import dev.huecoder.md3agent.ui.avatar.OrbMood
import dev.huecoder.md3agent.ui.avatar.SubagentOrb
import dev.huecoder.md3agent.data.chat.ChatTint
import androidx.compose.ui.graphics.Color
import dev.huecoder.md3agent.ui.avatar.TypingAttention

@Composable
fun AgentAvatar(
    isWorking: Boolean,
    modifier: Modifier = Modifier,
    size: Dp = 32.dp,
    look: AgentLook = LocalAgentLook.current,
    interactive: Boolean = false,
    typing: TypingAttention? = null,
    listeningLevel: Float? = null,
    knockout: KnockoutStage? = null,
    watchingBelow: Boolean = false,
    lookAt: Offset = Offset.Zero,
    wandering: Boolean = false,
) {
    if (look.isSubagent) {
        SubagentAvatar(if (isWorking) OrbMood.WORKING else OrbMood.RESTING, modifier, size, look.tint)
        return
    }
    val colors = look.tint.boldColors()
    BotAvatar(
        isWorking = isWorking,
        restShape = look.shape,
        workingShapes = look.workingShapes,
        size = size,
        modifier = modifier,
        bodyColor = colors.container,
        eyeColor = colors.content,
        punchable = interactive,
        typing = typing,
        listeningLevel = listeningLevel,
        knockout = knockout,
        watchingBelow = watchingBelow,
        lookAt = lookAt,
        wandering = wandering,
    )
}

@Composable
fun SubagentAvatar(
    mood: OrbMood,
    modifier: Modifier = Modifier,
    size: Dp = 32.dp,
    tint: ChatTint = ChatTint.THEME,
    ring: Color = Color.Unspecified,
) {
    val colors = tint.boldColors()
    SubagentOrb(mood, size, modifier, bodyColor = colors.container, eyeColor = colors.content, ring = ring)
}
