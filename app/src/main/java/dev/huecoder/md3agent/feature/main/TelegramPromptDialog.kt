package dev.huecoder.md3agent.feature.main

import android.content.Intent
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.core.net.toUri
import dev.huecoder.md3agent.R

@Composable
fun TelegramPromptDialog(onDone: () -> Unit) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDone,
        icon = { TelegramScene() },
        title = { Text(stringResource(R.string.telegram_prompt_title), textAlign = TextAlign.Center) },
        text = { Text(stringResource(R.string.telegram_prompt_body)) },
        confirmButton = {
            Button(
                onClick = {
                    context.startActivity(Intent(Intent.ACTION_VIEW, CHANNEL_URL.toUri()))
                    onDone()
                },
            ) { Text(stringResource(R.string.telegram_prompt_open)) }
        },
        dismissButton = { TextButton(onClick = onDone) { Text(stringResource(R.string.update_prompt_later)) } },
    )
}

private const val CHANNEL_URL = "https://t.me/md3_agent"
