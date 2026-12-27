package dev.huecoder.md3agent.feature.phoneuse

import android.app.PictureInPictureParams
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.huecoder.md3agent.App
import dev.huecoder.md3agent.MainActivity
import dev.huecoder.md3agent.system.control.OwnScreen
import dev.huecoder.md3agent.ui.theme.AssistantTheme
import kotlinx.coroutines.flow.MutableStateFlow

class FloatingScreenActivity : ComponentActivity() {
    private val shownChat = MutableStateFlow<String?>(null)
    private val control get() = (application as App).container.phoneControl

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        show(intent)
        setContent {
            AssistantTheme {
                val chatId by shownChat.collectAsStateWithLifecycle()
                val open by control.screens.open.collectAsStateWithLifecycle()
                val settings by control.session.settings.collectAsStateWithLifecycle()
                val screen = open[chatId]
                LaunchedEffect(screen == null) { if (screen == null) finishAndRemoveTask() }
                Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
                    Box(contentAlignment = Alignment.Center) { screen?.let { OwnScreenView(it, settings, showCursor = false) } }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        show(intent)
    }

    override fun onResume() {
        super.onResume()
        if (!isInPictureInPictureMode) control.screens.open.value[shownChat.value]?.let(::float)
    }

    override fun onDestroy() {
        control.screens.watch(this, emptySet())
        super.onDestroy()
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        if (isInPictureInPictureMode) return
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP))
        }
        finishAndRemoveTask()
    }

    private fun show(intent: Intent) {
        val chatId = intent.getStringExtra(EXTRA_CHAT_ID) ?: return finish()
        shownChat.value = chatId
        control.screens.watch(this, setOf(chatId))
    }

    private fun float(screen: OwnScreen) {
        val ratio = (screen.size.x.toFloat() / screen.size.y).coerceIn(MIN_RATIO, MAX_RATIO)
        val shape = PictureInPictureParams.Builder().setAspectRatio(Rational((ratio * RATIO_PRECISION).toInt(), RATIO_PRECISION)).build()
        val floats = runCatching { enterPictureInPictureMode(shape) }.getOrDefault(false)
        if (!floats) finishAndRemoveTask()
    }

    companion object {
        private const val EXTRA_CHAT_ID = "chat_id"
        private const val RATIO_PRECISION = 1_000
        private const val MIN_RATIO = 0.42f
        private const val MAX_RATIO = 2.38f

        fun intent(context: Context, chatId: String): Intent =
            Intent(context, FloatingScreenActivity::class.java)
                .putExtra(EXTRA_CHAT_ID, chatId)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
    }
}
