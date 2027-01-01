package dev.huecoder.md3agent.feature.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.huecoder.md3agent.R
import dev.huecoder.md3agent.ui.avatar.AgentLook
import dev.huecoder.md3agent.ui.components.AgentAvatar

@Composable
fun DefaultAgentButton(look: AgentLook, onClick: () -> Unit, modifier: Modifier = Modifier, hintsAtGift: Boolean = false) {
    var glance by remember { mutableStateOf<Offset?>(null) }
    LaunchedEffect(hintsAtGift) {
        if (!hintsAtGift) return@LaunchedEffect
        repeat(HINTS) {
            delay(HINT_PAUSE_MS)
            glance = AT_GIFT
            delay(HINT_LOOK_MS)
            glance = Offset.Zero
            delay(HINT_CHECK_MS)
            glance = AT_GIFT
            delay(HINT_LOOK_MS)
            glance = null
        }
    }
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(TOUCH_TARGET)
            .clip(CircleShape)
            .clickable(onClickLabel = stringResource(R.string.home_agent_picker), role = Role.Button, onClick = onClick),
    ) {
        AgentAvatar(isWorking = false, size = AVATAR_SIZE, look = look, watchingBelow = glance == null, lookAt = glance ?: Offset.Zero)
    }
}

private val AT_GIFT = Offset(-1f, 0.05f)
private const val HINTS = 3
private const val HINT_PAUSE_MS = 1_200L
private const val HINT_LOOK_MS = 1_500L
private const val HINT_CHECK_MS = 1_100L
private val TOUCH_TARGET = 48.dp
private val AVATAR_SIZE = 40.dp
