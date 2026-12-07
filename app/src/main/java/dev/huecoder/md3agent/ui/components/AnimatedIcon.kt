package dev.huecoder.md3agent.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector

@Composable
fun AnimatedIcon(
    icon: ImageVector,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
) {
    AnimatedContent(
        targetState = icon,
        transitionSpec = {
            (fadeIn(tween(ENTER_MS, delayMillis = ENTER_DELAY_MS)) + scaleIn(tween(ENTER_MS, delayMillis = ENTER_DELAY_MS), initialScale = START_SCALE)) togetherWith
                (fadeOut(tween(EXIT_MS)) + scaleOut(tween(EXIT_MS), targetScale = START_SCALE))
        },
        label = "animated-icon",
    ) { shown -> Icon(shown, contentDescription, modifier, tint) }
}

private const val ENTER_MS = 180
private const val ENTER_DELAY_MS = 60
private const val EXIT_MS = 110
private const val START_SCALE = 0.6f
