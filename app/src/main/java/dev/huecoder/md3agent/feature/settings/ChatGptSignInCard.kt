package dev.huecoder.md3agent.feature.settings

import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.rounded.Key
import dev.huecoder.md3agent.R
import dev.huecoder.md3agent.data.settings.ChatGptAuth

@Composable
internal fun ChatGptSignInCard(
    auth: ChatGptAuth?,
    state: SignInState,
    onSignIn: () -> Unit,
    onCancel: () -> Unit,
    onSignOut: () -> Unit,
    shape: Shape,
) {
    val uriHandler = LocalUriHandler.current
    when {
        auth != null -> SettingCard(
            icon = MaterialSymbols.Rounded.Key,
            title = stringResource(R.string.chatgpt_signed_in),
            shape = shape,
            trailing = { TextButton(onClick = onSignOut) { Text(stringResource(R.string.chatgpt_sign_out)) } },
        )
        state is SignInState.Waiting -> SettingCard(
            icon = MaterialSymbols.Rounded.Key,
            title = state.code.userCode,
            summary = stringResource(R.string.chatgpt_code_hint),
            shape = shape,
            trailing = { TextButton(onClick = onCancel) { Text(stringResource(R.string.chatgpt_cancel)) } },
            below = {
                FilledTonalButton(onClick = { uriHandler.openUri(state.code.verificationUrl) }) {
                    Text(stringResource(R.string.chatgpt_open_page))
                }
            },
        )
        state is SignInState.Requesting -> SettingCard(
            icon = MaterialSymbols.Rounded.Key,
            title = stringResource(R.string.chatgpt_sign_in_title),
            shape = shape,
            trailing = { LoadingIndicator() },
        )
        else -> SettingCard(
            icon = MaterialSymbols.Rounded.Key,
            title = stringResource(R.string.chatgpt_sign_in_title),
            summary = (state as? SignInState.Failed)?.let { stringResource(R.string.chatgpt_sign_in_failed) }
                ?: stringResource(R.string.chatgpt_sign_in_summary),
            summaryColor = if (state is SignInState.Failed) MaterialTheme.colorScheme.error else null,
            shape = shape,
            onClick = onSignIn,
        )
    }
}
