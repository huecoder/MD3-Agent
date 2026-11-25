package dev.huecoder.md3agent.feature.chat

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import dev.huecoder.md3agent.R
import dev.huecoder.md3agent.ui.haptics.clickHaptics

@Composable
fun IncognitoLeaveDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        modifier = Modifier.clickHaptics(),
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.incognito_leave_title)) },
        text = { Text(stringResource(R.string.incognito_leave_body)) },
        confirmButton = {
            TextButton(onClick = onConfirm) { Text(stringResource(R.string.incognito_leave_confirm), color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.home_delete_chat_cancel)) } },
    )
}
