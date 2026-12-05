package dev.huecoder.md3agent.assistant

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import dev.huecoder.md3agent.MainActivity
import dev.huecoder.md3agent.R
import dev.huecoder.md3agent.ui.navigation.LaunchTarget
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Keeps a microphone foreground service alive and listens for the wake phrase.
 *
 * Android does not allow a truly always-on microphone: the system stops each
 * recognition session, limits background microphone starts, and aggressive
 * battery saver may kill the service. This loop is the most the platform allows
 * without a dedicated always-on wake-word engine.
 */
class WakeWordService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var listening = false

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) = Unit
        override fun onBeginningOfSpeech() = Unit
        override fun onRmsChanged(rmsdB: Float) = Unit
        override fun onBufferReceived(buffer: ByteArray?) = Unit
        override fun onEndOfSpeech() = Unit

        override fun onPartialResults(partialResults: Bundle?) {
            if (!listening) return
            if (heard(partialResults)) return
        }

        override fun onResults(results: Bundle?) {
            if (!listening) return
            if (heard(results)) return
            restartSoon(SOON_MS)
        }

        override fun onError(error: Int) {
            if (!listening) return
            when (error) {
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> stopSelf()
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> restartSoon(BUSY_MS)
                else -> restartSoon(ERROR_MS)
            }
        }

        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }

    private fun heard(results: Bundle?): Boolean {
        val texts = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
        if (texts.none { WakePhrase.matches(it) }) return false
        wake()
        return true
    }

    override fun onCreate() {
        super.onCreate()
        running.value = true
        createChannel()
        startForeground()
        beginListening()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> stopSelf()
            else -> if (!listening) beginListening()
        }
        return START_STICKY
    }

    override fun onDestroy() {
        listening = false
        handler.removeCallbacksAndMessages(null)
        releaseRecognizer()
        running.value = false
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun beginListening() {
        releaseRecognizer()
        val engine = SpeechRecognizer.createSpeechRecognizer(this)
        engine.setRecognitionListener(listener)
        recognizer = engine
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, packageName)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, SILENCE_MS)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, SILENCE_MS)
        }
        listening = true
        runCatching { engine.startListening(intent) }.onFailure { restartSoon(ERROR_MS) }
    }

    private fun restartSoon(delayMs: Long) {
        if (!listening) return
        releaseRecognizer()
        handler.removeCallbacks(restart)
        handler.postDelayed(restart, delayMs)
    }

    private val restart = Runnable { if (listening) beginListening() }

    private fun releaseRecognizer() {
        recognizer?.let {
            runCatching { it.cancel() }
            runCatching { it.destroy() }
        }
        recognizer = null
    }

    private fun wake() {
        listening = false
        releaseRecognizer()
        vibrate()
        runCatching { startActivity(MainActivity.targetIntent(this, LaunchTarget.NEW_CHAT)) }
        // Keep the microphone available again after the assistant closes.
        listening = true
        handler.removeCallbacks(restart)
        handler.postDelayed(restart, RESUME_MS)
    }

    private fun vibrate() {
        val vibrator = getSystemService(Vibrator::class.java) ?: return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(VibrationEffect.createOneShot(60, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(60)
            }
        }
    }

    private fun startForeground() {
        val open = PendingIntent.getActivity(
            this,
            0,
            MainActivity.targetIntent(this, LaunchTarget.NEW_CHAT),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_tile_new_chat)
            .setContentTitle(getString(R.string.wake_word_notification_title))
            .setContentText(getString(R.string.wake_word_notification_text))
            .setContentIntent(open)
            .setOngoing(true)
            .setSilent(true)
            .build()
        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID,
            notification,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0,
        )
    }

    private fun createChannel() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.wake_word_channel),
            NotificationManager.IMPORTANCE_LOW,
        ).apply { setShowBadge(false) }
        manager.createNotificationChannel(channel)
    }

    companion object {
        const val ACTION_START = "dev.huecoder.md3agent.action.START_WAKE_WORD"
        const val ACTION_STOP = "dev.huecoder.md3agent.action.STOP_WAKE_WORD"

        private const val CHANNEL_ID = "wake_word"
        private const val NOTIFICATION_ID = 41
        private const val SOON_MS = 300L
        private const val BUSY_MS = 1_200L
        private const val ERROR_MS = 2_000L
        private const val RESUME_MS = 2_500L
        private const val SILENCE_MS = 2_500L

        private val running = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = running.asStateFlow()

        fun start(context: Context) {
            ContextCompat.startForegroundService(
                context,
                Intent(context, WakeWordService::class.java).setAction(ACTION_START),
            )
        }

        fun stop(context: Context) {
            context.startService(Intent(context, WakeWordService::class.java).setAction(ACTION_STOP))
        }
    }
}
